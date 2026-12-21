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
import uk.gov.hmrc.euvatrefunds.models.requests.*
import uk.gov.hmrc.euvatrefunds.models.responses.{ApplicationCountsResponse, SupplierTaxIdentifierCountResponse}
import uk.gov.hmrc.euvatrefunds.services.EuVatCandeService
import uk.gov.hmrc.play.bootstrap.backend.controller.BackendController

import scala.concurrent.{ExecutionContext, Future}

class EuVatCandeController @Inject() (
  authorise: AuthAction,
  service: EuVatCandeService,
  val cc: ControllerComponents
)(implicit ec: ExecutionContext)
    extends BackendController(cc)
    with Logging:

  def createApplication: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[ApplicationRequest]) match {
        case None =>
          logger.warn("Invalid JSON for ApplicationRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(appRequest) =>
          service
            .createApplication(appRequest, request.identifierValue)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while creating the refund application", ex)
              InternalServerError("Failed to create refund application")
            }
      }
    }

  def getLatestApplications: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[LatestApplicationRequest]) match {
        case Some(latestApplicationRequest) =>
          service.getLatestApplications(latestApplicationRequest).map { response =>
            Ok(Json.toJson(response))
          }
        case None =>
          Future.successful(BadRequest("Invalid request body"))
      }
    }

  def addPurchase: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[AddPurchaseRequest]) match {
        case None =>
          logger.warn("Invalid JSON for AddPurchaseRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(purchaseRequest) =>
          service
            .addPurchase(purchaseRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while adding the purchase", ex)
              InternalServerError("Failed to add purchase")
            }
      }
    }

  def getPurchaseDetails(applicationId: Long, itemNumber: Int): Action[AnyContent] =
    authorise.async { implicit request =>
      val detailsRequest = GetPurchaseDetailsRequest(applicationId = applicationId, itemNumber = itemNumber)

      service
        .getPurchaseDetails(detailsRequest)
        .map { response =>
          Ok(Json.toJson(response))
        }
        .recover { case ex: Exception =>
          logger.error("Error while retrieving the purchase details", ex)
          InternalServerError("Failed to retrieve purchase details")
        }
    }

  def getImportDetails(applicationId: Long, itemNumber: Int): Action[AnyContent] =
    authorise.async { implicit request =>
      service
        .getImportDetails(applicationId, itemNumber)
        .map { response =>
          Ok(Json.toJson(response))
        }
        .recover { case ex: Exception =>
          logger.error("Error while retrieving import details", ex)
          InternalServerError("Failed to retrieve import details")
        }
    }

  def getSupplierTaxIdentifierCount: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[SupplierTaxIdentifierCountRequest]) match {
        case None =>
          logger.warn("Invalid JSON for SupplierTaxIdentifierCountRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(supplierReq) =>
          service
            .getSupplierTaxIdentifierCount(supplierReq)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while retrieving supplier tax identifier count", ex)
              InternalServerError("Failed to retrieve supplier tax identifier count")
            }
      }
    }

  def getSupplierVrnCount: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[SupplierVrnCountRequest]) match {
        case None =>
          logger.warn("Invalid JSON for SupplierVrnCountRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(vrnCountRequest) =>
          service
            .getSupplierVrnCount(vrnCountRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while retrieving supplier VRN count", ex)
              InternalServerError("Failed to retrieve supplier VRN count")
            }
      }
    }

  def addImport: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[AddImportRequest]) match {
        case None =>
          logger.warn("Invalid JSON for AddImportRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(importRequest) =>
          service
            .addImport(importRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while adding the import", ex)
              InternalServerError("Failed to add import")
            }
      }
    }

  def addAttachment: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[AddAttachmentRequest]) match {
        case None =>
          logger.warn("Invalid JSON for AddAttachmentRequest")
          Future.successful(BadRequest("Invalid request body"))

        case Some(attachmentRequest) =>
          service
            .addAttachment(attachmentRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error(
                s"Error while adding attachment for applicationId: ${attachmentRequest.applicationId}",
                ex
              )
              InternalServerError("Failed to add attachment")
            }
      }
    }

  def updateImportDetails: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[UpdateImportDetailsRequest]) match {
        case None =>
          logger.warn("Invalid JSON for UpdateImportDetailsRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(updateRequest) =>
          service
            .updateImportDetails(updateRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while updating the import details", ex)
              InternalServerError("Failed to update import details")
            }
      }
    }

  def updatePurchaseDetails: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[UpdatePurchaseRequest]) match {
        case None =>
          logger.warn("Invalid JSON for UpdatePurchaseRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(updateRequest) =>
          service
            .updatePurchaseDetails(updateRequest)
            .map(response => Ok(Json.toJson(response)))
            .recover { case ex: Exception =>
              logger.error("Error while updating the purchase", ex)
              InternalServerError("Failed to update purchase")
            }
      }
    }

  def getPurchaseImportList: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[PurchaseImportListRequest]) match {
        case None =>
          logger.warn("Invalid JSON for getPurchaseImportList")
          Future.successful(BadRequest("Invalid request body"))
        case Some(purchaseImportRequest) =>
          service
            .getPurchaseImportList(purchaseImportRequest)
            .map(response => Ok(Json.toJson(response)))
            .recover { case e: Exception =>
              logger.error("Error retrieving purchase import list", e)
              InternalServerError("Failed to retrieve purchase import list")
            }
      }
    }

  def getAllAttachments: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[GetAllAttachmentsRequest]) match {
        case None =>
          logger.warn("Invalid JSON for GetAllAttachmentsRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(getAllAttachmentsRequest) =>
          service
            .getAllAttachments(getAllAttachmentsRequest)
            .map(response => Ok(Json.toJson(response)))
            .recover { case e: Exception =>
              logger.error("Error retrieving all attachments", e)
              InternalServerError("Failed to retrieve attachments")
            }
      }
    }

  def deleteApplication: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[DeleteApplicationRequest]) match {
        case None =>
          logger.warn("Invalid JSON for DeleteApplicationRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(deleteRequest) =>
          service
            .deleteApplication(deleteRequest)
            .map { response =>
              Status(response.status)(response.body)
            }
            .recover { case ex: Exception =>
              logger.error("Error while deleting the application", ex)
              InternalServerError("Failed to delete application")
            }
      }
    }

  def updateApplicationDetails: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[UpdateApplicationDetailsRequest]) match {
        case None =>
          logger.warn("Invalid JSON for UpdateApplicationDetailsRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(updateRequest) =>
          service
            .updateApplicationDetails(updateRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while updating the application details", ex)
              InternalServerError("Failed to update application details")
            }
      }
    }

  def deletePurchase: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[DeletePurchaseRequest]) match {
        case None =>
          logger.warn("Invalid JSON for DeletePurchaseRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(deleteRequest) =>
          service
            .deletePurchase(deleteRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while deleting the purchase", ex)
              InternalServerError("Failed to delete purchase")
            }
      }
    }

  def getSadReferenceCount: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[SadReferenceCountRequest]) match {
        case None =>
          logger.warn("Invalid JSON for SadReferenceCountRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(sadReferenceCountRequest) =>
          service
            .getSadReferenceCount(sadReferenceCountRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while retrieving SAD reference count", ex)
              InternalServerError("Failed to retrieve SAD reference count")
            }
      }
    }

  def deleteImport: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[DeleteImportRequest]) match {
        case None =>
          logger.warn("Invalid JSON for DeleteImportRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(deleteRequest) =>
          service
            .deleteImport(deleteRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while deleting the import", ex)
              InternalServerError("Failed to delete import")
            }
      }
    }

  def getReferenceInformationCount: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[ReferenceInfoCountRequest]) match {
        case None =>
          logger.warn("Invalid JSON for ReferenceInfoCountRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(request) =>
          service
            .getReferenceInformationCount(request)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while getting reference information count", ex)
              InternalServerError("Failed to get reference information count")
            }
      }
    }

  def getApplicationDetails(applicationId: Long): Action[AnyContent] =
    authorise.async { implicit request =>
      service
        .getApplicationDetails(applicationId)
        .map { response =>
          Ok(Json.toJson(response))
        }
        .recover { case ex: Exception =>
          logger.error("Error while retrieving application details", ex)
          InternalServerError("Failed to retrieve application details")
        }
    }

  def getAttachmentDetails(applicationId: Long, attachmentNumber: Int): Action[AnyContent] =

    val detailsRequest = GetAttachmentDetailsRequest(applicationId = applicationId, attachmentNumber = attachmentNumber)

    authorise.async { implicit request =>
      service
        .getAttachmentDetails(detailsRequest)
        .map { response =>
          Ok(Json.toJson(response))
        }
        .recover { case ex: Exception =>
          logger.error("Error while retrieving attachment details", ex)
          InternalServerError("Failed to retrieve attachment details")
        }
    }

  def getFullAttachmentDetails(applicationId: Long, attachmentNumber: Int): Action[AnyContent] =

    val fullDetailsRequest = GetFullAttachmentDetailsRequest(applicationId = applicationId, attachmentNumber = attachmentNumber)

    authorise.async { implicit request =>
      service
        .getFullAttachmentDetails(fullDetailsRequest)
        .map { response =>
          Ok(Json.toJson(response))
        }
        .recover { case ex: Exception =>
          logger.error("Error while retrieving full attachment details", ex)
          InternalServerError("Failed to retrieve full attachment details")
        }
    }

  def deleteAttachment: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[DeleteAttachmentRequest]) match {
        case None =>
          logger.warn("Invalid JSON for DeleteAttachmentRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(deleteRequest) =>
          service
            .deleteAttachment(deleteRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error("Error while deleting the attachment", ex)
              InternalServerError("Failed to delete attachment")
            }
      }
    }

  def getApplicationForSubmission(applicationId: Long): Action[AnyContent] =
    authorise.async { implicit request =>
      service
        .getApplicationForSubmission(applicationId)
        .map { response =>
          Ok(Json.toJson(response))
        }
        .recover { case ex: Exception =>
          logger.error("Error while retrieving application for Submission", ex)
          InternalServerError("Failed to retrieve application for Submission")
        }
    }

  def getApplicationCounts(applicationId: Long): Action[AnyContent] =
    authorise.async { implicit request =>
      service
        .getApplicationCounts(applicationId)
        .map(response => Ok(Json.toJson(response)))
        .recover { case ex: Exception =>
          logger.error("Error while retrieving application counts", ex)
          InternalServerError("Failed to retrieve application counts")
        }
    }

  def getSubmissionDateTime(applicationId: Long): Action[AnyContent] =
    authorise.async { implicit request =>
      service
        .getSubmissionDateTime(applicationId)
        .map(response => Ok(Json.toJson(response)))
        .recover { case ex: Exception =>
          logger.error("Error while retrieving submission date", ex)
          InternalServerError("Failed to retrieve submission date")
        }
    }

  def amendApplication: Action[AnyContent] =
    authorise.async { implicit request =>
      request.body.asJson.flatMap(_.asOpt[AmendApplicationRequest]) match {
        case None =>
          logger.warn("Invalid JSON for AmendApplicationRequest")
          Future.successful(BadRequest("Invalid request body"))
        case Some(amendRequest) =>
          service
            .amendApplication(amendRequest)
            .map { response =>
              Ok(Json.toJson(response))
            }
            .recover { case ex: Exception =>
              logger.error(s"Error while amending application ${amendRequest.applicationId}", ex)
              InternalServerError("Failed to amend application")
            }
      }
    }
