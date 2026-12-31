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

import com.github.tomakehurst.wiremock.client.WireMock.*
import com.typesafe.config.ConfigFactory
import org.scalatest.concurrent.{IntegrationPatience, ScalaFutures}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.Configuration
import play.api.libs.json.Json
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.models.Attachment
import uk.gov.hmrc.euvatrefunds.models.requests.*
import uk.gov.hmrc.euvatrefunds.models.responses.*
import uk.gov.hmrc.http.test.{HttpClientV2Support, WireMockSupport}
import uk.gov.hmrc.http.{HeaderCarrier, UpstreamErrorResponse}

import java.time.LocalDateTime
import scala.concurrent.ExecutionContext.Implicits.global

class RdsCandeProxyConnectorSpec
    extends AnyWordSpec
    with Matchers
    with ScalaFutures
    with IntegrationPatience
    with WireMockSupport
    with HttpClientV2Support {

  private given HeaderCarrier = HeaderCarrier()

  private lazy val configuration: Configuration =
    Configuration(
      ConfigFactory.parseString(
        s"""
           |appName = euvat-refunds
           |microservice.services.rds-cande-proxy.host = "$wireMockHost"
           |microservice.services.rds-cande-proxy.protocol = "http"
           |microservice.services.rds-cande-proxy.port = $wireMockPort
           |""".stripMargin
      )
    )

  private lazy val appConfig: AppConfig = new AppConfig(configuration)
  private lazy val connector: RdsCandeProxyConnector = new RdsCandeProxyConnector(appConfig, httpClientV2)

  "RdsCandeProxyConnector.createApplication" should {
    val appRequest: ApplicationRequest = ApplicationRequest(
      refundingCountryCode          = Some("FR"),
      periodStartDate               = Some(LocalDateTime.of(2025, 1, 1, 0, 0, 0)),
      periodEndDate                 = Some(LocalDateTime.of(2025, 3, 31, 23, 59, 59)),
      applicantEmailAddress         = Some("test@email.com"),
      applicantTelephoneNumber      = Some("0123456789"),
      applicationLanguage           = Some("EN"),
      businessActivityCode1         = Some("7090"),
      businessActivityCode2         = Some("8903"),
      businessActivityCode3         = None,
      representativeId              = None,
      representativeCountryCode     = None,
      representativeEmailAddress    = None,
      representativeIdType          = None,
      representativeTelephoneNumber = None,
      bankAccountOwnerName          = None,
      bankAccountOwnerType          = None,
      iBanCode                      = None,
      bicCode                       = None,
      bankAccountCurrencyCode       = None
    )

    val expectedResponse: ApplicationResponse = ApplicationResponse(
      applicationId     = 123456789,
      applicationNumber = "GB123456789",
      updateSeqNumber   = 123
    )
    "return successful after the refund application is created when rds-cande-proxy returns 200" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/create-application"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(expectedResponse).toString))
      )
      connector.createApplication(appRequest).futureValue shouldBe expectedResponse
    }

    "return error when rds-cande-proxy returns 404" in {
      stubFor(
        post(urlEqualTo("/invalid-application"))
          .willReturn(aResponse().withStatus(404))
      )
      connector.createApplication(appRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getLatestApplications" should {
    val sampleLatestApplicationResponse = LatestApplicationResponse(
      applications     = List.empty,
      totalApplication = 0
    )

    val sampleLatestApplicationRequest = LatestApplicationRequest(
      applicantVatRegNumber = "123456789",
      refundingCountry      = Some("LV"),
      startDate             = Some(LocalDateTime.of(2025, 2, 1, 0, 0)),
      endDate               = Some(LocalDateTime.of(2025, 5, 31, 0, 0)),
      representativeId      = Some("rep123"),
      maxNumber             = 10,
      orderBy               = None,
      sortOrder             = None,
      startAt               = None
    )

    "return latest applications when rds-cande-proxy returns 200" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-latest-application"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(sampleLatestApplicationResponse).toString))
      )
      connector.getLatestApplications(sampleLatestApplicationRequest).futureValue shouldBe sampleLatestApplicationResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-latest-application"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getLatestApplications(sampleLatestApplicationRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.addPurchase" should {
    val purchaseResponse = AddPurchaseResponse(itemNumber = 4, updateSequenceNumber = 1)

    val purchaseRequest = AddPurchaseRequest(
      applicationId               = 123456,
      goodsDescriptionCategory    = "1",
      goodsDescriptionText        = Some("Fuel"),
      goodsDescriptionSubCategory = None,
      simplifiedInvoiceIndicator  = None,
      supplierName                = None,
      supplierAddress1            = None,
      supplierAddress2            = None,
      supplierAddress3            = None,
      supplierVatRegNumber        = None,
      supplierTaxIdentifier       = None,
      invoiceDate                 = None,
      invoiceNumber               = None,
      currencyCode                = None,
      taxableAmount               = None,
      vatAmount                   = None,
      deductibleVatAmount         = None,
      updateSequenceNumber        = 1
    )

    "return purchase Response when rds-cande-proxy returns 200" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/add-purchase"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(purchaseResponse).toString))
      )

      connector.addPurchase(purchaseRequest).futureValue shouldBe purchaseResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/add-purchase"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.addPurchase(purchaseRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.addImport" should {
    val req = AddImportRequest(
      applicationId            = 123456,
      goodsDescriptionCategory = "1",
      updateSequenceNumber     = 1
    )

    val resp = AddImportResponse(itemNumber = 1, updateSequenceNumber = 1)

    "return response when rds-cande-proxy returns 200" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/add-import"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(resp).toString))
      )

      connector.addImport(req).futureValue shouldBe resp
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/add-import"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.addImport(req).failed.futureValue shouldBe a[Exception]
    }
  }

  "RdsCandeProxyConnector.getPurchaseDetails" should {
    val detailsRequest = GetPurchaseDetailsRequest(applicationId = 123456, itemNumber = 4)

    val detailsResponse = GetPurchaseDetailsResponse(
      goodsDescriptionCategory    = "1",
      goodsDescriptionSubCategory = Some("1.1"),
      goodsDescriptionText        = Some("Fuel"),
      simplifiedInvoiceIndicator  = None,
      supplierName                = Some("Supplier Ltd"),
      supplierAddressLine1        = Some("1 High Street"),
      supplierAddressLine2        = None,
      supplierAddressLine3        = None,
      supplierVatNumber           = Some("LV40003567907"),
      supplierTaxIdentifier       = None,
      invoiceDate                 = Some(LocalDateTime.of(2025, 3, 15, 0, 0)),
      invoiceNumber               = Some("INV-001"),
      currencyCode                = Some("EUR"),
      taxableAmount               = Some(BigDecimal("100.50")),
      vatAmount                   = Some(BigDecimal("21.10")),
      deductibleVatAmount         = Some(BigDecimal("21.10")),
      updateSequenceNumber        = 7
    )

    "return the purchase details when rds-cande-proxy returns 200" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-purchase-details"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(detailsResponse).toString))
      )

      connector.getPurchaseDetails(detailsRequest).futureValue shouldBe detailsResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-purchase-details"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getPurchaseDetails(detailsRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.deletePurchase" should {
    val deleteRequest = DeletePurchaseRequest(applicationId = 123456, itemNumber = 4, updateSequenceNumber = 7)

    val deleteResponse = DeletePurchaseResponse(updateSequenceNumber = 8)

    "return the new update sequence number when rds-cande-proxy returns 200" in {
      stubFor(
        delete(urlEqualTo("/rds-cande-proxy/euvat/delete-purchase"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(deleteResponse).toString))
      )

      connector.deletePurchase(deleteRequest).futureValue shouldBe deleteResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        delete(urlEqualTo("/rds-cande-proxy/euvat/delete-purchase"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.deletePurchase(deleteRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getSupplierTaxIdentifierCount" should {
    val sampleRequest = SupplierTaxIdentifierCountRequest(
      applicationId = 1,
      itemNumber    = 1,
      taxIdentifier = "TID123",
      invoiceNumber = "INV-1"
    )
    val sampleResponse = SupplierTaxIdentifierCountResponse(duplicateCount = 3)

    "return duplicate count when rds-cande-proxy returns 200" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-supplier-taxIdentifier-count"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(sampleResponse).toString))
      )
      connector.getSupplierTaxIdentifierCount(sampleRequest).futureValue shouldBe sampleResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-supplier-taxIdentifier-count"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getSupplierTaxIdentifierCount(sampleRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getSupplierVrnCount" should {
    val sampleRequest = SupplierVrnCountRequest(
      applicationId = 133,
      itemNumber    = 4,
      vatNumber     = "500000881",
      invoiceNumber = "a444"
    )
    val sampleResponse = SupplierVrnCountResponse(duplicateCount = 1)

    "return the supplier VRN count when rds-cande-proxy returns 200" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-supplier-vrn-count"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(sampleResponse).toString))
      )
      connector.getSupplierVrnCount(sampleRequest).futureValue shouldBe sampleResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-supplier-vrn-count"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getSupplierVrnCount(sampleRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.updatePurchaseDetails" should {
    val updateResponse = UpdatePurchaseResponse(updateSequenceNumber = 3)

    val updateRequest = UpdatePurchaseRequest(
      applicationId               = 123456,
      itemNumber                  = 1,
      goodsDescriptionCategory    = "1",
      goodsDescriptionSubCategory = None,
      goodsDescriptionText        = Some("Fuel"),
      simplifiedInvoiceIndicator  = None,
      supplierName                = None,
      supplierAddress1            = None,
      supplierAddress2            = None,
      supplierAddress3            = None,
      supplierVatRegNumber        = None,
      supplierTaxIdentifier       = None,
      invoiceDate                 = None,
      invoiceNumber               = None,
      currencyCode                = None,
      taxableAmount               = None,
      vatAmount                   = None,
      deductibleVatAmount         = None,
      updateSequenceNumber        = 1
    )

    "return update response when rds-cande-proxy returns 200" in {
      stubFor(
        put(urlEqualTo("/rds-cande-proxy/euvat/update-purchase-details"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(updateResponse).toString))
      )

      connector.updatePurchaseDetails(updateRequest).futureValue shouldBe updateResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        put(urlEqualTo("/rds-cande-proxy/euvat/update-purchase-details"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.updatePurchaseDetails(updateRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.updateApplicationDetails" should {
    val updateResponse = UpdateApplicationDetailsResponse(updateSequenceNumber = 32)

    val updateRequest = UpdateApplicationDetailsRequest(
      applicationId              = 133,
      applicationLanguage        = "en",
      refundingCountry           = "LV",
      periodStartDate            = LocalDateTime.of(2011, 6, 1, 0, 0),
      periodEndDate              = LocalDateTime.of(2011, 10, 31, 23, 59, 59),
      applicantEmailAddress      = "test@hotmail.com",
      applicantPhoneNumber       = None,
      representativeCountry      = None,
      representativeEmailAddress = None,
      representativePhoneNumber  = None,
      bankAccountOwnerName       = None,
      bankAccountOwnerType       = None,
      ibanCode                   = None,
      bicCode                    = None,
      bankAccountCurrencyCode    = None,
      businessActivityCode2      = None,
      businessActivityCode3      = None,
      cipherText                 = None,
      encryptionStatus           = None,
      updateSequenceNumber       = 30
    )

    "return update response when rds-cande-proxy returns 200" in {
      stubFor(
        put(urlEqualTo("/rds-cande-proxy/euvat/update-application-details"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(updateResponse).toString))
      )

      connector.updateApplicationDetails(updateRequest).futureValue shouldBe updateResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        put(urlEqualTo("/rds-cande-proxy/euvat/update-application-details"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.updateApplicationDetails(updateRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getImportDetails" should {
    val detailsResponse = GetImportDetailsResponse(
      applicationId               = 123456L,
      itemNumber                  = 4,
      issuingDate                 = Some(LocalDateTime.of(2025, 3, 15, 0, 0)),
      supplierName                = Some("Supplier Ltd"),
      supplierAddressLine1        = Some("1 High Street"),
      supplierAddressLine2        = Some("Riga"),
      supplierAddressLine3        = None,
      supplierCountryCode         = Some("LV"),
      goodsDescriptionCategory    = "1",
      currencyCode                = Some("EUR"),
      taxableAmount               = Some(BigDecimal("100.50")),
      vatAmount                   = Some(BigDecimal("21.10")),
      deductibleVatAmount         = Some(BigDecimal("21.10")),
      hasSadReferenceNumber       = Some("false"),
      sadReferenceNumber          = Some("SAD-123"),
      referenceInformation        = Some("Ref Info"),
      goodsDescriptionText        = Some("Fuel"),
      goodsDescriptionSubCategory = Some("1.1"),
      updateSequenceNumber        = 42,
      periodStartDate             = LocalDateTime.of(2025, 1, 1, 0, 0)
    )

    "return the import details when rds-cande-proxy returns 200" in {
      stubFor(
        get(urlEqualTo(s"/rds-cande-proxy/euvat/get-import-details/${detailsResponse.applicationId}/${detailsResponse.itemNumber}"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(detailsResponse).toString))
      )

      connector.getImportDetails(detailsResponse.applicationId, detailsResponse.itemNumber).futureValue shouldBe detailsResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        get(urlEqualTo(s"/rds-cande-proxy/euvat/get-import-details/123456/4"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getImportDetails(123456L, 4).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getSadReferenceCount" should {
    val sampleRequest = SadReferenceCountRequest(
      applicationId      = 133,
      itemNumber         = 4,
      sadReferenceNumber = "500000881"
    )
    val sampleResponse = SadReferenceCountResponse(duplicateCount = 1)

    "return the SAD reference count when rds-cande-proxy returns 200" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-sad-reference-count"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(sampleResponse).toString))
      )
      connector.getSadReferenceCount(sampleRequest).futureValue shouldBe sampleResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-sad-reference-count"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getSadReferenceCount(sampleRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.updateImportDetails" should {
    val updateResponse = UpdateImportDetailsResponse(updateSequenceNumber = 2)

    val updateRequest = UpdateImportDetailsRequest(
      applicationId               = 404,
      itemNumber                  = 4,
      goodsDescriptionCategory    = "10",
      goodsDescriptionSubCategory = Some("10.4.1"),
      goodsDescriptionText        = Some("office stationery and consumables"),
      hasSadReferenceNumber       = Some("true"),
      sadReferenceNumber          = Some("SAD123456789"),
      referenceInformation        = Some("Import declaration reference"),
      supplierName                = Some("Finnish International"),
      supplierAddressLine1        = Some("356 High Street"),
      supplierAddressLine2        = Some("Rochdale"),
      supplierAddressLine3        = Some("England"),
      supplierCountryCode         = Some("GB"),
      issuingDate                 = Some(LocalDateTime.of(2026, 5, 14, 0, 0)),
      currencyCode                = Some("EUR"),
      taxableAmount               = Some(BigDecimal(1000)),
      vatAmount                   = Some(BigDecimal(99)),
      deductibleVatAmount         = Some(BigDecimal(40)),
      updateSequenceNumber        = 1
    )

    "return update response when rds-cande-proxy returns 200" in {
      stubFor(
        put(urlEqualTo("/rds-cande-proxy/euvat/update-importation-details"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(updateResponse).toString))
      )

      connector.updateImportDetails(updateRequest).futureValue shouldBe updateResponse
    }

    "send the request as JSON in the body" in {
      stubFor(
        put(urlEqualTo("/rds-cande-proxy/euvat/update-importation-details"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(updateResponse).toString))
      )

      connector.updateImportDetails(updateRequest).futureValue

      verify(
        putRequestedFor(urlEqualTo("/rds-cande-proxy/euvat/update-importation-details"))
          .withRequestBody(equalToJson(Json.toJson(updateRequest).toString))
      )
    }

    "return error when rds-cande-proxy returns 400" in {
      stubFor(
        put(urlEqualTo("/rds-cande-proxy/euvat/update-importation-details"))
          .willReturn(aResponse().withStatus(400))
      )

      connector.updateImportDetails(updateRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        put(urlEqualTo("/rds-cande-proxy/euvat/update-importation-details"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.updateImportDetails(updateRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.deleteImport" should {
    val deleteRequest = DeleteImportRequest(
      applicationId        = 123456L,
      itemNumber           = 1,
      updateSequenceNumber = 1
    )

    val deleteResponse = DeleteImportResponse(updateSequenceNumber = 1)

    "return the response when rds-cande-proxy returns 200" in {
      stubFor(
        delete(urlEqualTo("/rds-cande-proxy/euvat/delete-import"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(deleteResponse).toString))
      )

      connector.deleteImport(deleteRequest).futureValue shouldBe deleteResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        delete(urlEqualTo("/rds-cande-proxy/euvat/delete-import"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.deleteImport(deleteRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getReferenceInformationCount" should {
    val url = "/rds-cande-proxy/euvat/get-reference-information-count"
    val request = ReferenceInfoCountRequest(applicationId = 123, itemNumber = 2)

    "return the reference information count when the rds-cande-proxy returns 200" in {
      val proxyResponse = ReferenceInfoCountResponse(1)

      stubFor(
        post(urlEqualTo(url))
          .withRequestBody(equalToJson(Json.prettyPrint(Json.toJson(request))))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(proxyResponse).toString))
      )

      connector.getReferenceInformationCount(request).futureValue shouldBe proxyResponse
    }

    "return error when the rds-cande-proxy returns 500" in {
      stubFor(
        post(urlEqualTo(url))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getReferenceInformationCount(request).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getApplicationDetails" should {
    val response = Json
      .parse("""{"applicationDetails":[{"applicationId":133,"updateSeqNumber":1}]}""")
      .as[ApplicationDetailsResponse]

    "return the application details when rds-cande-proxy returns 200" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-application-details/133"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.getApplicationDetails(133L).futureValue shouldBe response
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-application-details/133"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getApplicationDetails(133L).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getAttachmentDetails" should {
    val request = GetAttachmentDetailsRequest(
      applicationId    = 123456,
      attachmentNumber = 4
    )

    val detailsResponse = GetAttachmentDetailsResponse(
      attachmentNumber     = 11,
      fileName             = Some("test.pdf"),
      fileType             = Some("pdf"),
      fileDescription      = Some("pdf file attached"),
      fileSize             = Some(42),
      updateSequenceNumber = 10
    )

    "return the attachment details when rds-cande-proxy returns 200" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-attachment-details/123456/4"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(detailsResponse).toString))
      )

      connector.getAttachmentDetails(request).futureValue shouldBe detailsResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-attachment-details/123456/4"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getAttachmentDetails(request).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getAllAttachments" should {
    val request = GetAllAttachmentsRequest(applicationId = 123456)

    val attachmentsResponse = GetAllAttachmentsResponse(
      attachments      = List(Attachment(1, Some("hotel-invoice.pdf"), Some("pdf"), Some("Hotel invoice"), Some(1825))),
      totalAttachments = 1
    )

    "return the attachments when rds-cande-proxy returns 200" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-all-attachments"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(attachmentsResponse).toString))
      )

      connector.getAllAttachments(request).futureValue shouldBe attachmentsResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        post(urlEqualTo("/rds-cande-proxy/euvat/get-all-attachments"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getAllAttachments(request).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getFullAttachmentDetails" should {
    val request = GetFullAttachmentDetailsRequest(
      applicationId    = 123456L,
      attachmentNumber = 4
    )

    val fullDetailsResponse = GetFullAttachmentDetailsResponse(
      attachmentNumber     = 11,
      fileName             = Some("test.pdf"),
      fileType             = Some("pdf"),
      fileDescription      = Some("pdf file attached"),
      fileSize             = Some(42),
      fileContent          = Some("dGVzdCBmaWxlIGNvbnRlbnQ="),
      updateSequenceNumber = 10
    )

    "return the full attachment details when cande-proxy returns 200" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-full-attachment-details/123456/4"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(fullDetailsResponse).toString))
      )
      connector.getFullAttachmentDetails(request).futureValue shouldBe fullDetailsResponse
    }

    "return error when cande-proxy returns 500" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-full-attachment-details/123456/4"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getFullAttachmentDetails(request).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.deleteAttachment" should {
    val deleteRequest = DeleteAttachmentRequest(applicationId = 123456, attachmentNumber = 4, updateSequenceNumber = 7)

    val deleteResponse = DeleteAttachmentResponse(updateSequenceNumber = 8)

    "return the new update sequence number when rds-cande-proxy returns 200" in {
      stubFor(
        delete(urlEqualTo("/rds-cande-proxy/euvat/delete-attachment"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(deleteResponse).toString))
      )

      connector.deleteAttachment(deleteRequest).futureValue shouldBe deleteResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        delete(urlEqualTo("/rds-cande-proxy/euvat/delete-attachment"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.deleteAttachment(deleteRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getApplicationForSubmission" should {
    val response = Json
      .parse(
        """{"applicationDetails":[{"applicationId":133,"updateSeqNumber":1}],"importationDetails":[{"itemNumber":1}],"purchaseDetails":[{"itemNumber":2}],"attachmentDetails":[{"attachmentNumber":1,"fileContent":"dGVzdA=="}]}"""
      )
      .as[GetApplicationForSubmissionResponse]

    "return the application for submission when rds-cande-proxy returns 200" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-application-for-submission/133"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.getApplicationForSubmission(133L).futureValue shouldBe response
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-application-for-submission/133"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getApplicationForSubmission(133L).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }

    "return error when rds-cande-proxy returns 400" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-application-for-submission/133"))
          .willReturn(aResponse().withStatus(400))
      )

      connector.getApplicationForSubmission(133L).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getApplicationCounts" should {
    val response = ApplicationCountsResponse(purchaseCount = 2, importCount = 3, attachmentCount = 4)

    "return the counts without sending a request body" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-application-counts/133"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.getApplicationCounts(133L).futureValue shouldBe response
    }
  }

  "RdsCandeProxyConnector.getSubmissionDateTime" should {
    val response = SubmissionDateResponse("2025-01-31")

    "return the submission date when rds-cande-proxy returns 200" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-submission-datetime/133"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.getSubmissionDateTime(133L).futureValue shouldBe response
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-submission-datetime/133"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getSubmissionDateTime(133L).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.updateSubmissionSuccess" should {
    val request = UpdateSubmissionSuccessRequest(
      applicationId        = 2L,
      applicationStatus    = "D",
      submitterId          = "na",
      submitterType        = "na",
      updateSequenceNumber = 3
    )
    val response = UpdateSubmissionSuccessResponse(4)

    "put the update submission status to the rds-cande-proxy" in {
      stubFor(
        put(urlEqualTo("/rds-cande-proxy/euvat/update-success-response"))
          .withRequestBody(equalToJson(Json.toJson(request).toString))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.updateSubmissionSuccess(request).futureValue shouldBe response
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        put(urlEqualTo("/rds-cande-proxy/euvat/update-success-response"))
          .withRequestBody(equalToJson(Json.toJson(request).toString))
          .willReturn(aResponse().withStatus(500))
      )

      connector.updateSubmissionSuccess(request).failed.futureValue shouldBe an[UpstreamErrorResponse]
    }
  }

  "RdsCandeProxyConnector.getApplicationHeader" should {
    val response: GetApplicationHeaderResponse = GetApplicationHeaderResponse(
      ApplicationHeader(
        applicationId        = 133L,
        applicationNumber    = Some("XI0000000000815664"),
        refundingCountryCode = Some("BG"),
        periodStartDate      = Some(LocalDateTime.of(2026, 1, 1, 0, 0)),
        periodEndDate        = Some(LocalDateTime.of(2026, 12, 1, 0, 0)),
        applicationStatus    = Some("D"),
        applicationVersion   = Some(LocalDateTime.of(2026, 12, 1, 0, 0)),
        submissionStatus     = Some("S"),
        updateSequenceNumber = Some(32)
      )
    )

    "return the application header when rds-cande-proxy returns 200" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-application-header/133"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.getApplicationHeader(133L).futureValue shouldBe response
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        get(urlEqualTo("/rds-cande-proxy/euvat/get-application-header/133"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getApplicationHeader(133L).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

}
