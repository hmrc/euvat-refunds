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

import com.typesafe.config.ConfigFactory
import org.mockito.ArgumentMatchers.{any, eq as eqTo}
import org.mockito.Mockito.*
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.connectors.{EuVatStubsConnector, RdsCacheProxyConnector}
import uk.gov.hmrc.euvatrefunds.models.requests.ClientSearch
import uk.gov.hmrc.euvatrefunds.models.responses.ClientSearchResponse
import uk.gov.hmrc.http.HeaderCarrier

import scala.concurrent.{ExecutionContext, Future}

class ClientSearchServiceSpec extends AnyWordSpec with Matchers with MockitoSugar with ScalaFutures {
  private given ExecutionContext = ExecutionContext.global
  private given HeaderCarrier = HeaderCarrier()

  "Client search" should {
    Seq(false, true).foreach { stubbed =>
      s"select the ${if stubbed then "stub" else "proxy"} connector and propagate failures" in {
        val proxy = mock[RdsCacheProxyConnector]
        val stub = mock[EuVatStubsConnector]
        val config = Configuration(ConfigFactory.parseString(s"feature-switch.rds-datacache-stubbed = $stubbed"))
        val service = new EuVatCacheService(proxy, stub, config)
        val search = ClientSearch.Name("Trader")
        val expected = ClientSearchResponse(Nil, 0)
        val failure = new RuntimeException("upstream failure")

        if stubbed then when(stub.searchClients(eqTo(search))(any[HeaderCarrier])).thenReturn(Future.successful(expected), Future.failed(failure))
        else when(proxy.searchClients(eqTo(search))(any[HeaderCarrier])).thenReturn(Future.successful(expected), Future.failed(failure))

        service.searchClients(search).futureValue        shouldBe expected
        service.searchClients(search).failed.futureValue shouldBe failure
        if stubbed then verifyNoInteractions(proxy) else verifyNoInteractions(stub)
      }
    }
  }
}
