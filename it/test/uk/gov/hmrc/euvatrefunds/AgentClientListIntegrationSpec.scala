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

class AgentClientListIntegrationSpec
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
        "microservice.services.rds-datacache-proxy.protocol" -> "http",
        "microservice.services.rds-datacache-proxy.host" -> "localhost",
        "microservice.services.rds-datacache-proxy.port" -> upstream.port(),
        "feature-switch.rds-datacache-stubbed" -> false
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

  private val endpointPath = "/euvat-refunds/agents/client-list"
  private val proxyPath    = "/rds-datacache-proxy/euvat/agent/client-list"
  private val authPath     = "/auth/authorise"

  private def authorise(affinity: String, enrolment: String, identifier: String, value: String): Unit =
    upstream.stubFor(
      post(urlEqualTo(authPath))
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

  private def request(query: (String, String)*) =
    app.injector.instanceOf[WSClient]
      .url(s"http://localhost:$port$endpointPath")
      .withHttpHeaders("Authorization" -> "Bearer test-token", "X-Session-ID" -> "session-test")
      .withQueryStringParameters(query*)
      .get()
      .futureValue

  private def proxyRequest(start: String, count: String) =
    get(urlPathEqualTo(proxyPath))
      .withQueryParam("start", equalTo(start))
      .withQueryParam("count", equalTo(count))

  private def proxyRequested(start: String, count: String) =
    getRequestedFor(urlPathEqualTo(proxyPath))
      .withQueryParam("start", equalTo(start))
      .withQueryParam("count", equalTo(count))

  private val clientListJson =
    Json.obj(
      "clients" -> Json.arr(Json.obj(
        "clientName" -> "Name",
        "vatRegistrationNumber" -> "123456789",
        "clientReference" -> "ref"
      )),
      "totalCount" -> 1
    )

  "The agent client-list endpoint" should {
    "default start and count and return the upstream client list" in {
      authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo", "agent-456")
      upstream.stubFor(
        proxyRequest("0", "10")
          .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(Json.stringify(clientListJson)))
      )

      val response = request()
      response.status shouldBe 200
      response.json shouldBe clientListJson
      upstream.verify(1, proxyRequested("0", "10"))
      upstream.verify(1, proxyRequested("0", "10").withHeader("Authorization", equalTo("Bearer test-token")))
    }

    "forward the requested start and count and allow absent client fields" in {
      authorise("Agent", "HMRC-NOVRN-AGNT", "VATAgentRefNo", "agent-456")
      val responseJson = Json.obj(
        "clients" -> Json.arr(Json.obj("vatRegistrationNumber" -> "001234567")),
        "totalCount" -> 1
      )
      upstream.stubFor(
        proxyRequest("20", "5")
          .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(Json.stringify(responseJson)))
      )

      val response = request("start" -> "20", "count" -> "5")
      response.status shouldBe 200
      response.json shouldBe responseJson
      upstream.verify(1, proxyRequested("20", "5"))
    }

    "return an empty page with a nonzero total count" in {
      authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo", "agent-456")
      val responseJson = Json.obj("clients" -> Json.arr(), "totalCount" -> 3)
      upstream.stubFor(
        proxyRequest("20", "5")
          .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(Json.stringify(responseJson)))
      )

      val response = request("start" -> "20", "count" -> "5")
      response.status shouldBe 200
      response.json shouldBe responseJson
    }

    "reject negative start and non-positive count without contacting the proxy" in {
      authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo", "agent-456")

      request("start" -> "-1", "count" -> "10").status shouldBe 400
      request("start" -> "0", "count" -> "0").status shouldBe 400
      request("start" -> "0", "count" -> "-1").status shouldBe 400
      request("start" -> "invalid").status shouldBe 400
      upstream.verify(0, getRequestedFor(urlPathEqualTo(proxyPath)))
    }

    "propagate upstream failures" in {
      authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo", "agent-456")
      upstream.stubFor(
        proxyRequest("0", "10").willReturn(aResponse().withStatus(503))
      )

      request().status shouldBe 502
      upstream.verify(1, proxyRequested("0", "10"))
    }

    "reject an authenticated trader without contacting the proxy" in {
      authorise("Organisation", "HMRC-EU-REF-ORG", "VATRegNo", "123456789")

      request().status shouldBe 403
      upstream.verify(0, getRequestedFor(urlPathEqualTo(proxyPath)))
    }

    "reject unauthorised requests without contacting the proxy" in {
      upstream.stubFor(
        post(urlEqualTo(authPath))
          .willReturn(aResponse().withStatus(401).withHeader("WWW-Authenticate", """MDTP detail="MissingBearerToken""""))
      )

      request().status shouldBe 401
      upstream.verify(0, getRequestedFor(urlPathEqualTo(proxyPath)))
    }
  }
}
