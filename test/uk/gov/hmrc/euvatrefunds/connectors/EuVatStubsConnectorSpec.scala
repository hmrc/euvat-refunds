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

class EuVatStubsConnectorSpec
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
           |microservice.services.euvat-stubs.host = "$wireMockHost"
           |microservice.services.euvat-stubs.protocol = "http"
           |microservice.services.euvat-stubs.port = $wireMockPort
           |""".stripMargin
      )
    )

  private lazy val appConfig: AppConfig = new AppConfig(configuration)

  private lazy val connector: EuVatStubsConnector = new EuVatStubsConnector(appConfig, httpClientV2)

  private val sampleLatestApplicationResponse = LatestApplicationResponse(
    applications     = List.empty,
    totalApplication = 0
  )

  private val sampleLatestApplicationRequest = LatestApplicationRequest(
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

  "EuVatStubsConnector.getAgentClientList" should {
    val path = "/euvat-stubs/agent/client-list?start=10&count=5"

    "forward pagination and return the stub response" in {
      val response = AgentClientList(List(AgentClient(Some("Client"), "001234567", None)), 21)
      stubFor(get(urlEqualTo(path)).willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString)))

      connector.getAgentClientList(10, 5).futureValue shouldBe response
      verify(getRequestedFor(urlEqualTo(path)))
    }

    "propagate upstream errors" in {
      stubFor(get(urlEqualTo(path)).willReturn(aResponse().withStatus(500)))

      connector.getAgentClientList(10, 5).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getTraderKnownFacts" should {
    val sampleFacts = TraderKnownFactsResponse(
      vatRegNumber           = 123456789,
      traderName             = Some("ABC GmbH"),
      postCode               = Some("AB12 3CD"),
      tradeClass             = Some("8765"),
      missingTraderIndicator = Some("N")
    )

    "return the trader known facts when euvat-stubs returns 200" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/traders/get-known-facts/123456789"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(sampleFacts).toString))
      )
      connector.getTraderKnownFacts("123456789").futureValue shouldBe sampleFacts
    }

    "return error when euvat-stubs returns 404" in {
      stubFor(
        get(urlEqualTo("/traders/999999999"))
          .willReturn(aResponse().withStatus(404))
      )
      connector.getTraderKnownFacts("123456789").failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getLatestApplications" should {
    "return latest applications when euvat-stubs returns 200" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-latest-application"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(sampleLatestApplicationResponse).toString))
      )
      connector.getLatestApplications(sampleLatestApplicationRequest).futureValue shouldBe sampleLatestApplicationResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-latest-application"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getLatestApplications(sampleLatestApplicationRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.createApplication" should {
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
    val response = ApplicationResponse(
      applicationId     = 123456789,
      applicationNumber = "GB123456789",
      updateSeqNumber   = 123
    )

    "return 200 as successful saved application when euvat-stubs returns 200" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/create-application/3333333"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )
      connector.createApplication(appRequest, "3333333").futureValue shouldBe response
    }

    "return error when euvat-stubs returns 404" in {
      stubFor(
        post(urlEqualTo("/application"))
          .willReturn(aResponse().withStatus(404))
      )
      connector.createApplication(appRequest, "7777777").failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.addPurchase" should {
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
        post(urlEqualTo("/euvat-stubs/add-purchase"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(purchaseResponse).toString))
      )
      connector.addPurchase(purchaseRequest).futureValue shouldBe purchaseResponse
    }

    "return error when rds-cande-proxy returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/add-purchase"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.addPurchase(purchaseRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.addImport" should {
    val req = AddImportRequest(
      applicationId            = 123456,
      goodsDescriptionCategory = "1",
      updateSequenceNumber     = 1
    )

    val resp = AddImportResponse(itemNumber = 1, updateSequenceNumber = 1)

    "return response when euvat-stubs returns 200" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/add-import"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(resp).toString))
      )

      connector.addImport(req).futureValue shouldBe resp
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/add-import"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.addImport(req).failed.futureValue shouldBe a[Exception]
    }
  }

  "EuVatStubsConnector.getPurchaseDetails" should {
    val detailsRequest = GetPurchaseDetailsRequest(applicationId = 123456, itemNumber = 4)

    val detailsResponse = GetPurchaseDetailsResponse(
      goodsDescriptionCategory    = "1",
      goodsDescriptionSubCategory = None,
      goodsDescriptionText        = Some("Fuel"),
      simplifiedInvoiceIndicator  = None,
      supplierName                = None,
      supplierAddressLine1        = None,
      supplierAddressLine2        = None,
      supplierAddressLine3        = None,
      supplierVatNumber           = None,
      supplierTaxIdentifier       = None,
      invoiceDate                 = None,
      invoiceNumber               = None,
      currencyCode                = None,
      taxableAmount               = None,
      vatAmount                   = None,
      deductibleVatAmount         = None,
      updateSequenceNumber        = 1
    )

    "return the purchase details when euvat-stubs returns 200" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-purchase-details"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(detailsResponse).toString))
      )

      connector.getPurchaseDetails(detailsRequest).futureValue shouldBe detailsResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-purchase-details"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getPurchaseDetails(detailsRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.deletePurchase" should {
    val deleteRequest = DeletePurchaseRequest(applicationId = 123456, itemNumber = 4, updateSequenceNumber = 7)

    val deleteResponse = DeletePurchaseResponse(updateSequenceNumber = 8)

    "return the new update sequence number when euvat-stubs returns 200" in {
      stubFor(
        delete(urlEqualTo("/euvat-stubs/delete-purchase"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(deleteResponse).toString))
      )

      connector.deletePurchase(deleteRequest).futureValue shouldBe deleteResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        delete(urlEqualTo("/euvat-stubs/delete-purchase"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.deletePurchase(deleteRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getSupplierVrnCount" should {
    val sampleRequest = SupplierVrnCountRequest(
      applicationId = 133,
      itemNumber    = 4,
      vatNumber     = "500000881",
      invoiceNumber = "a444"
    )
    val sampleResponse = SupplierVrnCountResponse(duplicateCount = 1)

    "return the supplier VRN count when euvat-stubs returns 200" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-supplier-vrn-count"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(sampleResponse).toString))
      )
      connector.getSupplierVrnCount(sampleRequest).futureValue shouldBe sampleResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-supplier-vrn-count"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getSupplierVrnCount(sampleRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getSupplierTaxIdentifierCount" should {
    val sampleRequest = SupplierTaxIdentifierCountRequest(
      applicationId = 1,
      itemNumber    = 1,
      taxIdentifier = "TID123",
      invoiceNumber = "INV-1"
    )
    val sampleResponse = SupplierTaxIdentifierCountResponse(duplicateCount = 2)

    "return duplicate count when euvat-stubs returns 200" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-supplier-taxIdentifier-count"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(sampleResponse).toString))
      )
      connector.getSupplierTaxIdentifierCount(sampleRequest).futureValue shouldBe sampleResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-supplier-taxIdentifier-count"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getSupplierTaxIdentifierCount(sampleRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.updatePurchaseDetails" should {
    val updateResponse = UpdatePurchaseResponse(updateSequenceNumber = 2)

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

    "return update response when euvat-stubs returns 200" in {
      stubFor(
        put(urlEqualTo("/euvat-stubs/update-purchase-details"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(updateResponse).toString))
      )

      connector.updatePurchaseDetails(updateRequest).futureValue shouldBe updateResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        put(urlEqualTo("/euvat-stubs/update-purchase-details"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.updatePurchaseDetails(updateRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getPurchaseImportList" should {
    val updateResponse = PurchaseImportListResponse(purchaseImportList = Nil, totalItems = 0, totalVatClaims = BigDecimal(0))
    val updateRequest = PurchaseImportListRequest(applicationId = 123456)

    "return update response when euvat-stubs returns 200" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-purchases-and-imports"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(updateResponse).toString))
      )

      connector.getPurchaseImportList(updateRequest).futureValue shouldBe updateResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-purchases-and-imports"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getPurchaseImportList(updateRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.updateApplicationDetails" should {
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

    "return update response when euvat-stubs returns 200" in {
      stubFor(
        put(urlEqualTo("/euvat-stubs/update-application-details"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(updateResponse).toString))
      )

      connector.updateApplicationDetails(updateRequest).futureValue shouldBe updateResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        put(urlEqualTo("/euvat-stubs/update-application-details"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.updateApplicationDetails(updateRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getImportDetails" should {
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

    "return the import details when euvat-stubs returns 200" in {
      stubFor(
        get(urlEqualTo(s"/euvat-stubs/get-import-details/${detailsResponse.applicationId}/${detailsResponse.itemNumber}"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(detailsResponse).toString))
      )
      connector.getImportDetails(detailsResponse.applicationId, detailsResponse.itemNumber).futureValue shouldBe detailsResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        get(urlEqualTo(s"/euvat-stubs/get-import-details/123456/4"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getImportDetails(123456L, 4).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getSadReferenceCount" should {
    val sampleRequest = SadReferenceCountRequest(
      applicationId      = 133,
      itemNumber         = 4,
      sadReferenceNumber = "500000881"
    )
    val sampleResponse = SadReferenceCountResponse(duplicateCount = 1)

    "return the SAD reference count when euvat-stubs returns 200" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-sad-reference-count"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(sampleResponse).toString))
      )
      connector.getSadReferenceCount(sampleRequest).futureValue shouldBe sampleResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-sad-reference-count"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getSadReferenceCount(sampleRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.updateImportDetails" should {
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

    "return update response when euvat-stubs returns 200" in {
      stubFor(
        put(urlEqualTo("/euvat-stubs/update-importation-details"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(updateResponse).toString))
      )

      connector.updateImportDetails(updateRequest).futureValue shouldBe updateResponse
    }

    "send the request as JSON in the body" in {
      stubFor(
        put(urlEqualTo("/euvat-stubs/update-importation-details"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(updateResponse).toString))
      )

      connector.updateImportDetails(updateRequest).futureValue

      verify(
        putRequestedFor(urlEqualTo("/euvat-stubs/update-importation-details"))
          .withRequestBody(equalToJson(Json.toJson(updateRequest).toString))
      )
    }

    "return error when euvat-stubs returns 400" in {
      stubFor(
        put(urlEqualTo("/euvat-stubs/update-importation-details"))
          .willReturn(aResponse().withStatus(400))
      )

      connector.updateImportDetails(updateRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        put(urlEqualTo("/euvat-stubs/update-importation-details"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.updateImportDetails(updateRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.deleteImport" should {
    val deleteRequest = DeleteImportRequest(
      applicationId        = 123456L,
      itemNumber           = 1,
      updateSequenceNumber = 1
    )

    val deleteResponse = DeleteImportResponse(updateSequenceNumber = 1)

    "return the response when euvat-stubs returns 200" in {
      stubFor(
        delete(urlEqualTo("/euvat-stubs/delete-import"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(deleteResponse).toString))
      )

      connector.deleteImport(deleteRequest).futureValue shouldBe deleteResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        delete(urlEqualTo("/euvat-stubs/delete-import"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.deleteImport(deleteRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getReferenceInformationCount" should {
    val url = "/euvat-stubs/get-reference-information-count"
    val request = ReferenceInfoCountRequest(applicationId = 123, itemNumber = 2)

    "return the reference information count when the euvat-stub returns 200" in {
      val proxyResponse = ReferenceInfoCountResponse(1)

      stubFor(
        post(urlEqualTo(url))
          .withRequestBody(equalToJson(Json.prettyPrint(Json.toJson(request))))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(proxyResponse).toString))
      )

      connector.getReferenceInformationCount(request).futureValue shouldBe proxyResponse
    }

    "return error when the euvat-stub returns 500" in {
      stubFor(
        post(urlEqualTo(url))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getReferenceInformationCount(request).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getApplicationDetails" should {
    val response = Json
      .parse("""{"applicationDetails":[{"applicationId":133,"updateSeqNumber":1}]}""")
      .as[ApplicationDetailsResponse]

    "return the application details when euvat-stubs returns 200" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-application-details/133"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.getApplicationDetails(133L).futureValue shouldBe response
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-application-details/133"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getApplicationDetails(133L).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getAttachmentDetails" should {
    val request = GetAttachmentDetailsRequest(
      applicationId    = 123456L,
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

    "return the attachment details when euvat-stubs returns 200" in {
      stubFor(
        get(urlEqualTo(s"/euvat-stubs/get-attachment-details/123456/4"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(detailsResponse).toString))
      )
      connector.getAttachmentDetails(request).futureValue shouldBe detailsResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        get(urlEqualTo(s"/euvat-stubs/get-attachment-details/123456/4"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getAttachmentDetails(request).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getAllAttachments" should {
    val request = GetAllAttachmentsRequest(applicationId = 123456)

    val attachmentsResponse = GetAllAttachmentsResponse(
      attachments      = List(Attachment(1, Some("hotel-invoice.pdf"), Some("pdf"), Some("Hotel invoice"), Some(1825))),
      totalAttachments = 1
    )

    "return the attachments when euvat-stubs returns 200" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-all-attachments"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(attachmentsResponse).toString))
      )

      connector.getAllAttachments(request).futureValue shouldBe attachmentsResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/get-all-attachments"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getAllAttachments(request).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getFullAttachmentDetails" should {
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

    "return the full attachment details when euvat-stubs returns 200" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-full-attachment-details/123456/4"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(fullDetailsResponse).toString))
      )
      connector.getFullAttachmentDetails(request).futureValue shouldBe fullDetailsResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-full-attachment-details/123456/4"))
          .willReturn(aResponse().withStatus(500))
      )
      connector.getFullAttachmentDetails(request).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.deleteAttachment" should {
    val deleteRequest = DeleteAttachmentRequest(applicationId = 123456, attachmentNumber = 4, updateSequenceNumber = 7)

    val deleteResponse = DeleteAttachmentResponse(updateSequenceNumber = 8)

    "return the new update sequence number when euvat-stubs returns 200" in {
      stubFor(
        delete(urlEqualTo("/euvat-stubs/delete-attachment"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(deleteResponse).toString))
      )

      connector.deleteAttachment(deleteRequest).futureValue shouldBe deleteResponse
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        delete(urlEqualTo("/euvat-stubs/delete-attachment"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.deleteAttachment(deleteRequest).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.addAttachment" should {

    val fileContent: Array[Byte] =
      "receipt contents".getBytes(java.nio.charset.StandardCharsets.UTF_8)

    val request = AddAttachmentRequest(
      applicationId        = 123456L,
      fileName             = "receipt.pdf",
      fileType             = "pdf",
      fileDescription      = Some("Purchase receipt"),
      fileSize             = fileContent.length,
      fileContent          = fileContent,
      updateSequenceNumber = 10
    )

    val response = AddAttachmentResponse(
      attachmentNumber     = 4,
      updateSequenceNumber = 11
    )

    "return the add attachment response when euvat-stubs returns 200" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/add-attachment"))
          .willReturn(
            aResponse()
              .withStatus(200)
              .withBody(Json.toJson(response).toString)
          )
      )

      connector.addAttachment(request).futureValue shouldBe response
    }

    "send the attachment request as JSON in the body" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/add-attachment"))
          .willReturn(
            aResponse()
              .withStatus(200)
              .withBody(Json.toJson(response).toString)
          )
      )

      connector.addAttachment(request).futureValue

      verify(
        postRequestedFor(urlEqualTo("/euvat-stubs/add-attachment"))
          .withRequestBody(
            equalToJson(Json.toJson(request).toString)
          )
      )
    }

    "return error when euvat-stubs returns 400" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/add-attachment"))
          .willReturn(
            aResponse().withStatus(400)
          )
      )

      connector
        .addAttachment(request)
        .failed
        .futureValue shouldBe a[UpstreamErrorResponse]
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/add-attachment"))
          .willReturn(
            aResponse().withStatus(500)
          )
      )

      connector
        .addAttachment(request)
        .failed
        .futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getApplicationForSubmission" should {
    val response = Json
      .parse(
        """{"applicationDetails":[{"applicationId":133,"updateSeqNumber":1}],"importationDetails":[{"itemNumber":1}],"purchaseDetails":[{"itemNumber":2}],"attachmentDetails":[{"attachmentNumber":1,"fileContent":"dGVzdA=="}]}"""
      )
      .as[GetApplicationForSubmissionResponse]

    "return the application for submission when euvat-stubs returns 200" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-application-for-submission/133"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.getApplicationForSubmission(133L).futureValue shouldBe response
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-application-for-submission/133"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getApplicationForSubmission(133L).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }

    "return error when euvat-stubs returns 400" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-application-for-submission/133"))
          .willReturn(aResponse().withStatus(400))
      )

      connector.getApplicationForSubmission(133L).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getApplicationCounts" should {
    val response = ApplicationCountsResponse(purchaseCount = 2, importCount = 3, attachmentCount = 4)

    "return the counts without sending a request body" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-application-counts/133"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.getApplicationCounts(133L).futureValue shouldBe response
    }
  }

  "EuVatStubsConnector.getSubmissionDateTime" should {
    val response = SubmissionDateResponse("2025-01-31")

    "return the submission date when euvat-stubs returns 200" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-submission-datetime/133"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.getSubmissionDateTime(133L).futureValue shouldBe response
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-submission-datetime/133"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getSubmissionDateTime(133L).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.updateApplicationVersion" should {
    val request = UpdateApplicationVersionRequest(applicationId = 133L, updateSequenceNumber = 30)
    val response = UpdateApplicationVersionResponse(LocalDateTime.parse("2026-12-03T12:00:00"), 31)

    "post the application version update to euvat-stubs" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/update-application-version"))
          .withRequestBody(equalToJson(Json.toJson(request).toString))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.updateApplicationVersion(request).futureValue shouldBe response
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        post(urlEqualTo("/euvat-stubs/update-application-version"))
          .withRequestBody(equalToJson(Json.toJson(request).toString))
          .willReturn(aResponse().withStatus(500))
      )

      connector.updateApplicationVersion(request).failed.futureValue shouldBe a[UpstreamErrorResponse]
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

    "put the update submission status to euvat-stubs" in {
      stubFor(
        put(urlEqualTo("/euvat-stubs/update-success-response"))
          .withRequestBody(equalToJson(Json.toJson(request).toString))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.updateSubmissionSuccess(request).futureValue shouldBe response
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        put(urlEqualTo("/euvat-stubs/update-success-response"))
          .withRequestBody(equalToJson(Json.toJson(request).toString))
          .willReturn(aResponse().withStatus(500))
      )

      connector.updateSubmissionSuccess(request).failed.futureValue shouldBe an[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getApplicationHeader" should {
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

    "return the application header when euvat-stubs returns 200" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-application-header/133"))
          .willReturn(aResponse().withStatus(200).withBody(Json.toJson(response).toString))
      )

      connector.getApplicationHeader(133L).futureValue shouldBe response
    }

    "return error when euvat-stubs returns 500" in {
      stubFor(
        get(urlEqualTo("/euvat-stubs/get-application-header/133"))
          .willReturn(aResponse().withStatus(500))
      )

      connector.getApplicationHeader(133L).failed.futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

  "EuVatStubsConnector.getClientListDownloadStatus" should {

    val credentialId = "cred-123"
    val serviceName = "EUVAT"
    val gracePeriod = 14400

    "return status -1 when an update is required" in {
      val expectedResponse = ClientListDownloadStatusResponse("-1")

      stubFor(
        get(
          urlEqualTo(
            s"/euvat-stubs/client-list-status?credentialId=$credentialId&serviceName=$serviceName&gracePeriod=$gracePeriod"
          )
        )
          .willReturn(
            aResponse()
              .withStatus(200)
              .withHeader("Content-Type", "application/json")
              .withBody(Json.toJson(expectedResponse).toString)
          )
      )

      connector
        .getClientListDownloadStatus(credentialId, serviceName, gracePeriod)
        .futureValue shouldBe expectedResponse
    }

    "return status 0 when an update is in progress" in {
      val expectedResponse = ClientListDownloadStatusResponse("0")

      stubFor(
        get(urlPathEqualTo("/euvat-stubs/client-list-status"))
          .withQueryParam("credentialId", equalTo(credentialId))
          .withQueryParam("serviceName", equalTo(serviceName))
          .withQueryParam("gracePeriod", equalTo(gracePeriod.toString))
          .willReturn(
            aResponse()
              .withStatus(200)
              .withHeader("Content-Type", "application/json")
              .withBody(Json.toJson(expectedResponse).toString)
          )
      )

      connector
        .getClientListDownloadStatus(credentialId, serviceName, gracePeriod)
        .futureValue shouldBe expectedResponse
    }

    "return status 1 when the last update succeeded" in {
      val expectedResponse = ClientListDownloadStatusResponse("1")

      stubFor(
        get(urlPathEqualTo("/euvat-stubs/client-list-status"))
          .withQueryParam("credentialId", equalTo(credentialId))
          .withQueryParam("serviceName", equalTo(serviceName))
          .withQueryParam("gracePeriod", equalTo(gracePeriod.toString))
          .willReturn(
            aResponse()
              .withStatus(200)
              .withHeader("Content-Type", "application/json")
              .withBody(Json.toJson(expectedResponse).toString)
          )
      )

      connector
        .getClientListDownloadStatus(credentialId, serviceName, gracePeriod)
        .futureValue shouldBe expectedResponse
    }

    "return status 2 when the last update failed" in {
      val expectedResponse = ClientListDownloadStatusResponse("2")

      stubFor(
        get(urlPathEqualTo("/euvat-stubs/client-list-status"))
          .withQueryParam("credentialId", equalTo(credentialId))
          .withQueryParam("serviceName", equalTo(serviceName))
          .withQueryParam("gracePeriod", equalTo(gracePeriod.toString))
          .willReturn(
            aResponse()
              .withStatus(200)
              .withHeader("Content-Type", "application/json")
              .withBody(Json.toJson(expectedResponse).toString)
          )
      )

      connector
        .getClientListDownloadStatus(credentialId, serviceName, gracePeriod)
        .futureValue shouldBe expectedResponse
    }

    "pass a custom grace period to euvat-stubs" in {
      val customGracePeriod = 3600
      val expectedResponse = ClientListDownloadStatusResponse("1")

      stubFor(
        get(urlPathEqualTo("/euvat-stubs/client-list-status"))
          .withQueryParam("credentialId", equalTo(credentialId))
          .withQueryParam("serviceName", equalTo(serviceName))
          .withQueryParam("gracePeriod", equalTo(customGracePeriod.toString))
          .willReturn(
            aResponse()
              .withStatus(200)
              .withHeader("Content-Type", "application/json")
              .withBody(Json.toJson(expectedResponse).toString)
          )
      )

      connector
        .getClientListDownloadStatus(credentialId, serviceName, customGracePeriod)
        .futureValue shouldBe expectedResponse
    }

    "propagate an error when euvat-stubs returns 404" in {
      stubFor(
        get(urlPathEqualTo("/euvat-stubs/client-list-status"))
          .withQueryParam("credentialId", equalTo(credentialId))
          .withQueryParam("serviceName", equalTo(serviceName))
          .withQueryParam("gracePeriod", equalTo(gracePeriod.toString))
          .willReturn(
            aResponse().withStatus(404)
          )
      )

      connector
        .getClientListDownloadStatus(credentialId, serviceName, gracePeriod)
        .failed
        .futureValue shouldBe a[UpstreamErrorResponse]
    }

    "propagate an error when euvat-stubs returns 500" in {
      stubFor(
        get(urlPathEqualTo("/euvat-stubs/client-list-status"))
          .withQueryParam("credentialId", equalTo(credentialId))
          .withQueryParam("serviceName", equalTo(serviceName))
          .withQueryParam("gracePeriod", equalTo(gracePeriod.toString))
          .willReturn(
            aResponse().withStatus(500)
          )
      )

      connector
        .getClientListDownloadStatus(credentialId, serviceName, gracePeriod)
        .failed
        .futureValue shouldBe a[UpstreamErrorResponse]
    }
  }

}
