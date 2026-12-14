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

package uk.gov.hmrc.euvatrefunds.actions

import play.api.Logging
import play.api.mvc.*
import uk.gov.hmrc.euvatrefunds.models.requests.{AuthenticatedAgentRequest, AuthenticatedRequest}
import uk.gov.hmrc.http.UnauthorizedException

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class DefaultAgentAction @Inject() ()(implicit val executionContext: ExecutionContext) extends AgentAction with Logging:

  override protected def transform[A](request: AuthenticatedRequest[A]): Future[AuthenticatedAgentRequest[A]] =
    request.identifierName match {
      case "AgentRefNo" | "VATAgentRefNo" if request.identifierValue.trim.nonEmpty =>
        Future.successful(request.asAgent)

      case _ =>
        logger.warn("Agent authorisation failed: missing or invalid agent identifier")
        Future.failed(new UnauthorizedException("Agent enrolment required"))
    }

trait AgentAction extends ActionTransformer[AuthenticatedRequest, AuthenticatedAgentRequest]
