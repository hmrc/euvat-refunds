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

package uk.gov.hmrc.euvatrefunds.services

import com.google.inject.Inject
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.connectors.{EuVatStubsConnector, RdsCandeProxyConnector}
import uk.gov.hmrc.euvatrefunds.models.requests.*
import uk.gov.hmrc.euvatrefunds.models.responses.*
import uk.gov.hmrc.http.HttpResponse
import uk.gov.hmrc.http.HeaderCarrier

import scala.concurrent.Future

class EuVatCandeService @Inject() (
  rdsCandeProxyConnector: RdsCandeProxyConnector,
  euVatStubsConnector: EuVatStubsConnector,
  configuration: Configuration
) {

  private val candeStubbed: Boolean = configuration.get[Boolean]("feature-switch.rds-cande-stubbed")

  def createApplication(request: ApplicationRequest, vrn: String)(implicit hc: HeaderCarrier): Future[ApplicationResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.createApplication(request, vrn)
    } else {
      rdsCandeProxyConnector.createApplication(request)
    }
  }

  def getLatestApplications(latestApplicationRequest: LatestApplicationRequest)(implicit hc: HeaderCarrier): Future[LatestApplicationResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getLatestApplications(latestApplicationRequest)
    } else {
      rdsCandeProxyConnector.getLatestApplications(latestApplicationRequest)
    }
  }

  def addPurchase(addPurchaseRequest: AddPurchaseRequest)(implicit hc: HeaderCarrier): Future[AddPurchaseResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.addPurchase(addPurchaseRequest)
    } else {
      rdsCandeProxyConnector.addPurchase(addPurchaseRequest)
    }
  }

  def getPurchaseDetails(request: GetPurchaseDetailsRequest)(implicit hc: HeaderCarrier): Future[GetPurchaseDetailsResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getPurchaseDetails(request)
    } else {
      rdsCandeProxyConnector.getPurchaseDetails(request)
    }
  }

  def updateApplicationDetails(
    updateRequest: UpdateApplicationDetailsRequest
  )(implicit hc: HeaderCarrier): Future[UpdateApplicationDetailsResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.updateApplicationDetails(updateRequest)
    } else {
      rdsCandeProxyConnector.updateApplicationDetails(updateRequest)
    }
  }

  def updateEncryptionStatus(
    updateRequest: UpdateApplicationDetailsRequest,
    decryptedIbanCode: Option[String],
    decryptedBicCode: Option[String]
  )(implicit hc: HeaderCarrier): Future[UpdateApplicationDetailsResponse] = {
    val maskedRequest = updateRequest.copy(
      ibanCode         = decryptedIbanCode.map(maskLastFour),
      bicCode          = decryptedBicCode.map(maskLastFour),
      encryptionStatus = Some("M")
    )

    updateApplicationDetails(maskedRequest)
  }

  private def maskLastFour(value: String): String =
    "*" * value.dropRight(4).length + value.takeRight(4)

  def getImportDetails(applicationId: Long, itemNumber: Int)(implicit hc: HeaderCarrier): Future[GetImportDetailsResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getImportDetails(applicationId, itemNumber)
    } else {
      rdsCandeProxyConnector.getImportDetails(applicationId, itemNumber)
    }
  }

  def updateImportDetails(updateRequest: UpdateImportDetailsRequest)(implicit hc: HeaderCarrier): Future[UpdateImportDetailsResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.updateImportDetails(updateRequest)
    } else {
      rdsCandeProxyConnector.updateImportDetails(updateRequest)
    }
  }

  def updatePurchaseDetails(updateRequest: UpdatePurchaseRequest)(implicit hc: HeaderCarrier): Future[UpdatePurchaseResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.updatePurchaseDetails(updateRequest)
    } else {
      rdsCandeProxyConnector.updatePurchaseDetails(updateRequest)
    }
  }

  def deleteApplication(request: DeleteApplicationRequest)(implicit hc: HeaderCarrier): Future[HttpResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.deleteApplication(request)
    } else {
      rdsCandeProxyConnector.deleteApplication(request)
    }
  }

  def addImport(addImportRequest: AddImportRequest)(implicit hc: HeaderCarrier): Future[AddImportResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.addImport(addImportRequest)
    } else {
      rdsCandeProxyConnector.addImport(addImportRequest)
    }
  }

  def addAttachment(
    addAttachmentRequest: AddAttachmentRequest
  )(implicit hc: HeaderCarrier): Future[AddAttachmentResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.addAttachment(addAttachmentRequest)
    } else {
      rdsCandeProxyConnector.addAttachment(addAttachmentRequest)
    }
  }

  def getSupplierTaxIdentifierCount(
    request: SupplierTaxIdentifierCountRequest
  )(implicit hc: HeaderCarrier): Future[SupplierTaxIdentifierCountResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getSupplierTaxIdentifierCount(request)
    } else {
      rdsCandeProxyConnector.getSupplierTaxIdentifierCount(request)
    }
  }

  def getSupplierVrnCount(request: SupplierVrnCountRequest)(implicit hc: HeaderCarrier): Future[SupplierVrnCountResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getSupplierVrnCount(request)
    } else {
      rdsCandeProxyConnector.getSupplierVrnCount(request)
    }
  }

  def getPurchaseImportList(request: PurchaseImportListRequest)(implicit hc: HeaderCarrier): Future[PurchaseImportListResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getPurchaseImportList(request)
    } else {
      rdsCandeProxyConnector.getPurchaseImportList(request)
    }
  }

  def getAllAttachments(request: GetAllAttachmentsRequest)(implicit hc: HeaderCarrier): Future[GetAllAttachmentsResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getAllAttachments(request)
    } else {
      rdsCandeProxyConnector.getAllAttachments(request)
    }
  }

  def deletePurchase(request: DeletePurchaseRequest)(implicit hc: HeaderCarrier): Future[DeletePurchaseResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.deletePurchase(request)
    } else {
      rdsCandeProxyConnector.deletePurchase(request)
    }
  }

  def getSadReferenceCount(request: SadReferenceCountRequest)(implicit hc: HeaderCarrier): Future[SadReferenceCountResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getSadReferenceCount(request)
    } else {
      rdsCandeProxyConnector.getSadReferenceCount(request)
    }
  }

  def deleteImport(request: DeleteImportRequest)(implicit hc: HeaderCarrier): Future[DeleteImportResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.deleteImport(request)
    } else {
      rdsCandeProxyConnector.deleteImport(request)
    }
  }

  def getReferenceInformationCount(
    request: ReferenceInfoCountRequest
  )(implicit hc: HeaderCarrier): Future[ReferenceInfoCountResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getReferenceInformationCount(request)
    } else {
      rdsCandeProxyConnector.getReferenceInformationCount(request)
    }
  }

  def getApplicationDetails(applicationId: Long)(implicit hc: HeaderCarrier): Future[ApplicationDetailsResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getApplicationDetails(applicationId)
    } else {
      rdsCandeProxyConnector.getApplicationDetails(applicationId)
    }
  }

  def getAttachmentDetails(request: GetAttachmentDetailsRequest)(implicit hc: HeaderCarrier): Future[GetAttachmentDetailsResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getAttachmentDetails(request)
    } else {
      rdsCandeProxyConnector.getAttachmentDetails(request)
    }
  }

  def getFullAttachmentDetails(request: GetFullAttachmentDetailsRequest)(implicit hc: HeaderCarrier): Future[GetFullAttachmentDetailsResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getFullAttachmentDetails(request)
    } else {
      rdsCandeProxyConnector.getFullAttachmentDetails(request)
    }
  }

  def deleteAttachment(request: DeleteAttachmentRequest)(implicit hc: HeaderCarrier): Future[DeleteAttachmentResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.deleteAttachment(request)
    } else {
      rdsCandeProxyConnector.deleteAttachment(request)
    }
  }

  def getApplicationForSubmission(applicationId: Long)(implicit hc: HeaderCarrier): Future[GetApplicationForSubmissionResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getApplicationForSubmission(applicationId)
    } else {
      rdsCandeProxyConnector.getApplicationForSubmission(applicationId)
    }
  }

  def updateApplicationVersion(request: UpdateApplicationVersionRequest)(implicit hc: HeaderCarrier): Future[UpdateApplicationVersionResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.updateApplicationVersion(request)
    } else {
      rdsCandeProxyConnector.updateApplicationVersion(request)
    }
  }

  def getApplicationCounts(applicationId: Long)(implicit hc: HeaderCarrier): Future[ApplicationCountsResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getApplicationCounts(applicationId)
    } else {
      rdsCandeProxyConnector.getApplicationCounts(applicationId)
    }
  }

  def getSubmissionDateTime(applicationId: Long)(implicit hc: HeaderCarrier): Future[SubmissionDateResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getSubmissionDateTime(applicationId)
    } else {
      rdsCandeProxyConnector.getSubmissionDateTime(applicationId)
    }
  }

  def updateSubmissionSuccess(request: UpdateSubmissionSuccessRequest)(implicit hc: HeaderCarrier): Future[UpdateSubmissionSuccessResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.updateSubmissionSuccess(request)
    } else {
      rdsCandeProxyConnector.updateSubmissionSuccess(request)
    }
  }

  def getApplicationHeader(applicationId: Long)(implicit hc: HeaderCarrier): Future[GetApplicationHeaderResponse] = {
    if (candeStubbed) {
      euVatStubsConnector.getApplicationHeader(applicationId)
    } else {
      rdsCandeProxyConnector.getApplicationHeader(applicationId)
    }
  }
}
