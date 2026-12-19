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

import org.mockito.ArgumentMatchers.{any, anyInt, eq as eqTo}
import org.mockito.Mockito.{never, verify, when}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.libs.json.Json
import play.api.mvc.{AnyContent, BodyParser, Request, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.euvatrefunds.actions.AuthAction
import uk.gov.hmrc.euvatrefunds.models.requests.AuthenticatedRequest
import uk.gov.hmrc.euvatrefunds.models.responses.{AgentClient, AgentClientList}
import uk.gov.hmrc.euvatrefunds.services.AgentClientListService
import uk.gov.hmrc.http.{HeaderCarrier, SessionId}

import scala.concurrent.{ExecutionContext, Future}

class AgentClientListControllerSpec extends AnyWordSpec with Matchers with MockitoSugar {
  implicit private val ec: ExecutionContext = ExecutionContext.global

  private def controller(identifierName: String, service: AgentClientListService): AgentClientListController = {
    val auth = new AuthAction {
      override def parser: BodyParser[AnyContent] = stubControllerComponents().parsers.defaultBodyParser
      override protected def executionContext: ExecutionContext = ec
      override def invokeBlock[A](request: Request[A], block: AuthenticatedRequest[A] => Future[Result]): Future[Result] =
        block(AuthenticatedRequest(request, "credential", SessionId("session"), identifierName, "identifier", isAgent = true))
    }
    new AgentClientListController(auth, service, stubControllerComponents())
  }

  "AgentClientListController" should {
    "return the requested page for both agent enrolments" in {
      Seq("AgentRefNo", "VATAgentRefNo").foreach { identifier =>
        val service = mock[AgentClientListService]
        val response = AgentClientList(List(AgentClient(Some("Client"), "001234567", None)), 25)
        when(service.getAllClients(eqTo(10), eqTo(5))(any[HeaderCarrier])).thenReturn(Future.successful(response))

        val result = controller(identifier, service).getAllClients(10, 5)(FakeRequest(GET, "/agents/client-list"))
        status(result)        shouldBe OK
        contentAsJson(result) shouldBe Json.toJson(response)
        verify(service).getAllClients(eqTo(10), eqTo(5))(any[HeaderCarrier])
      }
    }

    "reject traders without calling the service" in {
      val service = mock[AgentClientListService]
      val result = controller("VATRegNo", service).getAllClients(0, 10)(FakeRequest(GET, "/agents/client-list"))
      status(result) shouldBe FORBIDDEN
      verify(service, never()).getAllClients(anyInt(), anyInt())(any[HeaderCarrier])
    }

    "reject invalid pagination without calling the service" in {
      Seq((-1, 10), (0, 0), (0, -1)).foreach { (start, count) =>
        val service = mock[AgentClientListService]
        val result = controller("AgentRefNo", service).getAllClients(start, count)(FakeRequest(GET, "/agents/client-list"))
        status(result)        shouldBe BAD_REQUEST
        contentAsJson(result) shouldBe Json.obj("error" -> "start must be non-negative and count must be positive")
        verify(service, never()).getAllClients(anyInt(), anyInt())(any[HeaderCarrier])
      }
    }
  }
}
