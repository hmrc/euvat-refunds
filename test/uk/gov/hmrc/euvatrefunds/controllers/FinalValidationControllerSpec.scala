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
import org.mockito.Mockito.{reset, when}
import org.scalatest.BeforeAndAfterEach
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.libs.json.Json
import play.api.mvc.{AnyContent, BodyParser, Request, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.euvatrefunds.actions.AuthAction
import uk.gov.hmrc.euvatrefunds.models.requests.AuthenticatedRequest
import uk.gov.hmrc.euvatrefunds.models.FinalValidationResult
import uk.gov.hmrc.euvatrefunds.services.FinalValidationService
import uk.gov.hmrc.http.SessionId

import scala.concurrent.{ExecutionContext, Future}

class FinalValidationControllerSpec extends AnyWordSpec with Matchers with MockitoSugar with BeforeAndAfterEach {

  implicit val ec: ExecutionContext = ExecutionContext.global
  private val service = mock[FinalValidationService]

  private val authAction: AuthAction = new AuthAction {
    override def parser: BodyParser[AnyContent] = stubControllerComponents().parsers.defaultBodyParser
    override protected def executionContext: ExecutionContext = ec

    override def invokeBlock[A](request: Request[A], block: AuthenticatedRequest[A] => Future[Result]): Future[Result] =
      block(AuthenticatedRequest(request, "cred-123", SessionId("session-123"), "VatRegNo", "999108"))
  }

  private val controller = new FinalValidationController(authAction, service, stubControllerComponents())
  private val request = FakeRequest(GET, "/final-validation/133")

  override def beforeEach(): Unit = {
    super.beforeEach()
    reset(service)
  }

  "FinalValidationController.finalValidation" should {
    "return 200 with valid true when all checks pass" in {
      when(service.validate(mockitoEq(133L))(any())).thenReturn(Future.successful(FinalValidationResult.Passed))

      val result = controller.finalValidation(133L)(request)

      status(result)        shouldBe OK
      contentAsJson(result) shouldBe Json.obj("valid" -> true)
    }

    "return 422 with the failed check details" in {
      when(service.validate(mockitoEq(133L))(any())).thenReturn(Future.successful(FinalValidationResult.AlreadySubmitted))

      val result = controller.finalValidation(133L)(request)

      status(result) shouldBe UNPROCESSABLE_ENTITY
      contentAsJson(result) shouldBe Json.obj(
        "valid" -> false,
        "check" -> "F7.4(c)",
        "code"  -> "ALREADY_SUBMITTED"
//            "message" -> "This application has already been submitted"
      )
    }

    "return 500 when a downstream call fails" in {
      when(service.validate(mockitoEq(133L))(any())).thenReturn(Future.failed(new RuntimeException("proxy down")))

      val result = controller.finalValidation(133L)(request)

      status(result) shouldBe INTERNAL_SERVER_ERROR
    }
  }
}
