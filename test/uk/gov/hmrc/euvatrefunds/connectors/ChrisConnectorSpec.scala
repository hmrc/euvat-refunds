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
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.http.test.{HttpClientV2Support, WireMockSupport}

import scala.concurrent.ExecutionContext.Implicits.global

class ChrisConnectorSpec extends AnyWordSpec with Matchers with ScalaFutures with IntegrationPatience with WireMockSupport with HttpClientV2Support {

  private given HeaderCarrier = HeaderCarrier()

  private lazy val configuration: Configuration =
    Configuration(
      ConfigFactory.parseString(
        s"""
           |appName = euvat-refunds
           |microservice.services.chris.host = "$wireMockHost"
           |microservice.services.chris.protocol = "http"
           |microservice.services.chris.port = $wireMockPort
           |microservice.services.chris.submissionPath = "/submission/ChRIS/HMRC-VAT-DEC/Filing/data/true"
           |microservice.services.chris.httpTimeout = 5 seconds
           |""".stripMargin
      )
    )

  private lazy val connector: ChrisConnector = new ChrisConnector(httpClientV2, new AppConfig(configuration))

  "ChrisConnector.submitEnvelope" should {
    "POST the XML envelope with the configured headers and return the response" in {
      val envelope = "<Envelope>payload</Envelope>"
      val correlationId = "correlation-id"
      val path = "/submission/ChRIS/HMRC-VAT-DEC/Filing/data/true"

      stubFor(
        post(urlEqualTo(path))
          .willReturn(aResponse().withStatus(200))
      )

      connector.submitEnvelope(envelope, correlationId).futureValue.status shouldBe 200

      verify(
        postRequestedFor(urlEqualTo(path))
          .withHeader("Content-Type", equalTo("application/xml"))
          .withHeader("Accept", equalTo("application/xml"))
          .withHeader("CorrelationId", equalTo(correlationId))
          .withRequestBody(equalTo(envelope))
      )
    }
  }
}
