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
import org.mockito.Mockito.{verify, when}
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import uk.gov.hmrc.euvatrefunds.connectors.RdsCacheProxyConnector
import uk.gov.hmrc.euvatrefunds.models.responses.AgentClientList
import uk.gov.hmrc.http.HeaderCarrier

import scala.concurrent.Future

class AgentClientListServiceSpec extends AnyWordSpec with Matchers with ScalaFutures with MockitoSugar {
  private given HeaderCarrier = HeaderCarrier()

  "AgentClientListService" should {
    "forward pagination and return the connector response" in {
      val connector = mock[RdsCacheProxyConnector]
      val response = AgentClientList(Nil, 25)
      when(connector.getAgentClientList(eqTo(10), eqTo(5))(any[HeaderCarrier])).thenReturn(Future.successful(response))

      new AgentClientListService(connector).getAllClients(10, 5).futureValue shouldBe response
      verify(connector).getAgentClientList(eqTo(10), eqTo(5))(any[HeaderCarrier])
    }

    "propagate connector failures" in {
      val connector = mock[RdsCacheProxyConnector]
      val failure = new RuntimeException("upstream failure")
      when(connector.getAgentClientList(eqTo(0), eqTo(10))(any[HeaderCarrier])).thenReturn(Future.failed(failure))

      new AgentClientListService(connector).getAllClients(0, 10).failed.futureValue shouldBe failure
    }
  }
}
