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

package uk.gov.hmrc.euvatrefunds.services

import com.github.tomakehurst.wiremock.client.WireMock.*
import com.typesafe.config.ConfigFactory
import org.scalatest.concurrent.{IntegrationPatience, ScalaFutures}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.connectors.{ClientExchangeProxyConnector, EuVatStubsConnector}
import uk.gov.hmrc.euvatrefunds.models.responses.ProcessWaitTimes
import uk.gov.hmrc.http.test.{HttpClientV2Support, WireMockSupport}
import uk.gov.hmrc.http.{HeaderCarrier, UpstreamErrorResponse}

import scala.concurrent.ExecutionContext.Implicits.global

class ClientDownloadServiceSpec
    extends AnyWordSpec
    with Matchers
    with ScalaFutures
    with IntegrationPatience
    with WireMockSupport
    with HttpClientV2Support {

  private given HeaderCarrier = HeaderCarrier()
  private lazy val config = new AppConfig(
    Configuration(
      ConfigFactory.parseString(
        s"""
       |appName = euvat-refunds
       |microservice.services.client-exchange-proxy.host = "$wireMockHost"
       |microservice.services.client-exchange-proxy.protocol = "http"
       |microservice.services.client-exchange-proxy.port = $wireMockPort
       |microservice.services.euvat-stubs.host = "$wireMockHost"
       |microservice.services.euvat-stubs.protocol = "http"
       |microservice.services.euvat-stubs.port = $wireMockPort
       |""".stripMargin
      )
    )
  )
  private lazy val service = new ClientDownloadService(
    new ClientExchangeProxyConnector(config, httpClientV2),
    new EuVatStubsConnector(config, httpClientV2),
    Configuration(com.typesafe.config.ConfigFactory.parseString("feature-switch.client-exchange-stubbed = false"))
  )
  private lazy val stubbedService = new ClientDownloadService(
    new ClientExchangeProxyConnector(config, httpClientV2),
    new EuVatStubsConnector(config, httpClientV2),
    Configuration(com.typesafe.config.ConfigFactory.parseString("feature-switch.client-exchange-stubbed = true"))
  )
  private val path = "/client-exchange-proxy/EUVAT/credential-123/agent-456/clientlist"
  private val stubPath = "/euvat-stubs/EUVAT/credential-123/agent-456/clientlist"

  private def respond(status: Int, body: String): Unit =
    stubFor(get(urlEqualTo(path)).willReturn(aResponse().withStatus(status).withBody(body)))

  private def respondFromStub(status: Int, body: String): Unit =
    stubFor(get(urlEqualTo(stubPath)).willReturn(aResponse().withStatus(status).withBody(body)))

  "ClientDownloadService.initiate" should {
    "initiate the EUVAT client download and return the intervals in order" in {
      respond(
        200,
        """<gwe:AsynchronousProcessWaitTime xmlns:gwe="gwe" browserInterval="8000">
                     | <BusinessServiceInterval>1000</BusinessServiceInterval>
                     | <BusinessServiceInterval>2000</BusinessServiceInterval>
                     |</gwe:AsynchronousProcessWaitTime>""".stripMargin
      )

      service.initiate("credential-123", "agent-456").futureValue shouldBe ProcessWaitTimes(8000, List(1000, 2000))
      verify(getRequestedFor(urlEqualTo(path)))
    }

    "use the EUVAT stubs connector when the client-exchange-proxy stub toggle is enabled" in {
      respondFromStub(
        200,
        """<gwe:AsynchronousProcessWaitTime xmlns:gwe="gwe" browserInterval="8000">
          | <BusinessServiceInterval>1000</BusinessServiceInterval>
          | <BusinessServiceInterval>2000</BusinessServiceInterval>
          |</gwe:AsynchronousProcessWaitTime>""".stripMargin
      )

      stubbedService.initiate("credential-123", "agent-456").futureValue shouldBe ProcessWaitTimes(8000, List(1000, 2000))
      verify(getRequestedFor(urlEqualTo(stubPath)))
      verify(0, getRequestedFor(urlEqualTo(path)))
    }

    "use defaults for missing or invalid XML or intervals" in {
      val invalidResponses = Seq(
        "",
        "<not-xml",
        "<Other browserInterval=\"8000\"><BusinessServiceInterval>1000</BusinessServiceInterval></Other>",
        "<AsynchronousProcessWaitTime><BusinessServiceInterval>1000</BusinessServiceInterval></AsynchronousProcessWaitTime>",
        "<AsynchronousProcessWaitTime browserInterval=\"8000\"/>",
        "<AsynchronousProcessWaitTime browserInterval=\"8000\"><BusinessServiceInterval>bad</BusinessServiceInterval></AsynchronousProcessWaitTime>",
        "<AsynchronousProcessWaitTime browserInterval=\"0\"><BusinessServiceInterval>1000</BusinessServiceInterval></AsynchronousProcessWaitTime>",
        "<!DOCTYPE x [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><AsynchronousProcessWaitTime browserInterval=\"8000\"><BusinessServiceInterval>&xxe;</BusinessServiceInterval></AsynchronousProcessWaitTime>"
      )
      invalidResponses.foreach { body =>
        respond(200, body)
        withClue(body) {
          service.initiate("credential-123", "agent-456").futureValue shouldBe ProcessWaitTimes.default
        }
      }
    }

    "propagate upstream errors rather than returning defaults" in {
      respond(500, "error")
      service.initiate("credential-123", "agent-456").failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }
}
