/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.euvatrefunds.connectors

import org.apache.pekko.util.ByteString
import org.mockito.Mockito.{reset, verify, when}
import org.scalatest.BeforeAndAfterEach
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.http.Status.{BAD_GATEWAY, INTERNAL_SERVER_ERROR, NOT_FOUND, OK}
import play.api.libs.ws.{WSClient, WSRequest, WSResponse}

import scala.concurrent.{ExecutionContext, Future}

class UpscanDownloadConnectorSpec extends AnyWordSpec with Matchers with MockitoSugar with ScalaFutures with BeforeAndAfterEach:

  implicit private val ec: ExecutionContext =
    ExecutionContext.global

  private val wsClient =
    mock[WSClient]

  private val wsRequest =
    mock[WSRequest]

  private val wsResponse =
    mock[WSResponse]

  private val connector =
    new UpscanDownloadConnector(
      wsClient = wsClient
    )

  private val downloadUrl =
    "https://example.com/download"

  override protected def beforeEach(): Unit =
    super.beforeEach()

    reset(
      wsClient,
      wsRequest,
      wsResponse
    )

    when(
      wsClient.url(downloadUrl)
    ).thenReturn(wsRequest)

  "UpscanDownloadConnector.download" should {

    "download and return the file content when Upscan returns 200" in {
      val fileContent =
        Array[Byte](1, 2, 3, 4, 5)

      when(
        wsRequest.get()
      ).thenReturn(
        Future.successful(wsResponse)
      )

      when(
        wsResponse.status
      ).thenReturn(OK)

      when(
        wsResponse.bodyAsBytes
      ).thenReturn(
        ByteString(fileContent)
      )

      val result =
        connector
          .download(downloadUrl)
          .futureValue

      result.toSeq shouldBe
        fileContent.toSeq

      verify(wsClient)
        .url(downloadUrl)

      verify(wsRequest)
        .get()

      verify(wsResponse).bodyAsBytes
    }

    "return empty file content when Upscan returns 200 with an empty body" in {
      when(
        wsRequest.get()
      ).thenReturn(
        Future.successful(wsResponse)
      )

      when(
        wsResponse.status
      ).thenReturn(OK)

      when(
        wsResponse.bodyAsBytes
      ).thenReturn(
        ByteString.empty
      )

      val result =
        connector
          .download(downloadUrl)
          .futureValue

      result shouldBe empty
    }

    "fail when Upscan returns 404" in {
      when(
        wsRequest.get()
      ).thenReturn(
        Future.successful(wsResponse)
      )

      when(
        wsResponse.status
      ).thenReturn(NOT_FOUND)

      val exception =
        connector
          .download(downloadUrl)
          .failed
          .futureValue

      exception shouldBe a[RuntimeException]

      exception.getMessage shouldBe
        s"Unable to download file from Upscan. Received status: $NOT_FOUND"
    }

    "fail when Upscan returns 500" in {
      when(
        wsRequest.get()
      ).thenReturn(
        Future.successful(wsResponse)
      )

      when(
        wsResponse.status
      ).thenReturn(INTERNAL_SERVER_ERROR)

      val exception =
        connector
          .download(downloadUrl)
          .failed
          .futureValue

      exception shouldBe a[RuntimeException]

      exception.getMessage shouldBe
        s"Unable to download file from Upscan. Received status: $INTERNAL_SERVER_ERROR"
    }

    "fail for another non-success response" in {
      when(
        wsRequest.get()
      ).thenReturn(
        Future.successful(wsResponse)
      )

      when(
        wsResponse.status
      ).thenReturn(BAD_GATEWAY)

      val exception =
        connector
          .download(downloadUrl)
          .failed
          .futureValue

      exception.getMessage shouldBe
        s"Unable to download file from Upscan. Received status: $BAD_GATEWAY"
    }

    "propagate a failure from the HTTP GET" in {
      val exception =
        new RuntimeException(
          "S3 connection failed"
        )

      when(
        wsRequest.get()
      ).thenReturn(
        Future.failed(exception)
      )

      val thrown =
        connector
          .download(downloadUrl)
          .failed
          .futureValue

      thrown shouldBe exception
    }
  }
