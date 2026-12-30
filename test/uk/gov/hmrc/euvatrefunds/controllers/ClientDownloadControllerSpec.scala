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

import org.mockito.ArgumentMatchers.{any, eq as eqTo}
import org.mockito.Mockito.{never, verify, when}
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.libs.json.Json
import play.api.mvc.{AnyContent, BodyParser, Request, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.euvatrefunds.actions.AuthAction
import uk.gov.hmrc.euvatrefunds.models.SubmissionSubmitter
import uk.gov.hmrc.euvatrefunds.models.requests.AuthenticatedRequest
import uk.gov.hmrc.euvatrefunds.models.responses.ProcessWaitTimes
import uk.gov.hmrc.euvatrefunds.services.ClientDownloadService
import uk.gov.hmrc.http.{HeaderCarrier, SessionId, UnauthorizedException}

import scala.concurrent.{ExecutionContext, Future}

class ClientDownloadControllerSpec extends AnyWordSpec with Matchers with MockitoSugar with ScalaFutures {
  implicit private val ec: ExecutionContext = ExecutionContext.global

  private def controller(identifierName: String, service: ClientDownloadService, isAgent: Boolean = true): ClientDownloadController = {
    val auth = new AuthAction {
      override def parser: BodyParser[AnyContent] = stubControllerComponents().parsers.defaultBodyParser
      override protected def executionContext: ExecutionContext = ec
      override def invokeBlock[A](request: Request[A], block: AuthenticatedRequest[A] => Future[Result]): Future[Result] =
        block(
          AuthenticatedRequest(
            request         = request,
            credId          = "credential-123",
            sessionId       = SessionId("session-123"),
            identifierName  = identifierName,
            identifierValue = "agent-456",
            submitter       = if isAgent then SubmissionSubmitter.Agent else SubmissionSubmitter.Company
          )
        )
    }
    new ClientDownloadController(auth, service, stubControllerComponents())
  }

  "ClientDownloadController.initiate" should {
    "use the authenticated credentials and agent enrolment and return the wait times" in {
      Seq("AgentRefNo", "VATAgentRefNo").foreach { identifier =>
        val service = mock[ClientDownloadService]
        val times = ProcessWaitTimes(8000, List(1000, 2000))
        when(service.initiate(eqTo("credential-123"), eqTo("agent-456"))(any[HeaderCarrier]))
          .thenReturn(Future.successful(times))

        val result = controller(identifier, service).initiate()(FakeRequest(GET, "/agents/client-download"))
        status(result)        shouldBe OK
        contentAsJson(result) shouldBe Json.toJson(times)
        verify(service).initiate(eqTo("credential-123"), eqTo("agent-456"))(any[HeaderCarrier])
      }
    }

    "reject non-agent enrolments without initiating a download" in {
      val service = mock[ClientDownloadService]
      val result = controller("VATRegNo", service).initiate()(FakeRequest(GET, "/agents/client-download"))
      status(result) shouldBe FORBIDDEN
      verify(service, never()).initiate(any[String], any[String])(any[HeaderCarrier])
    }

    "reject non-agents before checking enrolment without initiating a download" in {
      Seq("AgentRefNo", "VATRegNo").foreach { identifier =>
        val service = mock[ClientDownloadService]
        val result = controller(identifier, service, isAgent = false).initiate()(FakeRequest(GET, "/agents/client-download"))
        val error = result.failed.futureValue
        error            shouldBe a[UnauthorizedException]
        error.getMessage shouldBe "User is not an agent"
        verify(service, never()).initiate(any[String], any[String])(any[HeaderCarrier])
      }
    }
  }
}
