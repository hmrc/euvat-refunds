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

package uk.gov.hmrc.euvatrefunds.services

import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.{any, eq as mockitoEq}
import org.mockito.Mockito.*
import org.scalatest.BeforeAndAfterEach
import org.scalatest.OptionValues.convertOptionToValuable
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import uk.gov.hmrc.euvatrefunds.models.UploadSummary
import uk.gov.hmrc.euvatrefunds.models.requests.{AddAttachmentRequest, CompleteUploadRequest, DeleteAttachmentRequest, GetAttachmentDetailsRequest}
import uk.gov.hmrc.euvatrefunds.models.responses.{AddAttachmentResponse, DeleteAttachmentResponse, GetAttachmentDetailsResponse, UploadSummaryResponse}
import uk.gov.hmrc.euvatrefunds.models.upload.*
import uk.gov.hmrc.euvatrefunds.models.upload.FailureReason.Rejected
import uk.gov.hmrc.euvatrefunds.repositories.UploadRepository
import uk.gov.hmrc.http.HeaderCarrier

import java.time.Instant
import scala.concurrent.{ExecutionContext, Future}
import scala.concurrent.duration.*

class EuVatFileUploadServiceSpec extends AnyWordSpec with Matchers with MockitoSugar with ScalaFutures with BeforeAndAfterEach:

  implicit private val ec: ExecutionContext =
    ExecutionContext.global

  implicit private val hc: HeaderCarrier =
    HeaderCarrier()

  override implicit val patienceConfig: PatienceConfig =
    PatienceConfig(
      timeout  = 5.seconds,
      interval = 50.millis
    )

  private val repository =
    mock[UploadRepository]

  private val euVatCandeService =
    mock[EuVatCandeService]

  private val service =
    new EuVatFileUploadService(
      repository        = repository,
      euVatCandeService = euVatCandeService
    )

  private val applicationId =
    1234L

  private val timestamp =
    Instant.parse("2026-11-24T10:00:00Z")

  private val uploadTimestamp =
    Instant.parse("2026-11-24T10:05:00Z")

  private val reference =
    "f5da5578-8393-4cd1-be0e-d8ef1b78d8e7"

  private val uploadUrl =
    "https://xxxx/upscan-upload-proxy/bucketName"

  private val downloadUrl =
    "https://example.com/download"

  private val fields =
    Map(
      "acl"             -> "private",
      "x-amz-signature" -> "xxxx"
    )

  private val fileContent =
    Array[Byte](1, 2, 3, 4, 5)

  private val uploadDetails =
    UploadDetails(
      fileName        = "invoice.pdf",
      fileMimeType    = "application/pdf",
      uploadTimestamp = uploadTimestamp,
      checksum        = "396f101dd52e8b2ace0dcf5ed09b1d1f030e608938510ce46e7a5c7a4e775100",
      size            = 139886L
    )

  private val failureDetails =
    FailureDetails(
      failureReason = FailureReason.Rejected,
      message       = "MIME type is not allowed"
    )

  private val awaitingUpload =
    UploadRecord(
      uploadId          = "upload-1",
      applicationId     = applicationId,
      reference         = reference,
      fileStatus        = FileStatus.AwaitingUpload,
      uploadUrl         = uploadUrl,
      initiateTimestamp = timestamp,
      fields            = fields,
      downloadUrl       = None,
      uploadDetails     = None,
      failureDetails    = None,
      fileContent       = None,
      createdAt         = timestamp,
      updatedAt         = timestamp
    )

  private val readyUpload =
    awaitingUpload.copy(
      fileStatus     = FileStatus.Ready,
      downloadUrl    = Some(downloadUrl),
      uploadDetails  = Some(uploadDetails),
      failureDetails = None,
      fileContent    = Some(fileContent)
    )

  private val failedUpload =
    awaitingUpload.copy(
      fileStatus     = FileStatus.Failed,
      downloadUrl    = None,
      uploadDetails  = None,
      failureDetails = Some(failureDetails),
      fileContent    = None
    )

  private val expectedAwaitingSummary =
    UploadSummary(
      uploadId       = awaitingUpload.uploadId,
      reference      = awaitingUpload.reference,
      fileStatus     = FileStatus.AwaitingUpload,
      uploadUrl      = uploadUrl,
      fields         = Some(fields),
      fileName       = None,
      failureDetails = None
    )

  private val completeUploadRequest =
    CompleteUploadRequest(
      fileDescription      = Some("Supporting invoice"),
      updateSequenceNumber = 1
    )

  private val addAttachmentResponse =
    AddAttachmentResponse(
      attachmentNumber     = 4,
      updateSequenceNumber = 2
    )

  private val deleteAttachmentRequest =
    DeleteAttachmentRequest(
      applicationId        = applicationId,
      attachmentNumber     = 4,
      updateSequenceNumber = 2
    )

  private val deleteAttachmentResponse =
    DeleteAttachmentResponse(
      updateSequenceNumber = 3
    )

  private val attachmentDetailsResponse =
    GetAttachmentDetailsResponse(
      attachmentNumber     = 4,
      fileName             = Some("invoice.pdf"),
      fileType             = Some("pdf"),
      fileDescription      = Some("Supporting invoice"),
      fileSize             = Some(137),
      updateSequenceNumber = 2
    )

  override protected def beforeEach(): Unit =
    super.beforeEach()

    reset(
      repository,
      euVatCandeService
    )

  private def stubReadyUpload(
    upload: UploadRecord = readyUpload
  ): Unit =
    when(
      repository.find(upload.uploadId)
    ).thenReturn(
      Future.successful(Some(upload))
    )

  private def stubSuccessfulAddAttachment(): Unit =
    when(
      euVatCandeService.addAttachment(
        any[AddAttachmentRequest]
      )(
        any[HeaderCarrier]
      )
    ).thenReturn(
      Future.successful(addAttachmentResponse)
    )

  private def stubSuccessfulDeleteAttachment(): Unit =
    when(
      euVatCandeService.deleteAttachment(
        any[DeleteAttachmentRequest]
      )(
        any[HeaderCarrier]
      )
    ).thenReturn(
      Future.successful(deleteAttachmentResponse)
    )

  private def stubSuccessfulCleanup(
    uploadId: String = readyUpload.uploadId
  ): Unit =
    when(
      repository.markAddedToCande(uploadId, addAttachmentResponse.attachmentNumber)
    ).thenReturn(
      Future.successful(true)
    )

  private def captureAddAttachmentRequest(): AddAttachmentRequest =
    val captor =
      ArgumentCaptor.forClass(
        classOf[AddAttachmentRequest]
      )

    verify(euVatCandeService)
      .addAttachment(
        captor.capture()
      )(
        any[HeaderCarrier]
      )

    captor.getValue

  private def stubAttachmentDetails(): Unit =
    when(
      euVatCandeService.getAttachmentDetails(
        any[GetAttachmentDetailsRequest]
      )(
        any[HeaderCarrier]
      )
    ).thenReturn(
      Future.successful(attachmentDetailsResponse)
    )

  private def stubSuccessfulUploadRemoval(): Unit =
    when(
      repository.deleteByAttachmentNumber(
        applicationId,
        deleteAttachmentRequest.attachmentNumber,
        "invoice.pdf"
      )
    ).thenReturn(
      Future.successful(true)
    )

  "EuVatFileUploadService.getUploadSummary" should {

    "return every upload for the application as a summary" in {
      val secondUpload =
        awaitingUpload.copy(
          uploadId  = "upload-2",
          reference = "ref-2"
        )

      val secondSummary =
        expectedAwaitingSummary.copy(
          uploadId  = "upload-2",
          reference = "ref-2"
        )

      when(
        repository.findAll(
          mockitoEq(applicationId)
        )
      ).thenReturn(
        Future.successful(
          Seq(
            awaitingUpload,
            secondUpload
          )
        )
      )

      val result =
        service
          .getUploadSummary(applicationId)
          .futureValue

      result shouldBe Some(
        UploadSummaryResponse(
          applicationId = applicationId,
          uploads = Seq(
            expectedAwaitingSummary,
            secondSummary
          )
        )
      )
    }

    "include uploads regardless of their file status" in {
      val ready =
        readyUpload.copy(
          uploadId  = "upload-ready",
          reference = "ref-ready"
        )

      val failed =
        failedUpload.copy(
          uploadId  = "upload-failed",
          reference = "ref-failed"
        )

      when(
        repository.findAll(
          mockitoEq(applicationId)
        )
      ).thenReturn(
        Future.successful(
          Seq(
            awaitingUpload,
            ready,
            failed
          )
        )
      )

      val result =
        service
          .getUploadSummary(applicationId)
          .futureValue

      result shouldBe Some(
        UploadSummaryResponse(
          applicationId = applicationId,
          uploads = Seq(
            expectedAwaitingSummary,
            expectedAwaitingSummary.copy(
              uploadId   = "upload-ready",
              reference  = "ref-ready",
              fileStatus = FileStatus.Ready,
              fileName   = Some("invoice.pdf")
            ),
            expectedAwaitingSummary.copy(
              uploadId       = "upload-failed",
              reference      = "ref-failed",
              fileStatus     = FileStatus.Failed,
              failureDetails = Some(FailureDetails(Rejected, "MIME type is not allowed"))
            )
          )
        )
      )
    }

    "include the filename for a Ready upload" in {
      when(
        repository.findAll(applicationId)
      ).thenReturn(
        Future.successful(
          Seq(readyUpload)
        )
      )

      val response =
        service
          .getUploadSummary(applicationId)
          .futureValue
          .value

      response.uploads should have size 1

      response.uploads.head.fileStatus shouldBe
        FileStatus.Ready

      response.uploads.head.fileName shouldBe
        Some("invoice.pdf")
    }

    "not include a filename when upload details are unavailable" in {
      when(
        repository.findAll(applicationId)
      ).thenReturn(
        Future.successful(
          Seq(awaitingUpload)
        )
      )

      val response =
        service
          .getUploadSummary(applicationId)
          .futureValue
          .value

      response.uploads.head.fileName shouldBe None
    }

    "return None when the application has no uploads" in {
      when(
        repository.findAll(
          mockitoEq(applicationId)
        )
      ).thenReturn(
        Future.successful(Seq.empty)
      )

      service
        .getUploadSummary(applicationId)
        .futureValue shouldBe None
    }

    "propagate an error from the repository" in {
      val exception =
        new RuntimeException(
          "Repository error"
        )

      when(
        repository.findAll(
          mockitoEq(applicationId)
        )
      ).thenReturn(
        Future.failed(exception)
      )

      val thrown =
        service
          .getUploadSummary(applicationId)
          .failed
          .futureValue

      thrown shouldBe exception
    }
  }

  "EuVatFileUploadService.deleteUpload" should {

    "return true when the upload was deleted" in {
      when(
        repository.deleteUpload(
          applicationId,
          reference
        )
      ).thenReturn(
        Future.successful(true)
      )

      service
        .deleteUpload(applicationId, reference)
        .futureValue shouldBe true
    }

    "return false when there was no upload to delete" in {
      when(
        repository.deleteUpload(
          applicationId,
          reference
        )
      ).thenReturn(
        Future.successful(false)
      )

      service
        .deleteUpload(applicationId, reference)
        .futureValue shouldBe false
    }

    "propagate a repository failure" in {
      val exception =
        new RuntimeException(
          "Mongo delete failed"
        )

      when(
        repository.deleteUpload(
          applicationId,
          reference
        )
      ).thenReturn(
        Future.failed(exception)
      )

      service
        .deleteUpload(applicationId, reference)
        .failed
        .futureValue shouldBe exception
    }
  }

  "EuVatFileUploadService.addUploadedAttachment" should {

    "build the Cande request from the Ready upload and additional details" in {
      stubReadyUpload()
      stubSuccessfulAddAttachment()
      stubSuccessfulCleanup()

      val result =
        service
          .addUploadedAttachment(
            applicationId = applicationId,
            uploadId      = readyUpload.uploadId,
            request       = completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.Added(
          addAttachmentResponse
        )

      val captured =
        captureAddAttachmentRequest()

      captured.applicationId shouldBe
        applicationId

      captured.fileName shouldBe
        "invoice.pdf"

      captured.fileType shouldBe
        "pdf"

      captured.fileDescription shouldBe
        Some("Supporting invoice")

      /*
       * 139886 bytes rounds up to 137 KB.
       */
      captured.fileSize shouldBe
        137

      captured.fileContent.toSeq shouldBe
        fileContent.toSeq

      captured.updateSequenceNumber shouldBe
        1
    }

    "pass an absent description to Cande" in {
      val requestWithoutDescription =
        completeUploadRequest.copy(
          fileDescription = None
        )

      stubReadyUpload()
      stubSuccessfulAddAttachment()
      stubSuccessfulCleanup()

      service
        .addUploadedAttachment(
          applicationId,
          readyUpload.uploadId,
          requestWithoutDescription
        )
        .futureValue

      val captured =
        captureAddAttachmentRequest()

      captured.fileDescription shouldBe None
    }

    "remove staged file content and store the attachment number after Cande succeeds" in {
      stubReadyUpload()
      stubSuccessfulAddAttachment()
      stubSuccessfulCleanup()

      service
        .addUploadedAttachment(
          applicationId,
          readyUpload.uploadId,
          completeUploadRequest
        )
        .futureValue

      verify(repository)
        .markAddedToCande(
          readyUpload.uploadId,
          addAttachmentResponse.attachmentNumber
        )
    }

    "return UploadNotFound when the upload does not exist" in {
      when(
        repository.find("missing-upload")
      ).thenReturn(
        Future.successful(None)
      )

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            "missing-upload",
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.UploadNotFound

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "return UploadDoesNotBelongToApplication when the upload belongs to another application" in {
      val uploadForAnotherApplication =
        readyUpload.copy(
          applicationId = 9999L
        )

      when(
        repository.find(
          uploadForAnotherApplication.uploadId
        )
      ).thenReturn(
        Future.successful(
          Some(uploadForAnotherApplication)
        )
      )

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            uploadForAnotherApplication.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.UploadDoesNotBelongToApplication

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "return UploadNotReady for an AwaitingUpload record" in {
      when(
        repository.find(awaitingUpload.uploadId)
      ).thenReturn(
        Future.successful(
          Some(awaitingUpload)
        )
      )

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            awaitingUpload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.UploadNotReady

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "return UploadNotReady for a Failed record" in {
      when(
        repository.find(failedUpload.uploadId)
      ).thenReturn(
        Future.successful(
          Some(failedUpload)
        )
      )

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            failedUpload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.UploadNotReady

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "return UploadDataMissing when a Ready upload has no upload details" in {
      val incompleteUpload =
        readyUpload.copy(
          uploadDetails = None
        )

      stubReadyUpload(incompleteUpload)

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            incompleteUpload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.UploadDataMissing

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "return UploadDataMissing when a Ready upload has no file content" in {
      val incompleteUpload =
        readyUpload.copy(
          fileContent = None
        )

      stubReadyUpload(incompleteUpload)

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            incompleteUpload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.UploadDataMissing

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "return InvalidFileType when the filename has an unsupported extension" in {
      val invalidUpload =
        readyUpload.copy(
          uploadDetails = Some(
            uploadDetails.copy(
              fileName = "invoice.exe"
            )
          )
        )

      stubReadyUpload(invalidUpload)

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            invalidUpload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.InvalidFileType

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "return InvalidFileType when the filename has no extension" in {
      val invalidUpload =
        readyUpload.copy(
          uploadDetails = Some(
            uploadDetails.copy(
              fileName = "invoice"
            )
          )
        )

      stubReadyUpload(invalidUpload)

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            invalidUpload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.InvalidFileType

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "return InvalidFileType when the filename ends with a dot" in {
      val invalidUpload =
        readyUpload.copy(
          uploadDetails = Some(
            uploadDetails.copy(
              fileName = "invoice."
            )
          )
        )

      stubReadyUpload(invalidUpload)

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            invalidUpload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.InvalidFileType

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "convert uppercase file extensions to lowercase" in {
      val uppercaseUpload =
        readyUpload.copy(
          uploadDetails = Some(
            uploadDetails.copy(
              fileName = "invoice.PDF"
            )
          )
        )

      stubReadyUpload(uppercaseUpload)
      stubSuccessfulAddAttachment()
      stubSuccessfulCleanup(uppercaseUpload.uploadId)

      service
        .addUploadedAttachment(
          applicationId,
          uppercaseUpload.uploadId,
          completeUploadRequest
        )
        .futureValue

      val captured =
        captureAddAttachmentRequest()

      captured.fileType shouldBe "pdf"
    }

    "support every configured file extension" in {
      val supportedExtensions =
        Seq(
          "pdf",
          "jpeg",
          "jpg",
          "tiff",
          "tif"
        )

      val capturedFileTypes =
        supportedExtensions.map { extension =>
          clearInvocations(
            repository,
            euVatCandeService
          )

          val upload =
            readyUpload.copy(
              uploadDetails = Some(
                uploadDetails.copy(
                  fileName = s"attachment.$extension"
                )
              )
            )

          stubReadyUpload(upload)
          stubSuccessfulAddAttachment()
          stubSuccessfulCleanup(upload.uploadId)

          service
            .addUploadedAttachment(
              applicationId,
              upload.uploadId,
              completeUploadRequest
            )
            .futureValue

          captureAddAttachmentRequest().fileType
        }

      capturedFileTypes shouldBe
        supportedExtensions
    }

    "convert one byte to one KB" in {
      val upload =
        readyUpload.copy(
          uploadDetails = Some(
            uploadDetails.copy(
              size = 1L
            )
          )
        )

      stubReadyUpload(upload)
      stubSuccessfulAddAttachment()
      stubSuccessfulCleanup(upload.uploadId)

      service
        .addUploadedAttachment(
          applicationId,
          upload.uploadId,
          completeUploadRequest
        )
        .futureValue

      captureAddAttachmentRequest().fileSize shouldBe 1
    }

    "convert exactly 1024 bytes to one KB" in {
      val upload =
        readyUpload.copy(
          uploadDetails = Some(
            uploadDetails.copy(
              size = 1024L
            )
          )
        )

      stubReadyUpload(upload)
      stubSuccessfulAddAttachment()
      stubSuccessfulCleanup(upload.uploadId)

      service
        .addUploadedAttachment(
          applicationId,
          upload.uploadId,
          completeUploadRequest
        )
        .futureValue

      captureAddAttachmentRequest().fileSize shouldBe 1
    }

    "round a partial KB up to the next KB" in {
      val upload =
        readyUpload.copy(
          uploadDetails = Some(
            uploadDetails.copy(
              size = 1025L
            )
          )
        )

      stubReadyUpload(upload)
      stubSuccessfulAddAttachment()
      stubSuccessfulCleanup(upload.uploadId)

      service
        .addUploadedAttachment(
          applicationId,
          upload.uploadId,
          completeUploadRequest
        )
        .futureValue

      captureAddAttachmentRequest().fileSize shouldBe 2
    }

    "allow a file size of exactly 9999 KB" in {
      val upload =
        readyUpload.copy(
          uploadDetails = Some(
            uploadDetails.copy(
              size = 1024L * 9999L
            )
          )
        )

      stubReadyUpload(upload)
      stubSuccessfulAddAttachment()
      stubSuccessfulCleanup(upload.uploadId)

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            upload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.Added(
          addAttachmentResponse
        )

      captureAddAttachmentRequest().fileSize shouldBe
        9999
    }

    "return InvalidFileSize when the rounded KB value exceeds 9999" in {
      val upload =
        readyUpload.copy(
          uploadDetails = Some(
            uploadDetails.copy(
              size = (1024L * 9999L) + 1L
            )
          )
        )

      stubReadyUpload(upload)

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            upload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.InvalidFileSize

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "return InvalidFileSize for a negative file size" in {
      val upload =
        readyUpload.copy(
          uploadDetails = Some(
            uploadDetails.copy(
              size = -1L
            )
          )
        )

      stubReadyUpload(upload)

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            upload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.InvalidFileSize

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "propagate a repository lookup failure" in {
      val exception =
        new RuntimeException(
          "Mongo lookup failed"
        )

      when(
        repository.find(readyUpload.uploadId)
      ).thenReturn(
        Future.failed(exception)
      )

      val thrown =
        service
          .addUploadedAttachment(
            applicationId,
            readyUpload.uploadId,
            completeUploadRequest
          )
          .failed
          .futureValue

      thrown shouldBe exception

      verifyNoInteractions(euVatCandeService)

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "propagate a Cande failure without removing staged file content" in {
      val exception =
        new RuntimeException(
          "Cande addAttachment failed"
        )

      stubReadyUpload()

      when(
        euVatCandeService.addAttachment(
          any[AddAttachmentRequest]
        )(
          any[HeaderCarrier]
        )
      ).thenReturn(
        Future.failed(exception)
      )

      val thrown =
        service
          .addUploadedAttachment(
            applicationId,
            readyUpload.uploadId,
            completeUploadRequest
          )
          .failed
          .futureValue

      thrown shouldBe exception

      verify(repository, never())
        .markAddedToCande(any[String], any[Int])
    }

    "still return Added when deleting staged content fails after Cande succeeds" in {
      val cleanupException =
        new RuntimeException(
          "Mongo cleanup failed"
        )

      stubReadyUpload()
      stubSuccessfulAddAttachment()

      when(
        repository.markAddedToCande(
          readyUpload.uploadId,
          addAttachmentResponse.attachmentNumber
        )
      ).thenReturn(
        Future.failed(cleanupException)
      )

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            readyUpload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.Added(
          addAttachmentResponse
        )

      verify(repository)
        .markAddedToCande(
          readyUpload.uploadId,
          addAttachmentResponse.attachmentNumber
        )
    }

    "still return Added when staged content was already absent after Cande succeeds" in {
      stubReadyUpload()
      stubSuccessfulAddAttachment()

      when(
        repository.markAddedToCande(
          readyUpload.uploadId,
          addAttachmentResponse.attachmentNumber
        )
      ).thenReturn(
        Future.successful(false)
      )

      val result =
        service
          .addUploadedAttachment(
            applicationId,
            readyUpload.uploadId,
            completeUploadRequest
          )
          .futureValue

      result shouldBe
        AddUploadedAttachmentResult.Added(
          addAttachmentResponse
        )

      verify(repository)
        .markAddedToCande(
          readyUpload.uploadId,
          addAttachmentResponse.attachmentNumber
        )
    }
  }

  "EuVatFileUploadService.deleteAttachment" should {

    "propagate a Cande failure without removing the upload record" in {
      val exception =
        new RuntimeException(
          "Cande deleteAttachment failed"
        )

      stubAttachmentDetails()

      when(
        euVatCandeService.deleteAttachment(
          any[DeleteAttachmentRequest]
        )(
          any[HeaderCarrier]
        )
      ).thenReturn(
        Future.failed(exception)
      )

      val thrown =
        service
          .deleteAttachment(deleteAttachmentRequest)
          .failed
          .futureValue

      thrown shouldBe exception

      verify(repository, never())
        .deleteByAttachmentNumber(any[Long], any[Int], any[String])
    }

    "still return the Cande response when removing the upload record fails" in {
      val cleanupException =
        new RuntimeException(
          "Mongo delete failed"
        )

      stubAttachmentDetails()
      stubSuccessfulDeleteAttachment()

      when(
        repository.deleteByAttachmentNumber(
          applicationId,
          deleteAttachmentRequest.attachmentNumber,
          "invoice.pdf"
        )
      ).thenReturn(
        Future.failed(cleanupException)
      )

      val result =
        service
          .deleteAttachment(deleteAttachmentRequest)
          .futureValue

      result shouldBe
        deleteAttachmentResponse

      verify(repository)
        .deleteByAttachmentNumber(
          applicationId,
          deleteAttachmentRequest.attachmentNumber,
          "invoice.pdf"
        )
    }

    "delete from Cande without removing the upload record when the attachment details lookup fails" in {
      val lookupException =
        new RuntimeException(
          "Cande getAttachmentDetails failed"
        )

      stubSuccessfulDeleteAttachment()

      when(
        euVatCandeService.getAttachmentDetails(
          any[GetAttachmentDetailsRequest]
        )(
          any[HeaderCarrier]
        )
      ).thenReturn(
        Future.failed(lookupException)
      )

      val result =
        service
          .deleteAttachment(deleteAttachmentRequest)
          .futureValue

      result shouldBe
        deleteAttachmentResponse

      verify(repository, never())
        .deleteByAttachmentNumber(any[Long], any[Int], any[String])
    }

    "delete from Cande without removing the upload record when the attachment has no file name" in {

      stubSuccessfulDeleteAttachment()

      when(
        euVatCandeService.getAttachmentDetails(
          any[GetAttachmentDetailsRequest]
        )(
          any[HeaderCarrier]
        )
      ).thenReturn(
        Future.successful(
          attachmentDetailsResponse.copy(
            fileName = None
          )
        )
      )

      val result =
        service
          .deleteAttachment(deleteAttachmentRequest)
          .futureValue

      result shouldBe
        deleteAttachmentResponse

      verify(repository, never())
        .deleteByAttachmentNumber(any[Long], any[Int], any[String])
    }

    "still return the Cande response when no upload record matches" in {
      stubAttachmentDetails()
      stubSuccessfulDeleteAttachment()

      when(
        repository.deleteByAttachmentNumber(
          applicationId,
          deleteAttachmentRequest.attachmentNumber,
          "invoice.pdf"
        )
      ).thenReturn(
        Future.successful(false)
      )

      val result =
        service
          .deleteAttachment(deleteAttachmentRequest)
          .futureValue

      result shouldBe
        deleteAttachmentResponse

      verify(repository)
        .deleteByAttachmentNumber(
          applicationId,
          deleteAttachmentRequest.attachmentNumber,
          "invoice.pdf"
        )
    }

    "return the Cande response and remove the upload record after Cande succeeds" in {
      stubAttachmentDetails()
      stubSuccessfulDeleteAttachment()
      stubSuccessfulUploadRemoval()

      val result =
        service
          .deleteAttachment(deleteAttachmentRequest)
          .futureValue

      result shouldBe
        deleteAttachmentResponse

      verify(repository)
        .deleteByAttachmentNumber(
          applicationId,
          deleteAttachmentRequest.attachmentNumber,
          "invoice.pdf"
        )
    }
  }
