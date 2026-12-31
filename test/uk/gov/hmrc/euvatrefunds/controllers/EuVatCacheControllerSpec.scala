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

import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq as eqTo
import org.mockito.Mockito.{never, reset, verify, when}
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
import uk.gov.hmrc.euvatrefunds.models.responses.{ClientListDownloadStatusResponse, HasClientResponse, TraderKnownFactsResponse}
import uk.gov.hmrc.euvatrefunds.services.EuVatCacheService
import uk.gov.hmrc.http.{HeaderCarrier, SessionId}

import scala.concurrent.{ExecutionContext, Future}

class EuVatCacheControllerSpec extends AnyWordSpec with Matchers with ScalaFutures with MockitoSugar {

  implicit val ec: ExecutionContext = ExecutionContext.global
  implicit val hc: HeaderCarrier = HeaderCarrier()

  private val service = mock[EuVatCacheService]
  private val appConfig = mock[AppConfig]

  when(appConfig.serviceName).thenReturn("EUVAT")
  when(appConfig.gracePeriodSeconds).thenReturn(14400)

  // Mock AuthAction so it *invokes the block*
  private val authAction: AuthAction = new AuthAction {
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
        identifierName  = "AgentRefNo",
        identifierValue = "999108",
        submitter       = SubmissionSubmitter.Agent
      )
      block(fakeAuthReq)
    }
  }

  private val controller = new EuVatCacheController(authAction, service, appConfig, stubControllerComponents())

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
  }

  "EuVatCacheController.hasClient" should {

    val vrn = "123456789"

    def nonAgentAuthAction: AuthAction = new AuthAction {
      override def parser: BodyParser[AnyContent] = stubControllerComponents().parsers.defaultBodyParser
      override protected def executionContext: ExecutionContext = ec

      override def invokeBlock[A](request: Request[A], block: AuthenticatedRequest[A] => Future[Result]): Future[Result] =
        block(
          AuthenticatedRequest(
            request,
            credId          = "cred-456",
            sessionId       = SessionId("session-456"),
            identifierName  = "VATRegNo",
            identifierValue = "123456789",
            submitter       = SubmissionSubmitter.Company
          )
        )
    }

    def callHasClient(vrnParam: String = vrn, ctrl: EuVatCacheController = controller): Future[Result] =
      ctrl.hasClient(vrnParam)(FakeRequest(GET, s"/agents/has-client/$vrnParam"))

    "return 200 with exists true when the client is in the agent's list" in {
      reset(service)
      when(service.hasClient(eqTo("cred-123"), eqTo(vrn))(any[HeaderCarrier]))
        .thenReturn(Future.successful(HasClientResponse(exists = true)))

      val result = callHasClient()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("exists" -> true)
    }

    "return 200 with exists false when the client is not in the agent's list" in {
      reset(service)
      when(service.hasClient(eqTo("cred-123"), eqTo(vrn))(any[HeaderCarrier]))
        .thenReturn(Future.successful(HasClientResponse(exists = false)))

      val result = callHasClient()

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("exists" -> false)
    }

    "use the credential id from auth" in {
      reset(service)
      when(service.hasClient(any[String], any[String])(any[HeaderCarrier]))
        .thenReturn(Future.successful(HasClientResponse(exists = true)))

      status(callHasClient()) shouldBe OK

      verify(service).hasClient(eqTo("cred-123"), eqTo(vrn))(any[HeaderCarrier])
    }

    "return 403 when the user is not an agent" in {
      reset(service)
      val nonAgentController = new EuVatCacheController(nonAgentAuthAction, service, appConfig, stubControllerComponents())

      val result = callHasClient(ctrl = nonAgentController)

      status(result) shouldBe FORBIDDEN
      verify(service, never()).hasClient(any[String], any[String])(any[HeaderCarrier])
    }

    "return 400 when the VRN is not 9 digits" in {
      reset(service)
      Seq("12345678", "1234567890", "GB1234567", "12345678A").foreach { badVrn =>
        status(callHasClient(badVrn)) shouldBe BAD_REQUEST
      }
      verify(service, never()).hasClient(any[String], any[String])(any[HeaderCarrier])
    }

    "return 500 when the service fails" in {
      reset(service)
      when(service.hasClient(any[String], any[String])(any[HeaderCarrier]))
        .thenReturn(Future.failed(new RuntimeException("Service unavailable")))

      status(callHasClient()) shouldBe INTERNAL_SERVER_ERROR
    }
  }

}
