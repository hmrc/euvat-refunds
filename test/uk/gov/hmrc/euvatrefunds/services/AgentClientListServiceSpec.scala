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

import org.mockito.ArgumentMatchers.{any, eq as eqTo}
import org.mockito.Mockito.{never, verify, when}
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.connectors.{EuVatStubsConnector, RdsCacheProxyConnector}
import uk.gov.hmrc.euvatrefunds.models.responses.AgentClientList
import uk.gov.hmrc.http.HeaderCarrier

import scala.concurrent.Future

class AgentClientListServiceSpec extends AnyWordSpec with Matchers with ScalaFutures with MockitoSugar {
  private given HeaderCarrier = HeaderCarrier()
  private def config(stubbed: Boolean): Configuration =
    Configuration("feature-switch.rds-datacache-stubbed" -> stubbed)

  "AgentClientListService" should {
    "forward pagination and return the connector response" in {
      val connector = mock[RdsCacheProxyConnector]
      val stubs = mock[EuVatStubsConnector]
      val response = AgentClientList(Nil, 25)
      when(connector.getAgentClientList(eqTo(10), eqTo(5))(any[HeaderCarrier])).thenReturn(Future.successful(response))

      new AgentClientListService(connector, stubs, config(false)).getAllClients(10, 5).futureValue shouldBe response
      verify(connector).getAgentClientList(eqTo(10), eqTo(5))(any[HeaderCarrier])
      verify(stubs, never()).getAgentClientList(eqTo(10), eqTo(5))(any[HeaderCarrier])
    }

    "use the stub connector when the cache stub toggle is enabled" in {
      val connector = mock[RdsCacheProxyConnector]
      val stubs = mock[EuVatStubsConnector]
      val response = AgentClientList(Nil, 21)
      when(stubs.getAgentClientList(eqTo(20), eqTo(5))(any[HeaderCarrier])).thenReturn(Future.successful(response))

      new AgentClientListService(connector, stubs, config(true)).getAllClients(20, 5).futureValue shouldBe response
      verify(stubs).getAgentClientList(eqTo(20), eqTo(5))(any[HeaderCarrier])
      verify(connector, never()).getAgentClientList(eqTo(20), eqTo(5))(any[HeaderCarrier])
    }

    "propagate failures from the selected connector" in {
      Seq(false, true).foreach { stubbed =>
        val connector = mock[RdsCacheProxyConnector]
        val stubs = mock[EuVatStubsConnector]
        val failure = new RuntimeException("upstream failure")
        if stubbed then when(stubs.getAgentClientList(eqTo(0), eqTo(10))(any[HeaderCarrier])).thenReturn(Future.failed(failure))
        else when(connector.getAgentClientList(eqTo(0), eqTo(10))(any[HeaderCarrier])).thenReturn(Future.failed(failure))

        new AgentClientListService(connector, stubs, config(stubbed)).getAllClients(0, 10).failed.futureValue shouldBe failure
      }
    }
  }
}
