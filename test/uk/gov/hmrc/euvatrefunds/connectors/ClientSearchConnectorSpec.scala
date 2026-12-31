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
import uk.gov.hmrc.euvatrefunds.models.requests.ClientSearch
import uk.gov.hmrc.euvatrefunds.models.responses.{ClientSearchResponse, ClientSearchResult}
import uk.gov.hmrc.http.{Authorization, HeaderCarrier, UpstreamErrorResponse}
import uk.gov.hmrc.http.test.{HttpClientV2Support, WireMockSupport}

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future

class ClientSearchConnectorSpec
    extends AnyWordSpec
    with Matchers
    with ScalaFutures
    with IntegrationPatience
    with WireMockSupport
    with HttpClientV2Support {

  private given HeaderCarrier = HeaderCarrier(authorization = Some(Authorization("Bearer test-token")))

  private lazy val appConfig = new AppConfig(
    Configuration(
      ConfigFactory.parseString(
        s"""
       |appName = euvat-refunds
       |microservice.services.rds-datacache-proxy.host = "$wireMockHost"
       |microservice.services.rds-datacache-proxy.protocol = "http"
       |microservice.services.rds-datacache-proxy.port = $wireMockPort
       |microservice.services.euvat-stubs.host = "$wireMockHost"
       |microservice.services.euvat-stubs.protocol = "http"
       |microservice.services.euvat-stubs.port = $wireMockPort
       |""".stripMargin
      )
    )
  )

  private lazy val proxy = new RdsCacheProxyConnector(appConfig, httpClientV2)
  private lazy val stubs = new EuVatStubsConnector(appConfig, httpClientV2)
  private val response =
    """{"clients":[{"clientName":"Trader Name","vatRegistrationNumber":"099900001","clientReference":"Client001"}],"totalCount":1}"""
  private val expected = ClientSearchResponse(List(ClientSearchResult(Some("Trader Name"), "099900001", Some("Client001"))), 1)

  Seq(
    ("proxy", "/rds-datacache-proxy/euvat/agent/client-list/search", (search: ClientSearch) => proxy.searchClients(search)),
    ("stub", "/euvat-stubs/euvat/agent/client-list/search", (search: ClientSearch) => stubs.searchClients(search))
  ).foreach { (label, path, searchClients: ClientSearch => Future[ClientSearchResponse]) =>
    s"The $label client search connector" should {
      "send each criterion with its specified paging parameters and forward authorisation" in {
        val searches = Seq(
          (ClientSearch.Name("O'Neil & Sons"), "name", "O'Neil & Sons", Some("0")),
          (ClientSearch.Vrn("099900001"), "vrn", "099900001", Some("1")),
          (ClientSearch.AgentReference("ref + 1"), "agent_ref", "ref + 1", Some("2"))
        )
        searches.foreach { (search, parameter, value, sort) =>
          reset()
          var request = get(urlPathEqualTo(path))
            .withQueryParam(parameter, equalTo(value))
            .withHeader("Authorization", equalTo("Bearer test-token"))
          Seq("name", "vrn", "agent_ref").filterNot(_ == parameter).foreach { other =>
            request = request.withQueryParam(other, absent())
          }
          sort match
            case Some(column) if parameter == "vrn" =>
              request = request
                .withQueryParam("start", absent())
                .withQueryParam("count", absent())
                .withQueryParam("sort", equalTo(column))
                .withQueryParam("order", absent())
            case Some(column) =>
              request = request
                .withQueryParam("start", equalTo("0"))
                .withQueryParam("count", equalTo("30"))
                .withQueryParam("sort", equalTo(column))
                .withQueryParam("order", equalTo("ASC"))
          stubFor(request.willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(response)))

          searchClients(search).futureValue shouldBe expected
          verify(1, getRequestedFor(urlPathEqualTo(path)).withQueryParam(parameter, equalTo(value)))
        }
      }

      "return an empty list and propagate upstream failures and invalid responses" in {
        reset()
        stubFor(get(urlPathEqualTo(path)).willReturn(aResponse().withStatus(200).withBody("""{"clients":[],"totalCount":0}""")))
        searchClients(ClientSearch.Vrn("123")).futureValue shouldBe ClientSearchResponse(Nil, 0)

        reset()
        stubFor(get(urlPathEqualTo(path)).willReturn(aResponse().withStatus(500)))
        searchClients(ClientSearch.Vrn("123")).failed.futureValue shouldBe a[UpstreamErrorResponse]

        reset()
        stubFor(get(urlPathEqualTo(path)).willReturn(aResponse().withStatus(200).withBody("""{"clients":[]}""")))
        searchClients(ClientSearch.Vrn("123")).failed.futureValue shouldBe a[Exception]
      }

      "send custom pagination and ordering for name and reference searches" in {
        Seq(
          (ClientSearch.Name("Trader", 60, 10, "DESC"), "name", "Trader", "0"),
          (ClientSearch.AgentReference("Ref", 60, 10, "DESC"), "agent_ref", "Ref", "2")
        ).foreach { (search, parameter, value, sort) =>
          reset()
          stubFor(
            get(urlPathEqualTo(path))
              .withQueryParam(parameter, equalTo(value))
              .withQueryParam("start", equalTo("60"))
              .withQueryParam("count", equalTo("10"))
              .withQueryParam("sort", equalTo(sort))
              .withQueryParam("order", equalTo("DESC"))
              .willReturn(aResponse().withStatus(200).withBody(response))
          )
          searchClients(search).futureValue shouldBe expected
        }
      }
    }
  }
}
