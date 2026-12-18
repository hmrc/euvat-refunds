/*
 * Copyright 2025 HM Revenue & Customs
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
import play.api.mvc.Results.Unauthorized
import uk.gov.hmrc.auth.core.retrieve.v2.Retrievals
import uk.gov.hmrc.auth.core.retrieve.~
import uk.gov.hmrc.auth.core.*
import uk.gov.hmrc.euvatrefunds.models.SubmissionSubmitter
import uk.gov.hmrc.euvatrefunds.models.requests.AuthenticatedRequest
import uk.gov.hmrc.http.{HeaderCarrier, SessionId, UnauthorizedException}
import uk.gov.hmrc.play.http.HeaderCarrierConverter

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class DefaultAuthAction @Inject() (
  override val authConnector: AuthConnector,
  val parser: BodyParsers.Default
)(implicit val executionContext: ExecutionContext)
    extends AuthAction
    with AuthorisedFunctions
    with Logging:

  private def checkForSupportedEnrolment(
    affinityGroup: AffinityGroup,
    enrolments: Enrolments
  ): Option[EnrolmentIdentifier] =
    enrolments.enrolments
      .collectFirst:
        case e @ Enrolment("HMRC-EU-REF-ORG", _, _, _) if e.isActivated && affinityGroup != AffinityGroup.Agent =>
          e.identifiers.find(id => id.key == "VATRegNo" && id.value.trim.nonEmpty)
        case e @ Enrolment("HMCE-VAT-AGNT", _, _, _) if e.isActivated && affinityGroup == AffinityGroup.Agent =>
          e.identifiers.find(id => id.key == "AgentRefNo" && id.value.trim.nonEmpty)
        case e @ Enrolment("HMRC-NOVRN-AGNT", _, _, _) if e.isActivated && affinityGroup == AffinityGroup.Agent =>
          e.identifiers.find(id => id.key == "VATAgentRefNo" && id.value.trim.nonEmpty)
      .flatten

  override def invokeBlock[A](
    request: Request[A],
    block: AuthenticatedRequest[A] => Future[Result]
  ): Future[Result] =
    given hc: HeaderCarrier = HeaderCarrierConverter.fromRequest(request)

    val sessionId: SessionId = hc.sessionId
      .getOrElse(throw new UnauthorizedException("Unable to retrieve session ID from headers"))

    authorised()
      .retrieve(Retrievals.affinityGroup and Retrievals.credentials and Retrievals.allEnrolments) {
        case Some(affinityGroup) ~ Some(credentials) ~ enrolments =>
          checkForSupportedEnrolment(affinityGroup, enrolments) match
            case None => throw new UnauthorizedException("Unable to retrieve required auth values")
            case Some(supportedIdentifier) =>
              block(
                AuthenticatedRequest(
                  request         = request,
                  credId          = credentials.providerId,
                  sessionId       = sessionId,
                  identifierName  = supportedIdentifier.key,
                  identifierValue = supportedIdentifier.value,
                  submitter       = SubmissionSubmitter.fromAffinityGroup(affinityGroup)
                )
              )
        case _ =>
          throw new UnauthorizedException("Unable to retrieve required auth values")
      }
      .recover { case _: AuthorisationException =>
        val error = "Failed to authorise request"
        logger.warn(error)
        Unauthorized(error)
      }

trait AuthAction extends ActionBuilder[AuthenticatedRequest, AnyContent] with ActionFunction[Request, AuthenticatedRequest]
