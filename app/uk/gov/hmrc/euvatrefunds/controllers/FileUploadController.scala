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
import play.api.libs.json.{JsError, JsValue, Json}
import play.api.mvc.{Action, AnyContent, ControllerComponents}
import uk.gov.hmrc.euvatrefunds.actions.AuthAction
import uk.gov.hmrc.euvatrefunds.models.requests.CompleteUploadRequest
import uk.gov.hmrc.euvatrefunds.services.{AddUploadedAttachmentResult, CreateUploadTrackingError, CreateUploadTrackingService, EuVatFileUploadService}
import uk.gov.hmrc.play.bootstrap.backend.controller.BackendController

import scala.concurrent.{ExecutionContext, Future}

// all supporting-document upload endpoints; each action uses its own service
class FileUploadController @Inject() (
  authorise: AuthAction,
  createUploadTrackingService: CreateUploadTrackingService,
  uploadSummaryService: EuVatFileUploadService,
  val cc: ControllerComponents
)(implicit ec: ExecutionContext)
    extends BackendController(cc)
    with Logging:

  def createUploadTracking(
    applicationId: Long,
    successRedirect: Option[String],
    errorRedirect: Option[String]
  ): Action[AnyContent] =
    authorise.async { implicit request =>
      createUploadTrackingService
        .createUploadTracking(applicationId, successRedirect, errorRedirect)
        .map {
          case Right(response) =>
            Created(Json.toJson(response))
          case Left(CreateUploadTrackingError.ApplicationNotFound) =>
            logger.warn(s"No application found with id $applicationId")
            NotFound(s"No application found with id $applicationId")
        }
        .recover { case ex: Exception =>
          logger.error(s"Error while creating upload tracking for application $applicationId", ex)
          InternalServerError("Failed to create upload tracking")
        }
    }

  def getUploadStatus(
    uploadId: String
  ): Action[AnyContent] =
    Action.async {
      uploadSummaryService
        .getUploadStatus(uploadId)
        .map {
          case Some(response) =>
            Ok(Json.toJson(response))

          case None =>
            NotFound(
              Json.obj(
                "errorMessage" -> "Upload not found",
                "errorCode"    -> "UPLOAD_NOT_FOUND"
              )
            )
        }
        .recover { case exception =>
          logger.error(
            s"Failed to retrieve upload status for uploadId: $uploadId",
            exception
          )

          InternalServerError(
            Json.obj(
              "errorMessage" -> "Failed to retrieve upload status",
              "errorCode"    -> "UPLOAD_STATUS_ERROR"
            )
          )
        }
    }

  def addUploadedAttachment(
    applicationId: Long,
    uploadId: String
  ): Action[JsValue] =
    Action.async(parse.json) { implicit request =>

      request.body
        .validate[CompleteUploadRequest]
        .fold(
          errors =>
            Future.successful(
              BadRequest(
                Json.obj(
                  "errorMessage" -> "Invalid add attachment request",
                  "errorCode"    -> "INVALID_ADD_ATTACHMENT_REQUEST",
                  "errors"       -> JsError.toJson(errors)
                )
              )
            ),
          completeUploadRequest =>
            uploadSummaryService
              .addUploadedAttachment(
                applicationId = applicationId,
                uploadId      = uploadId,
                request       = completeUploadRequest
              )
              .map {
                case AddUploadedAttachmentResult.Added(response) =>
                  Ok(Json.toJson(response))

                case AddUploadedAttachmentResult.UploadNotFound =>
                  NotFound(
                    Json.obj(
                      "errorMessage" -> "Upload not found",
                      "errorCode"    -> "UPLOAD_NOT_FOUND"
                    )
                  )

                case AddUploadedAttachmentResult.UploadDoesNotBelongToApplication =>
                  NotFound(
                    Json.obj(
                      "errorMessage" -> "Upload not found",
                      "errorCode"    -> "UPLOAD_NOT_FOUND"
                    )
                  )

                case AddUploadedAttachmentResult.UploadNotReady =>
                  Conflict(
                    Json.obj(
                      "errorMessage" -> "Upload is not ready",
                      "errorCode"    -> "UPLOAD_NOT_READY"
                    )
                  )

                case AddUploadedAttachmentResult.UploadDataMissing =>
                  InternalServerError(
                    Json.obj(
                      "errorMessage" -> "Upload data is incomplete",
                      "errorCode"    -> "UPLOAD_DATA_MISSING"
                    )
                  )

                case AddUploadedAttachmentResult.InvalidFileSize =>
                  InternalServerError(
                    Json.obj(
                      "errorMessage" -> "Upload file size is invalid",
                      "errorCode"    -> "INVALID_FILE_SIZE"
                    )
                  )
                case AddUploadedAttachmentResult.InvalidFileType =>
                  InternalServerError(
                    Json.obj(
                      "errorMessage" -> "Upload file type is invalid",
                      "errorCode"    -> "INVALID_FILE_TYPE"
                    )
                  )
              }
        )
    }

  def getUploadSummary(applicationId: Long): Action[AnyContent] =
    authorise.async { _ =>
      uploadSummaryService
        .getUploadSummary(applicationId)
        .map {
          case Some(summary) =>
            logger.info(s"Retrieved upload summary for applicationId: $applicationId with ${summary.uploads.size} upload(s)")
            Ok(Json.toJson(summary))
          case None =>
            logger.warn(s"No uploads found for applicationId=$applicationId")
            NotFound(s"No upload records found for applicationId: $applicationId")
        }
        .recover { case ex =>
          logger.error(s"Error retrieving upload summary for applicationId: $applicationId: ${ex.getMessage}", ex)
          InternalServerError("Currently experiencing issues with our service")
        }
    }

  def deleteUpload(applicationId: Long, reference: String): Action[AnyContent] =
    authorise.async { _ =>
      uploadSummaryService
        .deleteUpload(applicationId, reference)
        .map {
          case true =>
            logger.info(s"Deleted upload $reference for applicationId: $applicationId")
            NoContent
          case false =>
            logger.warn(s"No upload $reference found for applicationId: $applicationId")
            NotFound(s"No upload found with reference $reference for applicationId: $applicationId")
        }
        .recover { case ex =>
          logger.error(s"Error deleting upload $reference for applicationId: $applicationId: ${ex.getMessage}", ex)
          InternalServerError("Currently experiencing issues with our service")
        }
    }
