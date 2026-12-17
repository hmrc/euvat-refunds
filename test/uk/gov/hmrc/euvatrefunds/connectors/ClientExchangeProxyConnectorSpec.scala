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

import com.github.tomakehurst.wiremock.client.WireMock.*
import com.typesafe.config.ConfigFactory
import org.scalatest.concurrent.{IntegrationPatience, ScalaFutures}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.http.test.{HttpClientV2Support, WireMockSupport}
import uk.gov.hmrc.http.{HeaderCarrier, UpstreamErrorResponse}

import scala.concurrent.ExecutionContext.Implicits.global

class ClientExchangeProxyConnectorSpec
    extends AnyWordSpec
    with Matchers
    with ScalaFutures
    with IntegrationPatience
    with WireMockSupport
    with HttpClientV2Support {

  private given HeaderCarrier = HeaderCarrier()

  private lazy val configuration = Configuration(
    ConfigFactory.parseString(
      s"""
       |appName = euvat-refunds
       |microservice.services.client-exchange-proxy.host = "$wireMockHost"
       |microservice.services.client-exchange-proxy.protocol = "http"
       |microservice.services.client-exchange-proxy.port = $wireMockPort
       |""".stripMargin
    )
  )
  private lazy val connector = new ClientExchangeProxyConnector(new AppConfig(configuration), httpClientV2)
  private val path = "/client-exchange-proxy/EUVAT/credential-123/agent-456/clientlist"

  "ClientExchangeProxyConnector.initiate" should {
    "send a GET with the credential and agent identifiers and return the response body unchanged" in {
      val body = """<gwe:AsynchronousProcessWaitTime xmlns:gwe="gwe" browserInterval="8000">
                   |  <BusinessServiceInterval>1000</BusinessServiceInterval>
                   |</gwe:AsynchronousProcessWaitTime>""".stripMargin
      stubFor(get(urlEqualTo(path)).willReturn(aResponse().withStatus(200).withBody(body)))

      connector.initiate("credential-123", "agent-456").futureValue shouldBe body
      verify(getRequestedFor(urlEqualTo(path)))
    }

    "return an empty body unchanged when the proxy returns 200" in {
      stubFor(get(urlEqualTo(path)).willReturn(aResponse().withStatus(200).withBody("")))

      connector.initiate("credential-123", "agent-456").futureValue shouldBe ""
    }

    "fail with the upstream status for a non-200 response" in {
      Seq(201, 204, 400, 404, 500).foreach { status =>
        stubFor(get(urlEqualTo(path)).willReturn(aResponse().withStatus(status)))

        val error = connector.initiate("credential-123", "agent-456").failed.futureValue
        withClue(s"HTTP $status: ") {
          error                                                shouldBe a[UpstreamErrorResponse]
          error.asInstanceOf[UpstreamErrorResponse].statusCode shouldBe status
        }
      }
    }
  }
}
