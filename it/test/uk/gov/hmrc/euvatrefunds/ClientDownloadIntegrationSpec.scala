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

package uk.gov.hmrc.euvatrefunds

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.*
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig
import org.scalatest.{BeforeAndAfterAll, BeforeAndAfterEach}
import org.scalatest.concurrent.{IntegrationPatience, ScalaFutures}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.Application
import play.api.inject.bind
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.libs.json.Json
import play.api.libs.ws.WSClient
import uk.gov.hmrc.euvatrefunds.repositories.UploadRepository

class ClientDownloadIntegrationSpec
    extends AnyWordSpec
    with Matchers
    with ScalaFutures
    with IntegrationPatience
    with MockitoSugar
    with GuiceOneServerPerSuite
    with BeforeAndAfterAll
    with BeforeAndAfterEach {

  private lazy val upstream = {
    val server = new WireMockServer(wireMockConfig().dynamicPort())
    server.start()
    server
  }

  override def fakeApplication(): Application =
    GuiceApplicationBuilder()
      .configure(
        "microservice.services.auth.host" -> "localhost",
        "microservice.services.auth.port" -> upstream.port(),
        "microservice.services.client-exchange-proxy.protocol" -> "http",
        "microservice.services.client-exchange-proxy.host" -> "localhost",
        "microservice.services.client-exchange-proxy.port" -> upstream.port(),
        "feature-switch.client-exchange-stubbed" -> false
      )
      .overrides(bind[UploadRepository].toInstance(mock[UploadRepository]))
      .build()

  override protected def beforeEach(): Unit = {
    super.beforeEach()
    upstream.resetAll()
  }

  override protected def afterAll(): Unit =
    try super.afterAll()
    finally upstream.stop()

  private val proxyPath = "/client-exchange-proxy/EUVAT/credential-123/agent-456/clientlist"

  private def authorise(affinity: String, enrolment: String, identifier: String, value: String): Unit =
    upstream.stubFor(
      post(urlEqualTo("/auth/authorise"))
        .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(
          Json.stringify(Json.obj(
            "affinityGroup" -> affinity,
            "optionalCredentials" -> Json.obj("providerId" -> "credential-123", "providerType" -> "GovernmentGateway"),
            "allEnrolments" -> Json.arr(Json.obj(
              "key" -> enrolment,
              "state" -> "Activated",
              "identifiers" -> Json.arr(Json.obj("key" -> identifier, "value" -> value))
            ))
          ))
        ))
    )

  private def request() =
    app.injector.instanceOf[WSClient]
      .url(s"http://localhost:$port/euvat-refunds/agents/client-download")
      .withHttpHeaders("Authorization" -> "Bearer test-token", "X-Session-ID" -> "session-test")
      .get()
      .futureValue

  "The agent client-download endpoint" should {
    "authenticate both supported agent enrolments and return the upstream polling intervals" in {
      Seq(("HMCE-VAT-AGNT", "AgentRefNo"), ("HMRC-NOVRN-AGNT", "VATAgentRefNo")).foreach { (enrolment, identifier) =>
        upstream.resetAll()
        authorise("Agent", enrolment, identifier, "agent-456")
        upstream.stubFor(
          get(urlEqualTo(proxyPath)).willReturn(aResponse().withStatus(200).withBody(
            """<gwe:AsynchronousProcessWaitTime xmlns:gwe="gwe" browserInterval="8000">
              |  <BusinessServiceInterval>1000</BusinessServiceInterval>
              |  <BusinessServiceInterval>2000</BusinessServiceInterval>
              |</gwe:AsynchronousProcessWaitTime>""".stripMargin
          ))
        )

        val response = request()
        response.status shouldBe 200
        response.json shouldBe Json.obj("browserInvocationInterval" -> 8000, "businessServiceIntervals" -> Json.arr(1000, 2000))
        upstream.verify(1, getRequestedFor(urlEqualTo(proxyPath)))
      }
    }

    "return default intervals when the upstream XML is invalid" in {
      authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo", "agent-456")
      upstream.stubFor(get(urlEqualTo(proxyPath)).willReturn(aResponse().withStatus(200).withBody("<invalid")))

      val response = request()
      response.status shouldBe 200
      response.json shouldBe Json.obj("browserInvocationInterval" -> 1000, "businessServiceIntervals" -> Json.arr(1000, 5000))
    }

    "not use defaults when the proxy returns an error" in {
      authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo", "agent-456")
      upstream.stubFor(get(urlEqualTo(proxyPath)).willReturn(aResponse().withStatus(500)))

      request().status shouldBe 500
      upstream.verify(1, getRequestedFor(urlEqualTo(proxyPath)))
    }

    "reject an authenticated trader without contacting the proxy" in {
      authorise("Organisation", "HMRC-EU-REF-ORG", "VATRegNo", "123456789")

      request().status shouldBe 403
      upstream.verify(0, getRequestedFor(urlPathMatching("/client-exchange-proxy/.*")))
    }

    "reject unauthorised requests without contacting the proxy" in {
      upstream.stubFor(
        post(urlEqualTo("/auth/authorise"))
          .willReturn(aResponse().withStatus(401).withHeader("WWW-Authenticate", """MDTP detail="MissingBearerToken""""))
      )

      request().status shouldBe 401
      upstream.verify(0, getRequestedFor(urlPathMatching("/client-exchange-proxy/.*")))
    }
  }
}
