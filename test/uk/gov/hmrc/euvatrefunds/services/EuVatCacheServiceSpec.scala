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
import org.mockito.Mockito.*
import org.mockito.ArgumentMatchers.{any, eq as eqTo}
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.connectors.{EuVatStubsConnector, RdsCacheProxyConnector}
import uk.gov.hmrc.euvatrefunds.models.responses.{AgentClientList, ClientListDownloadStatusResponse, TraderKnownFactsResponse}
import uk.gov.hmrc.http.HeaderCarrier

import scala.concurrent.{ExecutionContext, Future}

class EuVatCacheServiceSpec extends AnyWordSpec with Matchers with MockitoSugar with ScalaFutures {

  implicit val ec: ExecutionContext = ExecutionContext.global
  implicit val hc: HeaderCarrier = HeaderCarrier()

  private def config(stubbed: Boolean): Configuration =
    Configuration("feature-switch.rds-datacache-stubbed" -> stubbed)

  "EuVatCacheService.retrieveDirectDebits" should {

    "return the response from the rds cache connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-datacache-stubbed = false
               |""".stripMargin
          )
        )

      val mockCacheConnector: RdsCacheProxyConnector = mock[RdsCacheProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCacheService(mockCacheConnector, mockStubsConnector, configuration)
      val expectedResponse = TraderKnownFactsResponse(
        traderName   = Some("Test Trader"),
        vatRegNumber = 123456
      )

      when(mockCacheConnector.getTraderKnownFacts()(any()))
        .thenReturn(Future.successful(expectedResponse))

      val result = service.retrieveTraderKnownFacts("123456").futureValue

      result shouldBe Some(expectedResponse)
      verify(mockCacheConnector, times(1)).getTraderKnownFacts()(any())
    }

    "return the response from the stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-datacache-stubbed = true
               |""".stripMargin
          )
        )

      val mockCacheConnector: RdsCacheProxyConnector = mock[RdsCacheProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCacheService(mockCacheConnector, mockStubsConnector, configuration)
      val expectedResponse = TraderKnownFactsResponse(
        traderName   = Some("Test Trader"),
        vatRegNumber = 123456
      )

      when(mockStubsConnector.getTraderKnownFacts(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      val result = service.retrieveTraderKnownFacts("123456").futureValue

      result shouldBe Some(expectedResponse)
      verify(mockStubsConnector, times(1)).getTraderKnownFacts(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-datacache-stubbed = false
               |""".stripMargin
          )
        )
      val mockCacheConnector: RdsCacheProxyConnector = mock[RdsCacheProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCacheService(mockCacheConnector, mockStubsConnector, configuration)

      when(mockCacheConnector.getTraderKnownFacts()(any()))
        .thenReturn(Future.failed(failure))

      val result = service.retrieveTraderKnownFacts("123")

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }
    }

  }

  "EuVatCacheService.getAllClients" should {
    "forward pagination and return the connector response" in {
      val connector = mock[RdsCacheProxyConnector]
      val stubs = mock[EuVatStubsConnector]
      val response = AgentClientList(Nil, 25)
      when(connector.getAgentClientList(eqTo(10), eqTo(5))(any[HeaderCarrier])).thenReturn(Future.successful(response))

      new EuVatCacheService(connector, stubs, config(false)).getAllClients(10, 5).futureValue shouldBe response
      verify(connector).getAgentClientList(eqTo(10), eqTo(5))(any[HeaderCarrier])
      verify(stubs, never()).getAgentClientList(eqTo(10), eqTo(5))(any[HeaderCarrier])
    }

    "use the stub connector when the cache stub toggle is enabled" in {
      val connector = mock[RdsCacheProxyConnector]
      val stubs = mock[EuVatStubsConnector]
      val response = AgentClientList(Nil, 21)
      when(stubs.getAgentClientList(eqTo(20), eqTo(5))(any[HeaderCarrier])).thenReturn(Future.successful(response))

      new EuVatCacheService(connector, stubs, config(true)).getAllClients(20, 5).futureValue shouldBe response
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

        new EuVatCacheService(connector, stubs, config(stubbed)).getAllClients(0, 10).failed.futureValue shouldBe failure
      }
    }
  }

  "EuVatCacheService.getClientListDownloadStatus" should {

    "return the response from the rds cache connector when stubbing is disabled" in {
      val configuration = Configuration(
        ConfigFactory.parseString(
          """
            |feature-switch.rds-datacache-stubbed = false
            |""".stripMargin
        )
      )

      val mockCacheConnector = mock[RdsCacheProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCacheService(
        mockCacheConnector,
        mockStubsConnector,
        configuration
      )

      val credentialId = "cred-123"
      val serviceName = "EUVAT"
      val gracePeriod = 14400

      val expectedResponse = ClientListDownloadStatusResponse("1")

      when(
        mockCacheConnector.getClientListDownloadStatus(
          eqTo(credentialId),
          eqTo(serviceName),
          eqTo(gracePeriod)
        )(any[HeaderCarrier])
      ).thenReturn(Future.successful(expectedResponse))

      val result = service
        .getClientListDownloadStatus(credentialId, serviceName, gracePeriod)
        .futureValue

      result shouldBe expectedResponse

      verify(mockCacheConnector, times(1))
        .getClientListDownloadStatus(
          eqTo(credentialId),
          eqTo(serviceName),
          eqTo(gracePeriod)
        )(any[HeaderCarrier])

      verifyNoInteractions(mockStubsConnector)
    }

    "return the response from the stubs connector when stubbing is enabled" in {
      val configuration = Configuration(
        ConfigFactory.parseString(
          """
            |feature-switch.rds-datacache-stubbed = true
            |""".stripMargin
        )
      )

      val mockCacheConnector = mock[RdsCacheProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCacheService(
        mockCacheConnector,
        mockStubsConnector,
        configuration
      )

      val credentialId = "cred-123"
      val serviceName = "EUVAT"
      val gracePeriod = 14400

      val expectedResponse = ClientListDownloadStatusResponse("1")

      when(
        mockStubsConnector.getClientListDownloadStatus(
          eqTo(credentialId),
          eqTo(serviceName),
          eqTo(gracePeriod)
        )(any[HeaderCarrier])
      ).thenReturn(Future.successful(expectedResponse))

      val result = service
        .getClientListDownloadStatus(credentialId, serviceName, gracePeriod)
        .futureValue

      result shouldBe expectedResponse

      verify(mockStubsConnector, times(1))
        .getClientListDownloadStatus(
          eqTo(credentialId),
          eqTo(serviceName),
          eqTo(gracePeriod)
        )(any[HeaderCarrier])

      verifyNoInteractions(mockCacheConnector)
    }

    "pass a custom grace period to the rds cache connector" in {
      val configuration = Configuration(
        ConfigFactory.parseString(
          """
            |feature-switch.rds-datacache-stubbed = false
            |""".stripMargin
        )
      )

      val mockCacheConnector = mock[RdsCacheProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]

      val service = new EuVatCacheService(
        mockCacheConnector,
        mockStubsConnector,
        configuration
      )

      val credentialId = "cred-123"
      val serviceName = "EUVAT"
      val gracePeriod = 3600

      val expectedResponse = ClientListDownloadStatusResponse("0")

      when(
        mockCacheConnector.getClientListDownloadStatus(
          eqTo(credentialId),
          eqTo(serviceName),
          eqTo(gracePeriod)
        )(any[HeaderCarrier])
      ).thenReturn(Future.successful(expectedResponse))

      val result = service
        .getClientListDownloadStatus(
          credentialId,
          serviceName,
          gracePeriod
        )
        .futureValue

      result shouldBe expectedResponse

      verify(mockCacheConnector).getClientListDownloadStatus(
        eqTo(credentialId),
        eqTo(serviceName),
        eqTo(gracePeriod)
      )(any[HeaderCarrier])

      verifyNoInteractions(mockStubsConnector)
    }

    "propagate an exception from the rds cache connector" in {
      val configuration = Configuration(
        ConfigFactory.parseString(
          """
            |feature-switch.rds-datacache-stubbed = false
            |""".stripMargin
        )
      )

      val mockCacheConnector = mock[RdsCacheProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]

      val service = new EuVatCacheService(
        mockCacheConnector,
        mockStubsConnector,
        configuration
      )

      val credentialId = "cred-123"
      val serviceName = "EUVAT"
      val gracePeriod = 14400

      val failure = new RuntimeException("RDS cache connector failed")

      when(
        mockCacheConnector.getClientListDownloadStatus(
          eqTo(credentialId),
          eqTo(serviceName),
          eqTo(gracePeriod)
        )(any[HeaderCarrier])
      ).thenReturn(Future.failed(failure))

      val result = service.getClientListDownloadStatus(
        credentialId,
        serviceName,
        gracePeriod
      )

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }

      verify(mockCacheConnector, times(1))
        .getClientListDownloadStatus(
          eqTo(credentialId),
          eqTo(serviceName),
          eqTo(gracePeriod)
        )(any[HeaderCarrier])

      verifyNoInteractions(mockStubsConnector)
    }

    "propagate an exception from the stubs connector" in {
      val configuration = Configuration(
        ConfigFactory.parseString(
          """
            |feature-switch.rds-datacache-stubbed = true
            |""".stripMargin
        )
      )

      val mockCacheConnector = mock[RdsCacheProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]

      val service = new EuVatCacheService(
        mockCacheConnector,
        mockStubsConnector,
        configuration
      )

      val credentialId = "cred-123"
      val serviceName = "EUVAT"
      val gracePeriod = 14400

      val failure = new RuntimeException("Stubs connector failed")

      when(
        mockStubsConnector.getClientListDownloadStatus(
          eqTo(credentialId),
          eqTo(serviceName),
          eqTo(gracePeriod)
        )(any[HeaderCarrier])
      ).thenReturn(Future.failed(failure))

      val result = service.getClientListDownloadStatus(
        credentialId,
        serviceName,
        gracePeriod
      )

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }

      verify(mockStubsConnector, times(1))
        .getClientListDownloadStatus(
          eqTo(credentialId),
          eqTo(serviceName),
          eqTo(gracePeriod)
        )(any[HeaderCarrier])

      verifyNoInteractions(mockCacheConnector)
    }
  }
}
