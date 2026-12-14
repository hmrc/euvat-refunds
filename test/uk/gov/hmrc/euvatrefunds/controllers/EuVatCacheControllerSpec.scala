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

package uk.gov.hmrc.euvatrefunds.controllers

import org.mockito.Mockito.{verify, when}
import org.mockito.ArgumentMatchers.{any, eq as eqTo}
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.libs.json.Json
import play.api.mvc.{AnyContent, BodyParser, Request, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.euvatrefunds.actions.{AgentAction, AuthAction}
import uk.gov.hmrc.euvatrefunds.models.requests.{AuthenticatedAgentRequest, AuthenticatedRequest}
import uk.gov.hmrc.euvatrefunds.models.responses.{ClientListDownloadStatusResponse, TraderKnownFactsResponse}
import uk.gov.hmrc.euvatrefunds.services.EuVatCacheService
import uk.gov.hmrc.http.{HeaderCarrier, SessionId}

import scala.concurrent.{ExecutionContext, Future}

class EuVatCacheControllerSpec extends AnyWordSpec with Matchers with ScalaFutures with MockitoSugar {

  implicit val ec: ExecutionContext = ExecutionContext.global
  implicit val hc: HeaderCarrier = HeaderCarrier()

  private val service = mock[EuVatCacheService]

  // Mock AuthAction so it *invokes the block*
  private val authAction: AuthAction = new AuthAction {
    override def parser: BodyParser[AnyContent] = stubControllerComponents().parsers.defaultBodyParser
    override protected def executionContext: ExecutionContext = ec

    override def invokeBlock[A](
      request: Request[A],
      block: AuthenticatedRequest[A] => Future[Result]
    ): Future[Result] = {
      val fakeAuthReq = AuthenticatedRequest(
        request,
        credId          = "cred-123",
        sessionId       = SessionId("session-123"),
        identifierName  = "AgentRefNo",
        identifierValue = "999108"
      )
      block(fakeAuthReq)
    }
  }

  private val agentAction: AgentAction = new AgentAction {
    override protected def executionContext: ExecutionContext = ec

    override protected def transform[A](
      request: AuthenticatedRequest[A]
    ): Future[AuthenticatedAgentRequest[A]] =
      Future.successful(request.asAgent)
  }

  private val controller = new EuVatCacheController(authAction, service, agentAction, stubControllerComponents())

  private val facts = TraderKnownFactsResponse(
    vatRegNumber = 123456789,
    traderName   = Some("ABC GmbH"),
    tradeClass   = Some("8765")
  )

  private def callEndpoint() =
    controller.getTraderKnownFacts()(FakeRequest(GET, "/traders/getTraderKnownFacts"))

  private def callClientListStatusEndpoint(
    credentialId: String = "cred-123",
    serviceName: String = "EUVAT",
    gracePeriod: Int = 14400
  ): Future[Result] =
    controller.getClientListDownloadStatus(
      credentialId,
      serviceName,
      gracePeriod
    )(FakeRequest(GET, "/client-list-status"))

  "EuVatCacheController.getKnownFacts" should {

    "return 200 with JSON when service returns known facts" in {
      when(service.retrieveTraderKnownFacts(any())(any()))
        .thenReturn(Future.successful(facts))

      val result = callEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.toJson(facts)
    }

    "return 200 even if tradeClass is missing (controller does not throw)" in {
      when(service.retrieveTraderKnownFacts(any())(any()))
        .thenReturn(Future.successful(facts.copy(tradeClass = None)))

      val result = callEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.toJson(facts.copy(tradeClass = None))
    }

    "return 200 even if VRN is missing (controller does not throw)" in {
      when(service.retrieveTraderKnownFacts(any())(any()))
        .thenReturn(Future.successful(facts.copy(vatRegNumber = 0)))

      val result = callEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.toJson(facts.copy(vatRegNumber = 0))
    }
  }

  "EuVatCacheController.getClientListDownloadStatus" should {

    "return 200 with status -1 when an update is required" in {
      val response = ClientListDownloadStatusResponse("-1")

      when(service.getClientListDownloadStatus(any[String], any[String], any[Int])(any[HeaderCarrier]))
        .thenReturn(Future.successful(response))

      val result = callClientListStatusEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("status" -> "-1")
    }

    "return 200 with status 0 when an update is in progress" in {
      val response = ClientListDownloadStatusResponse("0")

      when(service.getClientListDownloadStatus(any[String], any[String], any[Int])(any[HeaderCarrier]))
        .thenReturn(Future.successful(response))

      val result = callClientListStatusEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("status" -> "0")
    }

    "return 200 with status 1 when the last update succeeded" in {
      val response = ClientListDownloadStatusResponse("1")

      when(service.getClientListDownloadStatus(any[String], any[String], any[Int])(any[HeaderCarrier]))
        .thenReturn(Future.successful(response))

      val result = callClientListStatusEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("status" -> "1")
    }

    "return 200 with status 2 when the last update failed" in {
      val response = ClientListDownloadStatusResponse("2")

      when(service.getClientListDownloadStatus(any[String], any[String], any[Int])(any[HeaderCarrier]))
        .thenReturn(Future.successful(response))

      val result = callClientListStatusEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("status" -> "2")
    }

    "pass the correct parameters to the service" in {
      val credentialId = "cred-456"
      val serviceName = "EUVAT"
      val gracePeriod = 3600

      when(
        service.getClientListDownloadStatus(
          any[String],
          any[String],
          any[Int]
        )(any[HeaderCarrier])
      ).thenReturn(Future.successful(ClientListDownloadStatusResponse("1")))

      val result = callClientListStatusEndpoint(
        credentialId,
        serviceName,
        gracePeriod
      )

      status(result) shouldBe OK

      verify(service).getClientListDownloadStatus(
        eqTo(credentialId),
        eqTo(serviceName),
        eqTo(gracePeriod)
      )(any[HeaderCarrier])
    }

    "propagate service failures" in {
      val exception = new RuntimeException("Service unavailable")

      when(service.getClientListDownloadStatus(any[String], any[String], any[Int])(any[HeaderCarrier]))
        .thenReturn(Future.failed(exception))

      val result = callClientListStatusEndpoint()

      result.failed.futureValue shouldBe exception
    }
  }
}
