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
import uk.gov.hmrc.euvatrefunds.models.requests.ClientSearch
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

  def searchClients(name: Option[String], vrn: Option[String], agentRef: Option[String], start: Int, count: Int, order: String): Action[AnyContent] =
    authorise.async { implicit request =>
      if !request.isAgent then Future.successful(Forbidden("Agent access required"))
      else if start < 0 || count <= 0 || !Set("ASC", "DESC").contains(order) then
        Future.successful(BadRequest(Json.obj("error" -> "start must be non-negative, count must be positive, and order must be ASC or DESC")))
      else
        val criteria = List(
          name.map(value => ClientSearch.Name(value, start, count, order)),
          vrn.map(ClientSearch.Vrn.apply),
          agentRef.map(value => ClientSearch.AgentReference(value, start, count, order))
        ).flatten
        criteria match
          case List(search @ ClientSearch.Name(value, _, _, _)) if value.trim.nonEmpty =>
            service.searchClients(search).map(response => Ok(Json.toJson(response)))
          case List(search @ ClientSearch.Vrn(value)) if value.trim.nonEmpty =>
            service.searchClients(search).map(response => Ok(Json.toJson(response)))
          case List(search @ ClientSearch.AgentReference(value, _, _, _)) if value.trim.nonEmpty =>
            service.searchClients(search).map(response => Ok(Json.toJson(response)))
          case _ => Future.successful(BadRequest(Json.obj("error" -> "Provide exactly one non-empty search criterion")))
    }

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
