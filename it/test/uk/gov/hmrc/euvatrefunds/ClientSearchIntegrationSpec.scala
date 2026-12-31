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

class ClientSearchIntegrationSpec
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

  private val proxyPath = "/rds-datacache-proxy/euvat/agent/client-list/search"

  private def authorise(affinity: String, enrolment: String, identifier: String): Unit =
    upstream.stubFor(
      post(urlEqualTo("/auth/authorise"))
        .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(
          Json.stringify(Json.obj(
            "affinityGroup" -> affinity,
            "optionalCredentials" -> Json.obj("providerId" -> "credential-123", "providerType" -> "GovernmentGateway"),
            "allEnrolments" -> Json.arr(Json.obj(
              "key" -> enrolment,
              "state" -> "Activated",
              "identifiers" -> Json.arr(Json.obj("key" -> identifier, "value" -> "123456789"))
            ))
          ))
        ))
    )

  private def request(query: String) =
    app.injector.instanceOf[WSClient]
      .url(s"http://localhost:$port/euvat-refunds/agents/client-list/search$query")
      .withHttpHeaders("Authorization" -> "Bearer test-token", "X-Session-ID" -> "session-test")
      .get()
      .futureValue

  "The agent client-search endpoint" should {
    "return the selected client's details, forwarding authentication and the requested criterion" in {
      val body = Json.obj(
        "clients" -> Json.arr(Json.obj(
          "clientName" -> "TraderName1 TraderName2 TraderName3",
          "vatRegistrationNumber" -> "099900001",
          "clientReference" -> "Client001"
        )),
        "totalCount" -> 1
      )
      Seq(("name", "Trader"), ("vrn", "099900001"), ("agent_ref", "Client001")).foreach { (parameter, value) =>
        upstream.resetAll()
        authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo")
        upstream.stubFor(
          get(urlPathEqualTo(proxyPath))
            .withQueryParam(parameter, equalTo(value))
            .withHeader("Authorization", equalTo("Bearer test-token"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(Json.stringify(body)))
        )

        val response = request(s"?$parameter=$value")
        response.status shouldBe 200
        response.json shouldBe body
        upstream.verify(1, getRequestedFor(urlPathEqualTo(proxyPath)).withQueryParam(parameter, equalTo(value)))
      }
    }

    "reject missing, blank, or multiple criteria without calling the proxy" in {
      authorise("Agent", "HMRC-NOVRN-AGNT", "VATAgentRefNo")
      Seq("", "?name=", "?name=%20", "?name=Trader&vrn=099900001").foreach { query =>
        request(query).status shouldBe 400
      }
      upstream.verify(0, getRequestedFor(urlPathEqualTo(proxyPath)))
    }

    "forward custom pagination and sort order for name and reference searches" in {
      authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo")
      Seq(("name", "Trader", "0"), ("agent_ref", "Ref", "2")).foreach { (parameter, value, sort) =>
        upstream.stubFor(
          get(urlPathEqualTo(proxyPath))
            .withQueryParam(parameter, equalTo(value))
            .withQueryParam("start", equalTo("30"))
            .withQueryParam("count", equalTo("10"))
            .withQueryParam("sort", equalTo(sort))
            .withQueryParam("order", equalTo("DESC"))
            .willReturn(aResponse().withStatus(200).withBody("""{"clients":[],"totalCount":0}"""))
        )
        request(s"?$parameter=$value&start=30&count=10&order=DESC").status shouldBe 200
      }
    }

    "reject invalid pagination and ordering without calling the proxy" in {
      authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo")
      Seq("start=-1", "count=0", "count=-1", "order=INVALID", "start=invalid", "count=invalid").foreach { parameter =>
        request(s"?name=Trader&$parameter").status shouldBe 400
      }
      upstream.verify(0, getRequestedFor(urlPathEqualTo(proxyPath)))
    }

    "return empty results and preserve nullable client fields" in {
      authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo")
      val empty = Json.obj("clients" -> Json.arr(), "totalCount" -> 0)
      val nullable = Json.obj(
        "clients" -> Json.arr(Json.obj(
          "clientName" -> play.api.libs.json.JsNull,
          "vatRegistrationNumber" -> "099900001",
          "clientReference" -> play.api.libs.json.JsNull
        )),
        "totalCount" -> 1
      )
      upstream.stubFor(get(urlPathEqualTo(proxyPath)).withQueryParam("name", equalTo("None"))
        .willReturn(aResponse().withStatus(200).withBody(Json.stringify(empty))))
      upstream.stubFor(get(urlPathEqualTo(proxyPath)).withQueryParam("name", equalTo("Nullable"))
        .willReturn(aResponse().withStatus(200).withBody(Json.stringify(nullable))))

      request("?name=None").json shouldBe empty
      request("?name=Nullable").json shouldBe nullable
    }

    "surface an upstream failure rather than returning an empty list" in {
      authorise("Agent", "HMCE-VAT-AGNT", "AgentRefNo")
      upstream.stubFor(get(urlPathEqualTo(proxyPath)).willReturn(aResponse().withStatus(500)))

      request("?name=Trader").status shouldBe 502
    }

    "reject a trader and unauthorised requests without calling the proxy" in {
      authorise("Organisation", "HMRC-EU-REF-ORG", "VATRegNo")
      request("?name=Trader").status shouldBe 403
      upstream.verify(0, getRequestedFor(urlPathEqualTo(proxyPath)))

      upstream.resetAll()
      upstream.stubFor(post(urlEqualTo("/auth/authorise")).willReturn(aResponse().withStatus(401)))
      request("?name=Trader").status shouldBe 401
      upstream.verify(0, getRequestedFor(urlPathEqualTo(proxyPath)))
    }
  }
}
