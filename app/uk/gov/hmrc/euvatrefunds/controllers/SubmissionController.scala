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

import com.google.inject.Inject
import play.api.Logging
import play.api.libs.json.Json
import play.api.mvc.{Action, AnyContent, ControllerComponents}
import uk.gov.hmrc.euvatrefunds.actions.AuthAction
import uk.gov.hmrc.euvatrefunds.models.FinalValidationException
import uk.gov.hmrc.euvatrefunds.models.responses.ErrorResponse
import uk.gov.hmrc.euvatrefunds.services.SubmitApplicationService
import uk.gov.hmrc.play.bootstrap.backend.controller.BackendController

import scala.concurrent.ExecutionContext

class SubmissionController @Inject() (
  authorise: AuthAction,
  service: SubmitApplicationService,
  val cc: ControllerComponents
)(implicit ec: ExecutionContext)
    extends BackendController(cc)
    with Logging {

  def submitRefundApplication(applicationId: Long): Action[AnyContent] =
    authorise.async { implicit request =>
      val messages = messagesApi.preferred(request)

      service
        .submit(applicationId, request.identifierName, request.identifierValue, request.submitter)
        .map(response => Ok(Json.toJson(response)))
        .recover {
          case FinalValidationException(error) =>
            logger.warn(s"Final validation failed for VAT refund application $applicationId - ${error.check} ${error.code}")
            UnprocessableEntity(Json.toJson(ErrorResponse(UNPROCESSABLE_ENTITY, error.code, messages(error.messageKey))))
          case ex: Exception =>
            logger.error(s"Failed to submit VAT refund application $applicationId", ex)
            InternalServerError(
              Json.toJson(ErrorResponse(INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", messages("Failed to submit VAT refund application")))
            )
        }
    }
}
