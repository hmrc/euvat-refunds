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
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.services.EuVatCacheService
import uk.gov.hmrc.http.UnauthorizedException
import uk.gov.hmrc.play.bootstrap.backend.controller.BackendController

import scala.concurrent.{ExecutionContext, Future}

class EuVatCacheController @Inject() (
  authorise: AuthAction,
  service: EuVatCacheService,
  appConfig: AppConfig,
  val cc: ControllerComponents
)(implicit ec: ExecutionContext)
    extends BackendController(cc)
    with Logging:

  def getTraderKnownFacts: Action[AnyContent] =
    authorise.async { implicit request =>
      service.retrieveTraderKnownFacts(request.identifierValue).map { response =>
        Ok(Json.toJson(response))
      }
    }

  def getClientListDownloadStatus: Action[AnyContent] =
    authorise.async { implicit request =>
      if !request.isAgent then Future.failed(UnauthorizedException("User is not an agent"))
      else
        service
          .getClientListDownloadStatus(
            request.credId,
            appConfig.serviceName,
            appConfig.gracePeriodSeconds
          )
          .map(response => Ok(Json.toJson(response)))
          .recover { case ex: Exception =>
            logger.error("Error while retrieving client list download status", ex)
            InternalServerError("Failed to retrieve client list download status")
          }
    }

  def hasClient(vrn: String): Action[AnyContent] =
    authorise.async { implicit request =>
      if !request.isAgent then
        logger.warn(s"[hasClient] non-agent user attempted client authorisation check, credId: ${request.credId}")
        Future.successful(Forbidden("Agent enrolment required"))
      else if !vrnPattern.matches(vrn) then Future.successful(BadRequest("Invalid VRN"))
      else
        service
          .hasClient(request.credId, vrn)
          .map(response => Ok(Json.toJson(response)))
          .recover { case ex: Exception =>
            logger.error(s"Error while checking client authorisation for VRN: $vrn", ex)
            InternalServerError("Failed to check client authorisation")
          }
    }

  private val vrnPattern = "^[0-9]{9}$".r
