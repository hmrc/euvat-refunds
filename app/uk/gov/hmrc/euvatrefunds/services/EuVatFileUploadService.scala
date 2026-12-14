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

import play.api.Logging
import uk.gov.hmrc.euvatrefunds.models.UploadSummary
import uk.gov.hmrc.euvatrefunds.models.requests.{AddAttachmentRequest, CompleteUploadRequest, DeleteAttachmentRequest, GetAttachmentDetailsRequest}
import uk.gov.hmrc.euvatrefunds.models.responses.{AddAttachmentResponse, DeleteAttachmentResponse, UploadSummaryResponse}
import uk.gov.hmrc.euvatrefunds.models.upload.{FileStatus, UploadRecord}
import uk.gov.hmrc.euvatrefunds.repositories.UploadRepository
import uk.gov.hmrc.http.HeaderCarrier

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

sealed trait AddUploadedAttachmentResult

object AddUploadedAttachmentResult:
  final case class Added(response: AddAttachmentResponse) extends AddUploadedAttachmentResult
  case object UploadNotFound                              extends AddUploadedAttachmentResult
  case object UploadDoesNotBelongToApplication            extends AddUploadedAttachmentResult
  case object UploadNotReady                              extends AddUploadedAttachmentResult
  case object UploadDataMissing                           extends AddUploadedAttachmentResult
  case object InvalidFileSize                             extends AddUploadedAttachmentResult
  case object InvalidFileType                             extends AddUploadedAttachmentResult

class EuVatFileUploadService @Inject() (repository: UploadRepository, euVatCandeService: EuVatCandeService)(implicit ec: ExecutionContext)
    extends Logging {

  def getUploadSummary(applicationId: Long): Future[Option[UploadSummaryResponse]] =
    repository.findAll(applicationId).map {
      case Nil     => None
      case uploads => Some(UploadSummaryResponse(applicationId = applicationId, uploads = uploads.map(toSummary)))
    }

  def deleteUpload(applicationId: Long, reference: String): Future[Boolean] =
    repository.deleteUpload(applicationId = applicationId, reference = reference)

  def addUploadedAttachment(applicationId: Long, uploadId: String, request: CompleteUploadRequest)(implicit
    hc: HeaderCarrier
  ): Future[AddUploadedAttachmentResult] =
    repository.find(uploadId).flatMap {
      case None                                                  => Future.successful(AddUploadedAttachmentResult.UploadNotFound)
      case Some(upload) if upload.applicationId != applicationId => Future.successful(AddUploadedAttachmentResult.UploadDoesNotBelongToApplication)
      case Some(upload) if upload.fileStatus != FileStatus.Ready => Future.successful(AddUploadedAttachmentResult.UploadNotReady)
      case Some(upload)                                          => addReadyUpload(upload = upload, request = request)
    }

  def deleteAttachment(request: DeleteAttachmentRequest)(implicit hc: HeaderCarrier): Future[DeleteAttachmentResponse] =
    for {
      fileName <- findAttachmentFileName(request)
      response <- euVatCandeService.deleteAttachment(request)
      _        <- removeUploadAfterAttachmentDeleted(request, fileName)
    } yield response

  private def findAttachmentFileName(request: DeleteAttachmentRequest)(implicit hc: HeaderCarrier): Future[Option[String]] =
    euVatCandeService
      .getAttachmentDetails(GetAttachmentDetailsRequest(applicationId = request.applicationId, attachmentNumber = request.attachmentNumber))
      .map(_.fileName)
      .recover { case exception =>
        logger.warn(s"Could not get attachment details for attachment ${request.attachmentNumber}, applicationId: ${request.applicationId}",
                    exception
                   )
        None
      }

  private def removeUploadAfterAttachmentDeleted(request: DeleteAttachmentRequest, fileName: Option[String]): Future[Unit] =
    fileName match {
      case None =>
        logger.warn(s"No file name for attachment ${request.attachmentNumber}, applicationId: ${request.applicationId}. Upload record was no removed")
        Future.unit
      case Some(name) =>
        repository
          .deleteByAttachmentNumber(applicationId = request.applicationId, attachmentNumber = request.attachmentNumber, fileName = name)
          .map {
            case true  => ()
            case false => logger.warn(s"No upload record found for attachment ${request.attachmentNumber}, applicationId: ${request.applicationId}")
          }
          .recover { case exception =>
            logger.error(
              s"Could not remove upload record for attachment ${request.attachmentNumber}, applicationId: ${request.applicationId}, exception"
            )
          }
    }

  private val supportedFileTypes = Set("pdf", "jpeg", "jpg", "tiff", "tif")

  private def getFileType(fileName: String): Option[String] =
    fileName.lastIndexOf('.') match {
      case index if index >= 0 && index < fileName.length - 1 =>
        val extension = fileName.substring(index + 1).toLowerCase
        Option.when(supportedFileTypes.contains(extension))(extension)
      case _ => None
    }

  private def addReadyUpload(upload: UploadRecord, request: CompleteUploadRequest)(implicit hc: HeaderCarrier): Future[AddUploadedAttachmentResult] =
    (upload.uploadDetails, upload.fileContent) match {
      case (Some(uploadDetails), Some(fileContent)) =>
        (getFileType(uploadDetails.fileName), fileSizeInKb(uploadDetails.size)) match {
          case (Some(fileType), Some(fileSize)) =>
            val addAttachmentRequest =
              AddAttachmentRequest(
                applicationId        = upload.applicationId,
                fileName             = uploadDetails.fileName,
                fileType             = fileType,
                fileDescription      = request.fileDescription,
                fileSize             = fileSize,
                fileContent          = fileContent,
                updateSequenceNumber = request.updateSequenceNumber
              )

            euVatCandeService
              .addAttachment(addAttachmentRequest)
              .flatMap(response =>
                clearFileContentAfterSuccess(upload.uploadId, response.attachmentNumber).map(_ => AddUploadedAttachmentResult.Added(response))
              )

          case (None, _) => Future.successful(AddUploadedAttachmentResult.InvalidFileType)
          case (_, None) => Future.successful(AddUploadedAttachmentResult.InvalidFileSize)
        }

      case _ => Future.successful(AddUploadedAttachmentResult.UploadDataMissing)
    }

  private def fileSizeInKb(sizeInBytes: Long): Option[Int] =
    if sizeInBytes < 0 then None
    else
      val sizeInKb = (sizeInBytes + 1023) / 1024

      Option.when(sizeInKb <= 9999)(sizeInKb.toInt)

  private def clearFileContentAfterSuccess(uploadId: String, attachmentNumber: Int): Future[Unit] =
    repository
      .markAddedToCande(uploadId = uploadId, attachmentNumber = attachmentNumber)
      .map {
        case true  => ()
        case false => logger.warn(s"Temporary file content was not removed for upload $uploadId after successful attachment creation")
      }
      .recover { case exception =>
        /*
         * Cande has already created the attachment. Do not fail the request,
         * because retrying addAttachment could create a duplicate attachment.
         */
        logger.error(s"Could not remove temporary file content for upload $uploadId after successful attachment creation", exception)
      }

  private def toSummary(
    upload: UploadRecord
  ): UploadSummary =
    UploadSummary(
      uploadId       = upload.uploadId,
      reference      = upload.reference,
      fileStatus     = upload.fileStatus,
      uploadUrl      = upload.uploadUrl,
      fields         = Some(upload.fields),
      fileName       = upload.uploadDetails.map(_.fileName),
      failureDetails = upload.failureDetails
    )
}
