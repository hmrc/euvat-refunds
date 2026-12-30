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

package uk.gov.hmrc.euvatrefunds.controllers

import org.mockito.ArgumentMatchers.{any, anyInt, eq as eqTo}
import org.mockito.Mockito.{never, verify, when}
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.libs.json.Json
import play.api.mvc.{AnyContent, BodyParser, Request, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.euvatrefunds.actions.AuthAction
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.models.SubmissionSubmitter
import uk.gov.hmrc.euvatrefunds.models.requests.AuthenticatedRequest
import uk.gov.hmrc.euvatrefunds.models.responses.{AgentClient, AgentClientList, ClientListDownloadStatusResponse, TraderKnownFactsResponse}
import uk.gov.hmrc.euvatrefunds.services.EuVatCacheService
import uk.gov.hmrc.http.{HeaderCarrier, SessionId, UnauthorizedException}

import scala.concurrent.{ExecutionContext, Future}

class EuVatCacheControllerSpec extends AnyWordSpec with Matchers with ScalaFutures with MockitoSugar {

  implicit val ec: ExecutionContext = ExecutionContext.global
  implicit val hc: HeaderCarrier = HeaderCarrier()

  private val service = mock[EuVatCacheService]
  private val appConfig = mock[AppConfig]

  when(appConfig.serviceName).thenReturn("EUVAT")
  when(appConfig.gracePeriodSeconds).thenReturn(14400)

  private def authAction(identifier: String = "AgentRefNo", agent: Boolean = true): AuthAction = new AuthAction {
    override def parser: BodyParser[AnyContent] = stubControllerComponents().parsers.defaultBodyParser
    override protected def executionContext: ExecutionContext = ec

    override def invokeBlock[A](
      request: Request[A],
      block: AuthenticatedRequest[A] => Future[Result]
    ): Future[Result] = {
      val fakeAuthReq = AuthenticatedRequest(
        request,
        credId          = "cred-123",
        sessionId       = SessionId("session-123"),
        identifierName  = identifier,
        identifierValue = "999108",
        submitter       = if agent then SubmissionSubmitter.Agent else SubmissionSubmitter.Company
      )
      block(fakeAuthReq)
    }
  }

  private val controller = new EuVatCacheController(authAction(), service, appConfig, stubControllerComponents())

  private def clientListController(identifier: String, service: EuVatCacheService, isAgent: Boolean = true): EuVatCacheController =
    new EuVatCacheController(authAction(identifier, isAgent), service, appConfig, stubControllerComponents())

  private val facts = TraderKnownFactsResponse(
    vatRegNumber = 123456789,
    traderName   = Some("ABC GmbH"),
    tradeClass   = Some("8765")
  )

  private def callEndpoint() =
    controller.getTraderKnownFacts()(FakeRequest(GET, "/traders/getTraderKnownFacts"))

  private def callClientListStatusEndpoint(): Future[Result] =
    controller.getClientListDownloadStatus()(FakeRequest(GET, "/client-list-status"))

  "EuVatCacheController.getKnownFacts" should {

    "return 200 with JSON when service returns known facts" in {
      when(service.retrieveTraderKnownFacts(any())(any()))
        .thenReturn(Future.successful(Some(facts)))

      val result = callEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.toJson(facts)
    }

    "return 200 even if tradeClass is missing (controller does not throw)" in {
      when(service.retrieveTraderKnownFacts(any())(any()))
        .thenReturn(Future.successful(Some(facts.copy(tradeClass = None))))

      val result = callEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.toJson(facts.copy(tradeClass = None))
    }

    "return 200 even if VRN is missing (controller does not throw)" in {
      when(service.retrieveTraderKnownFacts(any())(any()))
        .thenReturn(Future.successful(Some(facts.copy(vatRegNumber = 0))))

      val result = callEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.toJson(facts.copy(vatRegNumber = 0))
    }

    "return JSON null when no known facts are present" in {
      when(service.retrieveTraderKnownFacts(any())(any()))
        .thenReturn(Future.successful(None))

      val result = callEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe play.api.libs.json.JsNull
    }
  }

  "EuVatCacheController.getClientListDownloadStatus" should {

    "return 200 with status -1 when an update is required" in {
      val response = ClientListDownloadStatusResponse("-1")

      when(service.getClientListDownloadStatus(any[String], any[String], any[Int])(any[HeaderCarrier]))
        .thenReturn(Future.successful(response))

      val result = callClientListStatusEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("status" -> "-1")
    }

    "return 200 with status 0 when an update is in progress" in {
      val response = ClientListDownloadStatusResponse("0")

      when(service.getClientListDownloadStatus(any[String], any[String], any[Int])(any[HeaderCarrier]))
        .thenReturn(Future.successful(response))

      val result = callClientListStatusEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("status" -> "0")
    }

    "return 200 with status 1 when the last update succeeded" in {
      val response = ClientListDownloadStatusResponse("1")

      when(service.getClientListDownloadStatus(any[String], any[String], any[Int])(any[HeaderCarrier]))
        .thenReturn(Future.successful(response))

      val result = callClientListStatusEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("status" -> "1")
    }

    "return 200 with status 2 when the last update failed" in {
      val response = ClientListDownloadStatusResponse("2")

      when(service.getClientListDownloadStatus(any[String], any[String], any[Int])(any[HeaderCarrier]))
        .thenReturn(Future.successful(response))

      val result = callClientListStatusEndpoint()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("status" -> "2")
    }

    "return an internal server error when the service fails" in {
      val exception = new RuntimeException("Service unavailable")
      when(service.getClientListDownloadStatus(any[String], any[String], any[Int])(any[HeaderCarrier]))
        .thenReturn(Future.failed(exception))

      val result = callClientListStatusEndpoint()
      status(result) shouldBe INTERNAL_SERVER_ERROR
    }

    "EuVatCacheController.getAllClients" should {
      "return the requested page for both agent enrolments" in {
        Seq("AgentRefNo", "VATAgentRefNo").foreach { identifier =>
          val service = mock[EuVatCacheService]
          val response = AgentClientList(List(AgentClient(Some("Client"), "001234567", None)), 25)
          when(service.getAllClients(eqTo(10), eqTo(5))(any[HeaderCarrier])).thenReturn(Future.successful(response))

          val result = clientListController(identifier, service).getAllClients(10, 5)(FakeRequest(GET, "/agents/client-list"))
          status(result)        shouldBe OK
          contentAsJson(result) shouldBe Json.toJson(response)
          verify(service).getAllClients(eqTo(10), eqTo(5))(any[HeaderCarrier])
        }
      }

      "reject non-agent enrolments without calling the service" in {
        val service = mock[EuVatCacheService]
        val result = clientListController("VATRegNo", service).getAllClients(0, 10)(FakeRequest(GET, "/agents/client-list"))
        status(result) shouldBe FORBIDDEN
        verify(service, never()).getAllClients(anyInt(), anyInt())(any[HeaderCarrier])
      }

      "reject non-agents before checking enrolment or pagination" in {
        Seq(("AgentRefNo", 0), ("VATRegNo", -1)).foreach { (identifier, start) =>
          val service = mock[EuVatCacheService]
          val result = clientListController(identifier, service, isAgent = false).getAllClients(start, 10)(FakeRequest(GET, "/agents/client-list"))
          val error = result.failed.futureValue
          error            shouldBe a[UnauthorizedException]
          error.getMessage shouldBe "User is not an agent"
          verify(service, never()).getAllClients(anyInt(), anyInt())(any[HeaderCarrier])
        }
      }

      "reject invalid pagination without calling the service" in {
        Seq((-1, 10), (0, 0), (0, -1)).foreach { (start, count) =>
          val service = mock[EuVatCacheService]
          val result = clientListController("AgentRefNo", service).getAllClients(start, count)(FakeRequest(GET, "/agents/client-list"))
          status(result)        shouldBe BAD_REQUEST
          contentAsJson(result) shouldBe Json.obj("error" -> "start must be non-negative and count must be positive")
          verify(service, never()).getAllClients(anyInt(), anyInt())(any[HeaderCarrier])
        }
      }
    }
  }
}
