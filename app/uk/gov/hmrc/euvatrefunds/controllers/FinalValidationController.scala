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
import uk.gov.hmrc.euvatrefunds.actions.AuthAction
import uk.gov.hmrc.euvatrefunds.models.FinalValidationResult
import uk.gov.hmrc.euvatrefunds.services.FinalValidationService
import uk.gov.hmrc.play.bootstrap.backend.controller.BackendController

import javax.inject.Inject
import scala.concurrent.ExecutionContext

class FinalValidationController @Inject() (
  authorise: AuthAction,
  service: FinalValidationService,
  val cc: ControllerComponents
)(implicit ec: ExecutionContext)
    extends BackendController(cc)
    with Logging:

  def finalValidation(applicationId: Long): Action[AnyContent] =
    authorise.async { implicit request =>
      service
        .validate(applicationId)
        .map { result =>
          if (result == FinalValidationResult.Passed) Ok(Json.toJson(result))
          else UnprocessableEntity(Json.toJson(result))
        }
        .recover { case ex: Exception =>
          logger.error(s"Error while running final validation for applicationId: $applicationId", ex)
          InternalServerError("Failed to complete final validation")
        }
    }
