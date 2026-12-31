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

package uk.gov.hmrc.euvatrefunds.connectors

import play.api.libs.json.Json
import play.api.libs.ws.JsonBodyWritables.writeableOf_JsValue
import play.api.http.Status.OK
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.models.requests.*
import uk.gov.hmrc.euvatrefunds.models.responses.*
import uk.gov.hmrc.http.{HeaderCarrier, HttpResponse, StringContextOps, UpstreamErrorResponse}
import uk.gov.hmrc.http.HttpReads.Implicits.*
import uk.gov.hmrc.http.client.HttpClientV2

import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

@Singleton
class EuVatStubsConnector @Inject() (
  appConfig: AppConfig,
  http: HttpClientV2
)(implicit ec: ExecutionContext):

  private val baseUrl: String = appConfig.baseUrl("euvat-stubs") + "/euvat-stubs"

  def getClientList(credentialId: String, agentId: String)(implicit hc: HeaderCarrier): Future[String] =
    http
      .get(url"$baseUrl/EUVAT/$credentialId/$agentId/clientlist")
      .execute[HttpResponse]
      .map { response =>
        if response.status == OK then response.body
        else throw UpstreamErrorResponse("Client download initiation failed", response.status)
      }

  def getTraderKnownFacts(vrn: String)(implicit hc: HeaderCarrier): Future[TraderKnownFactsResponse] =
    http
      .get(url"$baseUrl/traders/get-known-facts/$vrn")
      .execute[TraderKnownFactsResponse]

  def getClientListDownloadStatus(
    credentialId: String,
    serviceName: String,
    gracePeriod: Int = 14400
  )(implicit hc: HeaderCarrier): Future[ClientListDownloadStatusResponse] =
    http
      .get(
        url"$baseUrl/client-list-status?credentialId=$credentialId&serviceName=$serviceName&gracePeriod=$gracePeriod"
      )
      .execute[ClientListDownloadStatusResponse]

  def getLatestApplications(request: LatestApplicationRequest)(implicit hc: HeaderCarrier): Future[LatestApplicationResponse] =
    http
      .post(url"$baseUrl/get-latest-application")
      .withBody(Json.toJson(request))
      .execute[LatestApplicationResponse]

  def createApplication(request: ApplicationRequest, vrn: String)(implicit hc: HeaderCarrier): Future[ApplicationResponse] =
    http
      .post(url"$baseUrl/create-application/$vrn")
      .withBody(Json.toJson(request))
      .execute[ApplicationResponse]

  def updateApplicationDetails(request: UpdateApplicationDetailsRequest)(implicit hc: HeaderCarrier): Future[UpdateApplicationDetailsResponse] =
    http
      .put(url"$baseUrl/update-application-details")
      .withBody(Json.toJson(request))
      .execute[UpdateApplicationDetailsResponse]

  def addPurchase(request: AddPurchaseRequest)(implicit hc: HeaderCarrier): Future[AddPurchaseResponse] =
    http
      .post(url"$baseUrl/add-purchase")
      .withBody(Json.toJson(request))
      .execute[AddPurchaseResponse]

  def addImport(request: AddImportRequest)(implicit hc: HeaderCarrier): Future[AddImportResponse] =
    http
      .post(url"$baseUrl/add-import")
      .withBody(Json.toJson(request))
      .execute[AddImportResponse]

  def addAttachment(
    request: AddAttachmentRequest
  )(implicit hc: HeaderCarrier): Future[AddAttachmentResponse] =
    http
      .post(url"$baseUrl/add-attachment")
      .withBody(Json.toJson(request))
      .execute[AddAttachmentResponse]

  def getPurchaseDetails(request: GetPurchaseDetailsRequest)(implicit hc: HeaderCarrier): Future[GetPurchaseDetailsResponse] =
    http
      .post(url"$baseUrl/get-purchase-details")
      .withBody(Json.toJson(request))
      .execute[GetPurchaseDetailsResponse]

  def getImportDetails(applicationId: Long, itemNumber: Int)(implicit hc: HeaderCarrier): Future[GetImportDetailsResponse] =
    http
      .get(url"$baseUrl/get-import-details/$applicationId/$itemNumber")
      .execute[GetImportDetailsResponse]

  def getSupplierTaxIdentifierCount(
    request: SupplierTaxIdentifierCountRequest
  )(implicit hc: HeaderCarrier): Future[SupplierTaxIdentifierCountResponse] =
    http
      .post(url"$baseUrl/get-supplier-taxIdentifier-count")
      .withBody(Json.toJson(request))
      .execute[SupplierTaxIdentifierCountResponse]

  def getSupplierVrnCount(request: SupplierVrnCountRequest)(implicit hc: HeaderCarrier): Future[SupplierVrnCountResponse] =
    http
      .post(url"$baseUrl/get-supplier-vrn-count")
      .withBody(Json.toJson(request))
      .execute[SupplierVrnCountResponse]

  def updateImportDetails(request: UpdateImportDetailsRequest)(implicit hc: HeaderCarrier): Future[UpdateImportDetailsResponse] =
    http
      .put(url"$baseUrl/update-importation-details")
      .withBody(Json.toJson(request))
      .execute[UpdateImportDetailsResponse]

  def updatePurchaseDetails(request: UpdatePurchaseRequest)(implicit hc: HeaderCarrier): Future[UpdatePurchaseResponse] =
    http
      .put(url"$baseUrl/update-purchase-details")
      .withBody(Json.toJson(request))
      .execute[UpdatePurchaseResponse]

  def getPurchaseImportList(request: PurchaseImportListRequest)(implicit hc: HeaderCarrier): Future[PurchaseImportListResponse] =
    http
      .post(url"$baseUrl/get-purchases-and-imports")
      .withBody(Json.toJson(request))
      .execute[PurchaseImportListResponse]

  def getAllAttachments(request: GetAllAttachmentsRequest)(implicit hc: HeaderCarrier): Future[GetAllAttachmentsResponse] =
    http
      .post(url"$baseUrl/get-all-attachments")
      .withBody(Json.toJson(request))
      .execute[GetAllAttachmentsResponse]

  def deleteApplication(
    request: DeleteApplicationRequest
  )(implicit hc: HeaderCarrier): Future[HttpResponse] =
    http
      .delete(url"$baseUrl/delete-application")
      .withBody(Json.toJson(request))
      .execute[HttpResponse]

  def deletePurchase(request: DeletePurchaseRequest)(implicit hc: HeaderCarrier): Future[DeletePurchaseResponse] =
    http
      .delete(url"$baseUrl/delete-purchase")
      .withBody(Json.toJson(request))
      .execute[DeletePurchaseResponse]

  def getSadReferenceCount(request: SadReferenceCountRequest)(implicit hc: HeaderCarrier): Future[SadReferenceCountResponse] =
    http
      .post(url"$baseUrl/get-sad-reference-count")
      .withBody(Json.toJson(request))
      .execute[SadReferenceCountResponse]

  def deleteImport(request: DeleteImportRequest)(implicit hc: HeaderCarrier): Future[DeleteImportResponse] =
    http
      .delete(url"$baseUrl/delete-import")
      .withBody(Json.toJson(request))
      .execute[DeleteImportResponse]

  def getReferenceInformationCount(
    request: ReferenceInfoCountRequest
  )(implicit hc: HeaderCarrier): Future[ReferenceInfoCountResponse] =
    http
      .post(url"$baseUrl/get-reference-information-count")
      .withBody(Json.toJson(request))
      .execute[ReferenceInfoCountResponse]

  def getApplicationDetails(applicationId: Long)(implicit hc: HeaderCarrier): Future[ApplicationDetailsResponse] =
    http
      .get(url"$baseUrl/get-application-details/$applicationId")
      .execute[ApplicationDetailsResponse]

  def getAttachmentDetails(request: GetAttachmentDetailsRequest)(implicit hc: HeaderCarrier): Future[GetAttachmentDetailsResponse] =
    http
      .get(url"$baseUrl/get-attachment-details/${request.applicationId}/${request.attachmentNumber}")
      .execute[GetAttachmentDetailsResponse]

  def getFullAttachmentDetails(request: GetFullAttachmentDetailsRequest)(implicit hc: HeaderCarrier): Future[GetFullAttachmentDetailsResponse] =
    http
      .get(url"$baseUrl/get-full-attachment-details/${request.applicationId}/${request.attachmentNumber}")
      .execute[GetFullAttachmentDetailsResponse]

  def deleteAttachment(request: DeleteAttachmentRequest)(implicit hc: HeaderCarrier): Future[DeleteAttachmentResponse] =
    http
      .delete(url"$baseUrl/delete-attachment")
      .withBody(Json.toJson(request))
      .execute[DeleteAttachmentResponse]

  def getApplicationForSubmission(applicationId: Long)(implicit hc: HeaderCarrier): Future[GetApplicationForSubmissionResponse] =
    http
      .get(url"$baseUrl/get-application-for-submission/$applicationId")
      .execute[GetApplicationForSubmissionResponse]

  def updateApplicationVersion(request: UpdateApplicationVersionRequest)(implicit hc: HeaderCarrier): Future[UpdateApplicationVersionResponse] =
    http
      .post(url"$baseUrl/update-application-version")
      .withBody(Json.toJson(request))
      .execute[UpdateApplicationVersionResponse]

  def getApplicationCounts(applicationId: Long)(implicit hc: HeaderCarrier): Future[ApplicationCountsResponse] =
    http
      .get(url"$baseUrl/get-application-counts/$applicationId")
      .execute[ApplicationCountsResponse]

  def getSubmissionDateTime(applicationId: Long)(implicit hc: HeaderCarrier): Future[SubmissionDateResponse] =
    http
      .get(url"$baseUrl/get-submission-datetime/$applicationId")
      .execute[SubmissionDateResponse]

  def updateSubmissionSuccess(request: UpdateSubmissionSuccessRequest)(implicit hc: HeaderCarrier): Future[UpdateSubmissionSuccessResponse] =
    http
      .put(url"$baseUrl/update-success-response")
      .withBody(Json.toJson(request))
      .execute[UpdateSubmissionSuccessResponse]

  def getApplicationHeader(applicationId: Long)(implicit hc: HeaderCarrier): Future[GetApplicationHeaderResponse] =
    http
      .get(url"$baseUrl/get-application-header/$applicationId")
      .execute[GetApplicationHeaderResponse]

  def hasClient(credentialId: String, vrn: String)(implicit hc: HeaderCarrier): Future[HasClientResponse] =
    http
      .get(url"$baseUrl/agents/has-client?credentialId=$credentialId&vrn=$vrn")
      .execute[HasClientResponse]
