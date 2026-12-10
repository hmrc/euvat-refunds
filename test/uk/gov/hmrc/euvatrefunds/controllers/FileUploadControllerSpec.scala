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
import org.mockito.Mockito.{reset, verify, when}
import org.scalatest.BeforeAndAfterEach
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.libs.json.Json
import play.api.mvc.{AnyContent, BodyParser, Request, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.euvatrefunds.actions.AuthAction
import uk.gov.hmrc.euvatrefunds.models.UploadSummary
import uk.gov.hmrc.euvatrefunds.models.requests.AuthenticatedRequest
import uk.gov.hmrc.euvatrefunds.models.responses.{CreateUploadTrackingResponse, UploadStatusResponse, UploadSummaryResponse}
import uk.gov.hmrc.euvatrefunds.models.upload.{FailureDetails, FailureReason, FileStatus}
import uk.gov.hmrc.euvatrefunds.services.{CreateUploadTrackingError, CreateUploadTrackingService, EuVatFileUploadService}
import uk.gov.hmrc.http.SessionId

import scala.concurrent.{ExecutionContext, Future}

class FileUploadControllerSpec extends AnyWordSpec with Matchers with ScalaFutures with MockitoSugar with BeforeAndAfterEach {

  implicit private val ec: ExecutionContext =
    ExecutionContext.global

  private val createUploadTrackingService =
    mock[CreateUploadTrackingService]

  private val fileUploadService =
    mock[EuVatFileUploadService]

  private val authAction: AuthAction =
    new AuthAction {

      override def parser: BodyParser[AnyContent] =
        stubControllerComponents().parsers.defaultBodyParser

      override protected def executionContext: ExecutionContext =
        ec

      override def invokeBlock[A](
        request: Request[A],
        block: AuthenticatedRequest[A] => Future[Result]
      ): Future[Result] = {

        val authenticatedRequest =
          AuthenticatedRequest(
            request,
            credId          = "cred-123",
            sessionId       = SessionId("session-123"),
            identifierName  = "VatRegNo",
            identifierValue = "999108"
          )

        block(authenticatedRequest)
      }
    }

  private val controller =
    new FileUploadController(
      authAction,
      createUploadTrackingService,
      fileUploadService,
      stubControllerComponents()
    )

  override protected def beforeEach(): Unit = {
    super.beforeEach()

    reset(
      createUploadTrackingService,
      fileUploadService
    )
  }

  "FileUploadController.createUploadTracking" should {

    val applicationId =
      133L

    val request =
      FakeRequest(
        POST,
        s"/$applicationId/create-upload-tracking"
      )

    val response =
      CreateUploadTrackingResponse(
        uploadId  = "upload-123",
        reference = "ref-123",
        uploadUrl = "https://upscan.example/upload",
        fields = Map(
          "key" -> "ref-123"
        )
      )

    "return 201 with the upload details when tracking is created" in {

      when(
        createUploadTrackingService
          .createUploadTracking(
            any[Long](),
            any(),
            any(),
            any()
          )(any())
      ).thenReturn(
        Future.successful(
          Right(response)
        )
      )

      val result =
        controller
          .createUploadTracking(
            applicationId,
            None,
            None,
            None
          )(request)

      status(result) shouldBe CREATED

      contentAsJson(result) shouldBe
        Json.toJson(response)
    }

    "return 404 when the application does not exist" in {

      when(
        createUploadTrackingService
          .createUploadTracking(
            any[Long](),
            any(),
            any(),
            any()
          )(any())
      ).thenReturn(
        Future.successful(
          Left(
            CreateUploadTrackingError.ApplicationNotFound
          )
        )
      )

      val result =
        controller
          .createUploadTracking(
            applicationId,
            None,
            None,
            None
          )(request)

      status(result) shouldBe NOT_FOUND

      contentAsString(result) shouldBe
        s"No application found with id $applicationId"
    }

    "return 500 when the service fails" in {

      when(
        createUploadTrackingService
          .createUploadTracking(
            any[Long](),
            any(),
            any(),
            any()
          )(any())
      ).thenReturn(
        Future.failed(
          new RuntimeException(
            "Upscan unavailable"
          )
        )
      )

      val result =
        controller
          .createUploadTracking(
            applicationId,
            None,
            None,
            None
          )(request)

      status(result) shouldBe
        INTERNAL_SERVER_ERROR

      contentAsString(result) shouldBe
        "Failed to create upload tracking"
    }

    "pass redirect URLs to the service" in {

      val successRedirect =
        "http://success"

      val errorRedirect =
        "http://error"

      when(
        createUploadTrackingService
          .createUploadTracking(
            any[Long](),
            any(),
            any(),
            any()
          )(any())
      ).thenReturn(
        Future.successful(
          Right(response)
        )
      )

      val result =
        controller
          .createUploadTracking(
            applicationId,
            Some(successRedirect),
            Some(errorRedirect),
            None
          )(request)

      status(result) shouldBe CREATED

      verify(createUploadTrackingService)
        .createUploadTracking(
          mockitoEq(applicationId),
          mockitoEq(Some(successRedirect)),
          mockitoEq(Some(errorRedirect)),
          mockitoEq(None)
        )(any())
    }

    "pass the maximum file size to the service" in {
      when(
        createUploadTrackingService
          .createUploadTracking(any[Long](), any(), any(), any())(any())
      ).thenReturn(Future.successful(Right(response)))

      val result =
        controller.createUploadTracking(applicationId, None, None, Some(1000L))(request)

      status(result) shouldBe CREATED

      verify(createUploadTrackingService)
        .createUploadTracking(mockitoEq(applicationId), mockitoEq(None), mockitoEq(None), mockitoEq(Some(1000L)))(any())
    }
  }

  "FileUploadController.getUploadSummary" should {

    val applicationId =
      1234L

    val request =
      FakeRequest(
        GET,
        s"/$applicationId/get-upload-results"
      )

    val uploadsResponse =
      UploadSummaryResponse(
        applicationId = applicationId,
        uploads = Seq(
          UploadSummary(
            uploadId   = "upload-1",
            reference  = "ref-1",
            fileStatus = FileStatus.AwaitingUpload,
            uploadUrl  = "https://xxxx/upscan-upload-proxy/bucketName",
            fields = Some(
              Map(
                "acl"             -> "private",
                "x-amz-signature" -> "xxxx"
              )
            ),
            fileName = None
          )
        )
      )

    "return 200 with the upload summary" in {

      when(
        fileUploadService
          .getUploadSummary(
            mockitoEq(applicationId)
          )
      ).thenReturn(
        Future.successful(
          Some(uploadsResponse)
        )
      )

      val result =
        controller
          .getUploadSummary(applicationId)(request)

      status(result) shouldBe OK

      contentAsJson(result) shouldBe
        Json.toJson(uploadsResponse)
    }

    "return a ready upload including its filename" in {

      val readyResponse =
        UploadSummaryResponse(
          applicationId = applicationId,
          uploads = Seq(
            UploadSummary(
              uploadId   = "upload-1",
              reference  = "ref-1",
              fileStatus = FileStatus.Ready,
              uploadUrl  = "https://xxxx/upscan-upload-proxy/bucketName",
              fields     = Some(Map("key" -> "ref-1")),
              fileName   = Some("invoice.pdf")
            )
          )
        )

      when(
        fileUploadService
          .getUploadSummary(applicationId)
      ).thenReturn(
        Future.successful(
          Some(readyResponse)
        )
      )

      val result =
        controller
          .getUploadSummary(applicationId)(request)

      status(result) shouldBe OK

      contentAsJson(result) shouldBe
        Json.toJson(readyResponse)
    }

    "return 404 when the application has no uploads" in {

      when(
        fileUploadService
          .getUploadSummary(applicationId)
      ).thenReturn(
        Future.successful(None)
      )

      val result =
        controller
          .getUploadSummary(applicationId)(request)

      status(result) shouldBe NOT_FOUND

      contentAsString(result) should include(
        s"No upload records found for applicationId: $applicationId"
      )
    }

    "return 500 when the service fails" in {

      when(
        fileUploadService
          .getUploadSummary(applicationId)
      ).thenReturn(
        Future.failed(
          new RuntimeException("Service error")
        )
      )

      val result =
        controller
          .getUploadSummary(applicationId)(request)

      status(result) shouldBe
        INTERNAL_SERVER_ERROR

      contentAsString(result) should include(
        "Currently experiencing issues with our service"
      )
    }
  }

  "FileUploadController.getUploadStatus" should {

    val uploadId =
      "upload-123"

    val request =
      FakeRequest(
        GET,
        s"/$uploadId/upload-status"
      )

    "return 200 with AwaitingUpload status" in {

      val response =
        UploadStatusResponse(
          fileStatus = FileStatus.AwaitingUpload
        )

      when(
        fileUploadService
          .getUploadStatus(uploadId)
      ).thenReturn(
        Future.successful(
          Some(response)
        )
      )

      val result =
        controller
          .getUploadStatus(uploadId)(request)

      status(result) shouldBe OK

      contentAsJson(result) shouldBe
        Json.toJson(response)
    }

    "return 200 with file details when the upload is Ready" in {

      val response =
        UploadStatusResponse(
          fileStatus   = FileStatus.Ready,
          fileName     = Some("invoice.pdf"),
          fileMimeType = Some("application/pdf"),
          fileSize     = Some(139886L)
        )

      when(
        fileUploadService
          .getUploadStatus(uploadId)
      ).thenReturn(
        Future.successful(
          Some(response)
        )
      )

      val result =
        controller
          .getUploadStatus(uploadId)(request)

      status(result) shouldBe OK

      contentAsJson(result) shouldBe
        Json.toJson(response)
    }

    "return 200 with failure details when the upload has Failed" in {

      val failureDetails =
        FailureDetails(
          failureReason = FailureReason.Rejected,
          message       = "MIME type is not allowed"
        )

      val response =
        UploadStatusResponse(
          fileStatus     = FileStatus.Failed,
          failureDetails = Some(failureDetails)
        )

      when(
        fileUploadService
          .getUploadStatus(uploadId)
      ).thenReturn(
        Future.successful(
          Some(response)
        )
      )

      val result =
        controller
          .getUploadStatus(uploadId)(request)

      status(result) shouldBe OK

      contentAsJson(result) shouldBe
        Json.toJson(response)
    }

    "return 404 when the upload does not exist" in {

      when(
        fileUploadService
          .getUploadStatus(uploadId)
      ).thenReturn(
        Future.successful(None)
      )

      val result =
        controller
          .getUploadStatus(uploadId)(request)

      status(result) shouldBe NOT_FOUND
    }

    "return 500 when the service fails" in {
      when(
        fileUploadService.getUploadStatus(uploadId)
      ).thenReturn(
        Future.failed(
          new RuntimeException("Mongo failure")
        )
      )

      val result =
        controller
          .getUploadStatus(uploadId)(request)

      status(result) shouldBe INTERNAL_SERVER_ERROR
    }
  }

  "FileUploadController.deleteUpload" should {

    val applicationId =
      1234L

    val reference =
      "ref-1"

    val request =
      FakeRequest(
        DELETE,
        s"/$applicationId/delete-upload/$reference"
      )

    "return 204 when the upload is deleted" in {
      when(
        fileUploadService
          .deleteUpload(
            mockitoEq(applicationId),
            mockitoEq(reference)
          )
      ).thenReturn(
        Future.successful(true)
      )

      val result =
        controller
          .deleteUpload(applicationId, reference)(request)

      status(result) shouldBe NO_CONTENT
    }

    "return 404 when there is no upload with that reference" in {
      when(
        fileUploadService
          .deleteUpload(applicationId, reference)
      ).thenReturn(
        Future.successful(false)
      )

      val result =
        controller
          .deleteUpload(applicationId, reference)(request)

      status(result) shouldBe NOT_FOUND

      contentAsString(result) should include(
        s"No upload found with reference $reference"
      )
    }

    "return 500 when the service fails" in {
      when(
        fileUploadService
          .deleteUpload(applicationId, reference)
      ).thenReturn(
        Future.failed(
          new RuntimeException("Service error")
        )
      )

      val result =
        controller
          .deleteUpload(applicationId, reference)(request)

      status(result) shouldBe
        INTERNAL_SERVER_ERROR

      contentAsString(result) should include(
        "Currently experiencing issues with our service"
      )
    }
  }
}
