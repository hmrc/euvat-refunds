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

import play.api.Logging
import play.api.libs.json.Json
import play.api.mvc.{Action, AnyContent, ControllerComponents}
import uk.gov.hmrc.euvatrefunds.models.responses.ErrorResponse
import uk.gov.hmrc.euvatrefunds.services.{EuVatCacheService, EuVatCandeService, FinalValidationService}
import uk.gov.hmrc.play.bootstrap.backend.controller.BackendController

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class FinalValidationController @Inject() (
  candeService: EuVatCandeService,
  cacheService: EuVatCacheService,
  finalValidationService: FinalValidationService,
  val cc: ControllerComponents
)(implicit ec: ExecutionContext)
    extends BackendController(cc)
    with Logging {

  def finalValidation(applicationId: Long): Action[AnyContent] =
    Action.async { implicit request =>
      val messages = messagesApi.preferred(request)

      (for {
        submission    <- candeService.getApplicationForSubmission(applicationId)
        application   <- required(submission.applicationDetails.find(_.applicationId == applicationId), s"application $applicationId")
        vrn           <- required(application.applicantVatRegNumber.filter(_.trim.nonEmpty), "applicant VAT registration number")
        knownFactsOpt <- cacheService.retrieveTraderKnownFacts(vrn)
        knownFacts    <- required(knownFactsOpt, "applicant known facts")
      } yield finalValidationService.validate(application, submission.purchaseDetails, submission.importationDetails, knownFacts))
        .map {
          case Right(_) =>
            Ok(Json.obj("valid" -> true))
          case Left(error) =>
            UnprocessableEntity(Json.toJson(ErrorResponse(UNPROCESSABLE_ENTITY, error.code, messages(error.messageKey))))
        }
        .recover { case ex: Exception =>
          logger.error(s"TEST ONLY final validation failed for application $applicationId", ex)
          InternalServerError(Json.toJson(ErrorResponse(INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", messages("submission.error.system"))))
        }
    }

  private def required[A](value: Option[A], description: String): Future[A] =
    value match {
      case Some(found) => Future.successful(found)
      case None        => Future.failed(new IllegalStateException(s"Missing required $description"))
    }
}
