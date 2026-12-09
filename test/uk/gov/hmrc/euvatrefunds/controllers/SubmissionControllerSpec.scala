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

import org.mockito.ArgumentMatchers.{any, eq as mockitoEq}
import org.mockito.Mockito.{reset, verify, when}
import org.scalatest.BeforeAndAfterEach
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.mvc.{AnyContent, BodyParser, Request, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import play.api.libs.json.Json
import uk.gov.hmrc.euvatrefunds.actions.AuthAction
import uk.gov.hmrc.euvatrefunds.models.{FinalValidationError, FinalValidationException}
import uk.gov.hmrc.euvatrefunds.models.requests.AuthenticatedRequest
import uk.gov.hmrc.euvatrefunds.models.responses.SubmitApplicationResponse
import uk.gov.hmrc.euvatrefunds.services.SubmitApplicationService
import uk.gov.hmrc.http.{HeaderCarrier, SessionId}

import java.time.LocalDateTime
import scala.concurrent.{ExecutionContext, Future}

class SubmissionControllerSpec extends AnyWordSpec with Matchers with ScalaFutures with MockitoSugar with BeforeAndAfterEach {

  implicit val ec: ExecutionContext = ExecutionContext.global
  implicit val hc: HeaderCarrier = HeaderCarrier()

  private val service = mock[SubmitApplicationService]
  private val authAction: AuthAction = new AuthAction {
    override def parser: BodyParser[AnyContent] = stubControllerComponents().parsers.defaultBodyParser
    override protected def executionContext: ExecutionContext = ec

    override def invokeBlock[A](
      request: Request[A],
      block: AuthenticatedRequest[A] => Future[Result]
    ): Future[Result] =
      block(
        AuthenticatedRequest(
          request,
          credId          = "cred-123",
          sessionId       = SessionId("session-123"),
          identifierName  = "VatRegNo",
          identifierValue = "999108"
        )
      )
  }

  private val controller = new SubmissionController(authAction, service, stubControllerComponents())

  override def beforeEach(): Unit = {
    super.beforeEach()
    reset(service)
  }

  "SubmissionController.submitRefundApplication" should {
    "accept a GET without a body and return the application number and submission date time" in {
      val submissionDateTime = LocalDateTime.parse("2026-12-02T13:00:00")
      when(service.submit(mockitoEq(123L), mockitoEq("VatRegNo"), mockitoEq("999108"))(any()))
        .thenReturn(Future.successful(SubmitApplicationResponse("GB12345", submissionDateTime)))

      val result = controller.submitRefundApplication(123L)(FakeRequest(GET, "/submit-refund-application/123"))

      status(result)                                                   shouldBe OK
      (contentAsJson(result) \ "applicationNumber").as[String]         shouldBe "GB12345"
      (contentAsJson(result) \ "submissionDateTime").as[LocalDateTime] shouldBe submissionDateTime
      verify(service).submit(mockitoEq(123L), mockitoEq("VatRegNo"), mockitoEq("999108"))(any())
    }

    "return HTTP 500 when submission processing fails" in {
      when(service.submit(mockitoEq(123L), mockitoEq("VatRegNo"), mockitoEq("999108"))(any()))
        .thenReturn(Future.failed(new IllegalStateException("XSD validation failed")))

      val result = controller.submitRefundApplication(123L)(FakeRequest(GET, "/submit-refund-application/123"))

      status(result) shouldBe INTERNAL_SERVER_ERROR

      contentAsJson(result) shouldBe Json.obj(
        "status"  -> 500,
        "code"    -> "INTERNAL_SERVER_ERROR",
        "message" -> "Failed to submit VAT refund application"
      )
    }

    "return HTTP 422 with the error code and message when final validation fails" in {
      when(service.submit(mockitoEq(123L), mockitoEq("VatRegNo"), mockitoEq("999108"))(any()))
        .thenReturn(Future.failed(FinalValidationException(FinalValidationError.AlreadySubmitted)))

      val result = controller.submitRefundApplication(123L)(FakeRequest(GET, "/submit-refund-application/123"))

      status(result) shouldBe UNPROCESSABLE_ENTITY
      contentAsJson(result) shouldBe Json.obj(
        "status"  -> 422,
        "code"    -> "ALREADY_SUBMITTED",
        "message" -> "This application has already been submitted"
      )
    }
  }
}
