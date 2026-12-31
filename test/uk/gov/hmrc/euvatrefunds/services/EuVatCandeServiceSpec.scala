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

import com.typesafe.config.ConfigFactory
import org.mockito.ArgumentMatchers.{eq as mockitoEq, *}
import org.mockito.Mockito.*
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.connectors.{EuVatStubsConnector, RdsCandeProxyConnector}
import uk.gov.hmrc.euvatrefunds.models.Attachment
import uk.gov.hmrc.euvatrefunds.models.requests.*
import uk.gov.hmrc.euvatrefunds.models.responses.*
import uk.gov.hmrc.http.HeaderCarrier

import java.time.LocalDateTime
import scala.concurrent.{ExecutionContext, Future}

class EuVatCandeServiceSpec extends AnyWordSpec with Matchers with MockitoSugar with ScalaFutures {

  implicit val ec: ExecutionContext = ExecutionContext.global
  implicit val hc: HeaderCarrier = HeaderCarrier()

  "EuVatCandeService.createApplication" should {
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

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = false
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.createApplication(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      val result = service.createApplication(appRequest, "123456").futureValue

      result shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).createApplication(any())(any())
    }

    "return the response from the stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = true
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.createApplication(any(), any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      val result = service.createApplication(appRequest, "9999999").futureValue

      result shouldBe expectedResponse
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = false
               |""".stripMargin
          )
        )
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.createApplication(any())(any()))
        .thenReturn(Future.failed(failure))

      val result = service.createApplication(appRequest, "6666666")

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.getLatestApplications" should {
    val request = LatestApplicationRequest(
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

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = false
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      val expectedResponse = LatestApplicationResponse(
        applications     = List.empty,
        totalApplication = 0
      )

      when(mockCandeConnector.getLatestApplications(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      val result = service.getLatestApplications(request).futureValue

      result shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).getLatestApplications(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = true
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      val expectedResponse = LatestApplicationResponse(
        applications     = List.empty,
        totalApplication = 0
      )

      when(mockStubsConnector.getLatestApplications(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      val result = service.getLatestApplications(request).futureValue

      result shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).getLatestApplications(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = false
               |""".stripMargin
          )
        )
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getLatestApplications(any())(any()))
        .thenReturn(Future.failed(failure))

      val result = service.getLatestApplications(request)

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.addPurchase" should {
    val request = AddPurchaseRequest(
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
    val expectedResponse = AddPurchaseResponse(itemNumber = 4, updateSequenceNumber = 1)

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.addPurchase(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.addPurchase(request).futureValue shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).addPurchase(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.addPurchase(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.addPurchase(request).futureValue shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).addPurchase(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.addPurchase(any())(any()))
        .thenReturn(Future.failed(failure))

      whenReady(service.addPurchase(request).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.addImport" should {
    val request = AddImportRequest(
      applicationId            = 123456,
      goodsDescriptionCategory = "1",
      updateSequenceNumber     = 1
    )

    val expectedResponse = AddImportResponse(itemNumber = 1, updateSequenceNumber = 1)

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.addImport(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.addImport(request).futureValue shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).addImport(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.addImport(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.addImport(request).futureValue shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).addImport(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.addImport(any())(any()))
        .thenReturn(Future.failed(failure))

      whenReady(service.addImport(request).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.getPurchaseDetails" should {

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

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getPurchaseDetails(any())(any()))
        .thenReturn(Future.successful(detailsResponse))

      service.getPurchaseDetails(detailsRequest).futureValue shouldBe detailsResponse
      verify(mockCandeConnector, times(1)).getPurchaseDetails(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getPurchaseDetails(any())(any()))
        .thenReturn(Future.successful(detailsResponse))

      service.getPurchaseDetails(detailsRequest).futureValue shouldBe detailsResponse
      verify(mockStubsConnector, times(1)).getPurchaseDetails(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getPurchaseDetails(any())(any()))
        .thenReturn(Future.failed(failure))

      whenReady(service.getPurchaseDetails(detailsRequest).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.getImportDetails" should {

    val sampleResponse = GetImportDetailsResponse(
      applicationId               = 123456L,
      itemNumber                  = 4,
      issuingDate                 = Some(LocalDateTime.of(2025, 3, 15, 0, 0)),
      supplierName                = Some("Supplier Ltd"),
      supplierAddressLine1        = Some("1 High Street"),
      supplierAddressLine2        = None,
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

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getImportDetails(any(), any())(any()))
        .thenReturn(Future.successful(sampleResponse))

      val result = service.getImportDetails(123456L, 4).futureValue

      result shouldBe sampleResponse
      verify(mockCandeConnector, times(1)).getImportDetails(any(), any())(any())
    }

    "return the response from the stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getImportDetails(any(), any())(any()))
        .thenReturn(Future.successful(sampleResponse))

      val result = service.getImportDetails(123456L, 4).futureValue

      result shouldBe sampleResponse
      verify(mockStubsConnector, times(1)).getImportDetails(any(), any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getImportDetails(any(), any())(any()))
        .thenReturn(Future.failed(failure))

      val result = service.getImportDetails(123456L, 4)

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.getSupplierTaxIdentifierCount" should {
    val sampleRequest = SupplierTaxIdentifierCountRequest(
      applicationId = 10,
      itemNumber    = 2,
      taxIdentifier = "TID-99",
      invoiceNumber = "INV-99"
    )
    val sampleResponse = SupplierTaxIdentifierCountResponse(duplicateCount = 5)

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = false
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getSupplierTaxIdentifierCount(any())(any()))
        .thenReturn(Future.successful(sampleResponse))

      val result = service.getSupplierTaxIdentifierCount(sampleRequest).futureValue

      result shouldBe sampleResponse
      verify(mockCandeConnector, times(1)).getSupplierTaxIdentifierCount(any())(any())
    }

    "return the response from the stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = true
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getSupplierTaxIdentifierCount(any())(any()))
        .thenReturn(Future.successful(sampleResponse))

      val result = service.getSupplierTaxIdentifierCount(sampleRequest).futureValue

      result shouldBe sampleResponse
      verify(mockStubsConnector, times(1)).getSupplierTaxIdentifierCount(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = false
               |""".stripMargin
          )
        )
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getSupplierTaxIdentifierCount(any())(any()))
        .thenReturn(Future.failed(failure))

      val result = service.getSupplierTaxIdentifierCount(sampleRequest)

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.getSupplierVrnCount" should {
    val request = SupplierVrnCountRequest(
      applicationId = 133,
      itemNumber    = 4,
      vatNumber     = "500000881",
      invoiceNumber = "a444"
    )

    val expectedResponse = SupplierVrnCountResponse(duplicateCount = 1)

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = false
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getSupplierVrnCount(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.getSupplierVrnCount(request).futureValue shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).getSupplierVrnCount(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = true
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getSupplierVrnCount(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      val result = service.getSupplierVrnCount(request).futureValue

      result shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).getSupplierVrnCount(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = false
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getSupplierVrnCount(any())(any()))
        .thenReturn(Future.failed(failure))

      val result = service.getSupplierVrnCount(request)

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.updatePurchaseDetails" should {
    val request = UpdatePurchaseRequest(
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

    val expectedResponse = UpdatePurchaseResponse(updateSequenceNumber = 5)

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.updatePurchaseDetails(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.updatePurchaseDetails(request).futureValue shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).updatePurchaseDetails(any())(any())

    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.updatePurchaseDetails(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.updatePurchaseDetails(request).futureValue shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).updatePurchaseDetails(any())(any())

    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.updatePurchaseDetails(any())(any())).thenReturn(Future.failed(failure))
      whenReady(service.updatePurchaseDetails(request).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.deleteApplication" should {
    val request = DeleteApplicationRequest(applicationId = 123L, updateSequenceNumber = 1)
    val expectedResponse = uk.gov.hmrc.http.HttpResponse(200, "")
    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      when(mockCandeConnector.deleteApplication(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.deleteApplication(request).futureValue shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).deleteApplication(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      when(mockStubsConnector.deleteApplication(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.deleteApplication(request).futureValue shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).deleteApplication(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      when(mockCandeConnector.deleteApplication(any())(any())).thenReturn(Future.failed(failure))
      whenReady(service.deleteApplication(request).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.getPurchaseImportList" should {
    val request = PurchaseImportListRequest(applicationId = 123456)
    val expectedResponse = PurchaseImportListResponse(Nil, 0, BigDecimal(0))
    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getPurchaseImportList(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.getPurchaseImportList(request).futureValue shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).getPurchaseImportList(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getPurchaseImportList(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.getPurchaseImportList(request).futureValue shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).getPurchaseImportList(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getPurchaseImportList(any())(any())).thenReturn(Future.failed(failure))
      whenReady(service.getPurchaseImportList(request).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.deleteImport" should {
    val request = DeleteImportRequest(applicationId = 123456L, itemNumber = 1, updateSequenceNumber = 1)
    val expectedResponse = DeleteImportResponse(updateSequenceNumber = 1)

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.deleteImport(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.deleteImport(request).futureValue shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).deleteImport(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.deleteImport(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.deleteImport(request).futureValue shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).deleteImport(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.deleteImport(any())(any())).thenReturn(Future.failed(failure))
      whenReady(service.deleteImport(request).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.updateApplicationDetails and updateEncryptionStatus" should {
    val request = UpdateApplicationDetailsRequest(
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

    val expectedResponse = UpdateApplicationDetailsResponse(updateSequenceNumber = 32)

    "mask decrypted bank details and preserve the request sequence when updating encryption status" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      val maskedRequest = request.copy(
        ibanCode         = Some("******3210"),
        bicCode          = Some("******7890"),
        encryptionStatus = Some("M")
      )

      when(mockCandeConnector.updateApplicationDetails(maskedRequest)(hc))
        .thenReturn(Future.successful(expectedResponse))

      service.updateEncryptionStatus(request, Some("9876543210"), Some("1234567890")).futureValue shouldBe expectedResponse

      verify(mockCandeConnector).updateApplicationDetails(maskedRequest)(hc)
      verify(mockStubsConnector, never()).updateApplicationDetails(any())(any())
    }

    "route encryption status updates through the stubs connector when configured" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      val maskedRequest = request.copy(
        ibanCode         = Some("******3210"),
        bicCode          = Some("******7890"),
        encryptionStatus = Some("M")
      )

      when(mockStubsConnector.updateApplicationDetails(maskedRequest)(hc))
        .thenReturn(Future.successful(expectedResponse))

      service.updateEncryptionStatus(request, Some("9876543210"), Some("1234567890")).futureValue shouldBe expectedResponse

      verify(mockStubsConnector).updateApplicationDetails(maskedRequest)(hc)
      verify(mockCandeConnector, never()).updateApplicationDetails(any())(any())
    }

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      when(mockCandeConnector.updateApplicationDetails(any())(any()))
        .thenReturn(Future.successful(expectedResponse))
      service.updateApplicationDetails(request).futureValue shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).updateApplicationDetails(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      when(mockStubsConnector.updateApplicationDetails(any())(any()))
        .thenReturn(Future.successful(expectedResponse))
      service.updateApplicationDetails(request).futureValue shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).updateApplicationDetails(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      when(mockCandeConnector.updateApplicationDetails(any())(any())).thenReturn(Future.failed(failure))
      whenReady(service.updateApplicationDetails(request).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.deletePurchase" should {

    val deleteRequest = DeletePurchaseRequest(applicationId = 123456, itemNumber = 4, updateSequenceNumber = 7)

    val deleteResponse = DeletePurchaseResponse(updateSequenceNumber = 8)

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.deletePurchase(any())(any()))
        .thenReturn(Future.successful(deleteResponse))

      service.deletePurchase(deleteRequest).futureValue shouldBe deleteResponse
      verify(mockCandeConnector, times(1)).deletePurchase(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.deletePurchase(any())(any()))
        .thenReturn(Future.successful(deleteResponse))

      service.deletePurchase(deleteRequest).futureValue shouldBe deleteResponse
      verify(mockStubsConnector, times(1)).deletePurchase(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.deletePurchase(any())(any()))
        .thenReturn(Future.failed(failure))

      whenReady(service.deletePurchase(deleteRequest).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.getSadReferenceCount" should {
    val request = SadReferenceCountRequest(
      applicationId      = 133,
      itemNumber         = 4,
      sadReferenceNumber = "500000881"
    )

    val expectedResponse = SadReferenceCountResponse(duplicateCount = 1)

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = false
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getSadReferenceCount(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      service.getSadReferenceCount(request).futureValue shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).getSadReferenceCount(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = true
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getSadReferenceCount(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      val result = service.getSadReferenceCount(request).futureValue

      result shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).getSadReferenceCount(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(
          ConfigFactory.parseString(
            s"""
               |feature-switch.rds-cande-stubbed = false
               |""".stripMargin
          )
        )

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getSadReferenceCount(any())(any()))
        .thenReturn(Future.failed(failure))

      val result = service.getSadReferenceCount(request)

      whenReady(result.failed) { ex =>

        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.updateImportDetails" should {
    val request = UpdateImportDetailsRequest(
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

    val expectedResponse = UpdateImportDetailsResponse(updateSequenceNumber = 2)

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      when(mockCandeConnector.updateImportDetails(any())(any()))
        .thenReturn(Future.successful(expectedResponse))
      service.updateImportDetails(request).futureValue shouldBe expectedResponse
      verify(mockCandeConnector, times(1)).updateImportDetails(any())(any())
      verifyNoInteractions(mockStubsConnector)
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      when(mockStubsConnector.updateImportDetails(any())(any()))
        .thenReturn(Future.successful(expectedResponse))
      service.updateImportDetails(request).futureValue shouldBe expectedResponse
      verify(mockStubsConnector, times(1)).updateImportDetails(any())(any())
      verifyNoInteractions(mockCandeConnector)
    }

    "propagate an exception from the rds cande connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      when(mockCandeConnector.updateImportDetails(any())(any())).thenReturn(Future.failed(failure))
      whenReady(service.updateImportDetails(request).failed) { ex =>
        ex shouldBe failure
      }
    }

    "propagate an exception from the euvat stubs connector" in {
      val failure = new RuntimeException("Stubs connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      when(mockStubsConnector.updateImportDetails(any())(any())).thenReturn(Future.failed(failure))
      whenReady(service.updateImportDetails(request).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.getReferenceInformationCount" should {
    val request = ReferenceInfoCountRequest(applicationId = 123, itemNumber = 2)

    "return reference information count from the rds cande connector" in {
      lazy val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      val response = ReferenceInfoCountResponse(2)

      when(mockCandeConnector.getReferenceInformationCount(request)(hc))
        .thenReturn(Future.successful(response))

      val result = service.getReferenceInformationCount(request).futureValue

      result shouldBe response
    }

    "return reference information count from the stubs connector" in {
      lazy val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      val response = ReferenceInfoCountResponse(2)

      when(mockStubsConnector.getReferenceInformationCount(request)(hc))
        .thenReturn(Future.successful(response))

      val result = service.getReferenceInformationCount(request).futureValue

      result shouldBe response
    }

    "propagate an exception from the cande connector" in {
      lazy val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      val errorMessage = "Connector failed"

      when(mockCandeConnector.getReferenceInformationCount(any())(any()))
        .thenReturn(Future.failed(new RuntimeException(errorMessage)))

      val result = service.getReferenceInformationCount(request).failed.futureValue

      result.getMessage shouldBe errorMessage
    }

    "propagate an exception from the stub connector" in {
      lazy val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)
      val errorMessage = "Connector failed"

      when(mockStubsConnector.getReferenceInformationCount(any())(any()))
        .thenReturn(Future.failed(new RuntimeException(errorMessage)))

      val result = service.getReferenceInformationCount(request).failed.futureValue

      result.getMessage shouldBe errorMessage
    }
  }

  "EuVatCandeService.getApplicationDetails" should {
    val response = play.api.libs.json.Json
      .parse("""{"applicationDetails":[{"applicationId":133,"updateSeqNumber":1}]}""")
      .as[ApplicationDetailsResponse]

    "return the response from the rds cande connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getApplicationDetails(any[Long]())(any()))
        .thenReturn(Future.successful(response))

      service.getApplicationDetails(133L).futureValue shouldBe response
      verify(mockCandeConnector, times(1)).getApplicationDetails(any[Long]())(any())
    }

    "return the response from the stubs connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getApplicationDetails(any[Long]())(any()))
        .thenReturn(Future.successful(response))

      service.getApplicationDetails(133L).futureValue shouldBe response
      verify(mockStubsConnector, times(1)).getApplicationDetails(any[Long]())(any())
    }
  }

  "EuVatCandeService.getAttachmentDetails" should {
    val request = GetAttachmentDetailsRequest(
      applicationId    = 123456L,
      attachmentNumber = 4
    )

    val sampleResponse = GetAttachmentDetailsResponse(
      attachmentNumber     = 11,
      fileName             = Some("test.pdf"),
      fileType             = Some("pdf"),
      fileDescription      = Some("pdf file attached"),
      fileSize             = Some(42),
      updateSequenceNumber = 10
    )

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getAttachmentDetails(any())(any()))
        .thenReturn(Future.successful(sampleResponse))

      val result = service.getAttachmentDetails(request).futureValue

      result shouldBe sampleResponse
      verify(mockCandeConnector, times(1)).getAttachmentDetails(any())(any())
    }

    "return the response from the stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getAttachmentDetails(any())(any()))
        .thenReturn(Future.successful(sampleResponse))

      val result = service.getAttachmentDetails(request).futureValue

      result shouldBe sampleResponse
      verify(mockStubsConnector, times(1)).getAttachmentDetails(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getAttachmentDetails(any())(any()))
        .thenReturn(Future.failed(failure))

      val result = service.getAttachmentDetails(request)

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.getAllAttachments" should {
    val request = GetAllAttachmentsRequest(applicationId = 123456L)

    val sampleResponse = GetAllAttachmentsResponse(
      attachments      = List(Attachment(1, Some("hotel-invoice.pdf"), Some("pdf"), Some("Hotel invoice"), Some(1825))),
      totalAttachments = 1
    )

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getAllAttachments(any())(any()))
        .thenReturn(Future.successful(sampleResponse))

      val result = service.getAllAttachments(request).futureValue

      result shouldBe sampleResponse
      verify(mockCandeConnector, times(1)).getAllAttachments(any())(any())
    }

    "return the response from the stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getAllAttachments(any())(any()))
        .thenReturn(Future.successful(sampleResponse))

      val result = service.getAllAttachments(request).futureValue

      result shouldBe sampleResponse
      verify(mockStubsConnector, times(1)).getAllAttachments(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getAllAttachments(any())(any()))
        .thenReturn(Future.failed(failure))

      whenReady(service.getAllAttachments(request).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.getFullAttachmentDetails" should {
    val request = GetFullAttachmentDetailsRequest(
      applicationId    = 123456L,
      attachmentNumber = 4
    )

    val sampleResponse = GetFullAttachmentDetailsResponse(
      attachmentNumber     = 11,
      fileName             = Some("test.pdf"),
      fileType             = Some("pdf"),
      fileDescription      = Some("pdf file attached"),
      fileSize             = Some(42),
      fileContent          = Some("dGVzdCBmaWxlIGNvbnRlbnQ="),
      updateSequenceNumber = 10
    )

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getFullAttachmentDetails(any())(any()))
        .thenReturn(Future.successful(sampleResponse))

      val result = service.getFullAttachmentDetails(request).futureValue

      result shouldBe sampleResponse
      verify(mockCandeConnector, times(1)).getFullAttachmentDetails(any())(any())
    }

    "return the response from the stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getFullAttachmentDetails(any())(any()))
        .thenReturn(Future.successful(sampleResponse))

      val result = service.getFullAttachmentDetails(request).futureValue

      result shouldBe sampleResponse
      verify(mockStubsConnector, times(1)).getFullAttachmentDetails(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getFullAttachmentDetails(any())(any()))
        .thenReturn(Future.failed(failure))

      val result = service.getFullAttachmentDetails(request)

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.deleteAttachment" should {

    val deleteRequest = DeleteAttachmentRequest(applicationId = 123456, attachmentNumber = 4, updateSequenceNumber = 7)

    val deleteResponse = DeleteAttachmentResponse(updateSequenceNumber = 8)

    "return the response from the rds cande connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.deleteAttachment(any())(any()))
        .thenReturn(Future.successful(deleteResponse))

      service.deleteAttachment(deleteRequest).futureValue shouldBe deleteResponse
      verify(mockCandeConnector, times(1)).deleteAttachment(any())(any())
    }

    "return the response from the euvat stubs connector" in {
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.deleteAttachment(any())(any()))
        .thenReturn(Future.successful(deleteResponse))

      service.deleteAttachment(deleteRequest).futureValue shouldBe deleteResponse
      verify(mockStubsConnector, times(1)).deleteAttachment(any())(any())
    }

    "propagate an exception from the connector" in {
      val failure = new RuntimeException("Connector failed")
      lazy val configuration: Configuration =
        Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))

      val mockCandeConnector: RdsCandeProxyConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector: EuVatStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.deleteAttachment(any())(any()))
        .thenReturn(Future.failed(failure))

      whenReady(service.deleteAttachment(deleteRequest).failed) { ex =>
        ex shouldBe failure
      }
    }
  }

  "EuVatCandeService.addAttachment" should {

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

    val expectedResponse = AddAttachmentResponse(
      attachmentNumber     = 4,
      updateSequenceNumber = 11
    )

    "return the response from the rds cande connector" in {
      val configuration =
        Configuration(
          ConfigFactory.parseString(
            "feature-switch.rds-cande-stubbed = false"
          )
        )

      val mockCandeConnector =
        mock[RdsCandeProxyConnector]

      val mockStubsConnector =
        mock[EuVatStubsConnector]

      val service =
        new EuVatCandeService(
          mockCandeConnector,
          mockStubsConnector,
          configuration
        )

      when(mockCandeConnector.addAttachment(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      val result =
        service.addAttachment(request).futureValue

      result shouldBe expectedResponse

      verify(mockCandeConnector, times(1))
        .addAttachment(any())(any())

      verifyNoInteractions(mockStubsConnector)
    }

    "return the response from the euvat stubs connector" in {
      val configuration =
        Configuration(
          ConfigFactory.parseString(
            "feature-switch.rds-cande-stubbed = true"
          )
        )

      val mockCandeConnector =
        mock[RdsCandeProxyConnector]

      val mockStubsConnector =
        mock[EuVatStubsConnector]

      val service =
        new EuVatCandeService(
          mockCandeConnector,
          mockStubsConnector,
          configuration
        )

      when(mockStubsConnector.addAttachment(any())(any()))
        .thenReturn(Future.successful(expectedResponse))

      val result =
        service.addAttachment(request).futureValue

      result shouldBe expectedResponse

      verify(mockStubsConnector, times(1))
        .addAttachment(any())(any())

      verifyNoInteractions(mockCandeConnector)
    }

    "propagate an exception from the rds cande connector" in {
      val failure =
        new RuntimeException("Connector failed")

      val configuration =
        Configuration(
          ConfigFactory.parseString(
            "feature-switch.rds-cande-stubbed = false"
          )
        )

      val mockCandeConnector =
        mock[RdsCandeProxyConnector]

      val mockStubsConnector =
        mock[EuVatStubsConnector]

      val service =
        new EuVatCandeService(
          mockCandeConnector,
          mockStubsConnector,
          configuration
        )

      when(mockCandeConnector.addAttachment(any())(any()))
        .thenReturn(Future.failed(failure))

      val result =
        service.addAttachment(request)

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }

      verifyNoInteractions(mockStubsConnector)
    }

    "propagate an exception from the euvat stubs connector" in {
      val failure =
        new RuntimeException("Stubs connector failed")

      val configuration =
        Configuration(
          ConfigFactory.parseString(
            "feature-switch.rds-cande-stubbed = true"
          )
        )

      val mockCandeConnector =
        mock[RdsCandeProxyConnector]

      val mockStubsConnector =
        mock[EuVatStubsConnector]

      val service =
        new EuVatCandeService(
          mockCandeConnector,
          mockStubsConnector,
          configuration
        )

      when(mockStubsConnector.addAttachment(any())(any()))
        .thenReturn(Future.failed(failure))

      val result =
        service.addAttachment(request)

      whenReady(result.failed) { ex =>
        ex shouldBe failure
      }

      verifyNoInteractions(mockCandeConnector)
    }
  }

  "EuVatCandeService.getApplicationForSubmission" should {
    val response = play.api.libs.json.Json
      .parse(
        """{"applicationDetails":[{"applicationId":133,"updateSeqNumber":1}],"importationDetails":[{"itemNumber":1}],"purchaseDetails":[{"itemNumber":2}],"attachmentDetails":[{"attachmentNumber":1,"fileContent":"dGVzdA=="}]}"""
      )
      .as[GetApplicationForSubmissionResponse]

    "return the response from the rds cande connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getApplicationForSubmission(any[Long]())(any()))
        .thenReturn(Future.successful(response))

      service.getApplicationForSubmission(133L).futureValue shouldBe response
      verify(mockCandeConnector, times(1)).getApplicationForSubmission(any[Long]())(any())
      verifyNoInteractions(mockStubsConnector)
    }

    "return the response from the stubs connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getApplicationForSubmission(any[Long]())(any()))
        .thenReturn(Future.successful(response))

      service.getApplicationForSubmission(133L).futureValue shouldBe response
      verify(mockStubsConnector, times(1)).getApplicationForSubmission(any[Long]())(any())
      verifyNoInteractions(mockCandeConnector)
    }

    "propagate a failure from the connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getApplicationForSubmission(any[Long]())(any()))
        .thenReturn(Future.failed(new RuntimeException("Connection failed")))

      service.getApplicationForSubmission(133L).failed.futureValue.getMessage shouldBe "Connection failed"
    }
  }

  "EuVatCandeService.getApplicationCounts" should {
    val response = ApplicationCountsResponse(purchaseCount = 2, importCount = 3, attachmentCount = 4)

    "use the rds cande connector when stubbing is disabled" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getApplicationCounts(133L)(hc))
        .thenReturn(Future.successful(response))

      service.getApplicationCounts(133L).futureValue shouldBe response
      verify(mockCandeConnector, times(1)).getApplicationCounts(133L)(hc)
    }

    "use the stubs connector when stubbing is enabled" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getApplicationCounts(133L)(hc))
        .thenReturn(Future.successful(response))

      service.getApplicationCounts(133L).futureValue shouldBe response
      verify(mockStubsConnector, times(1)).getApplicationCounts(133L)(hc)
    }
  }

  "EuVatCandeService.updateApplicationVersion" should {
    val request = UpdateApplicationVersionRequest(applicationId = 133L, updateSequenceNumber = 30)
    val response = UpdateApplicationVersionResponse(LocalDateTime.of(2026, 12, 3, 12, 0), 31)

    "use the rds cande connector when stubbing is disabled" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.updateApplicationVersion(request)(hc))
        .thenReturn(Future.successful(response))

      service.updateApplicationVersion(request).futureValue shouldBe response
      verify(mockCandeConnector, times(1)).updateApplicationVersion(request)(hc)
      verifyNoInteractions(mockStubsConnector)
    }

    "use the stubs connector when stubbing is enabled" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.updateApplicationVersion(request)(hc))
        .thenReturn(Future.successful(response))

      service.updateApplicationVersion(request).futureValue shouldBe response
      verify(mockStubsConnector, times(1)).updateApplicationVersion(request)(hc)
      verifyNoInteractions(mockCandeConnector)
    }
  }

  "EuVatCandeService.getSubmissionDateTime" should {
    val response = SubmissionDateResponse("2025-01-31")

    "return the response from the rds cande connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getSubmissionDateTime(any[Long]())(any()))
        .thenReturn(Future.successful(response))

      service.getSubmissionDateTime(133L).futureValue shouldBe response
      verify(mockCandeConnector, times(1)).getSubmissionDateTime(any[Long]())(any())
    }

    "return the response from the stubs connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getSubmissionDateTime(any[Long]())(any()))
        .thenReturn(Future.successful(response))

      service.getSubmissionDateTime(133L).futureValue shouldBe response
      verify(mockStubsConnector, times(1)).getSubmissionDateTime(any[Long]())(any())
    }
  }

  "EuVatCandeService.updateSubmissionSuccess" should {

    val request = UpdateSubmissionSuccessRequest(
      applicationId        = 1L,
      applicationStatus    = "D",
      submitterId          = "na",
      submitterType        = "na",
      updateSequenceNumber = 2
    )

    val response = UpdateSubmissionSuccessResponse(3)

    "return the response from the rds cande connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.updateSubmissionSuccess(mockitoEq(request))(any[HeaderCarrier]()))
        .thenReturn(Future.successful(response))

      service.updateSubmissionSuccess(request).futureValue shouldBe response
      verifyNoInteractions(mockStubsConnector)
    }

    "propagate errors from the rds cande connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      val errorMessage = "Cande RDS failure"
      when(mockCandeConnector.updateSubmissionSuccess(any())(any[HeaderCarrier]()))
        .thenReturn(Future.failed(new RuntimeException(errorMessage)))

      val error = the[RuntimeException] thrownBy service.updateSubmissionSuccess(request).futureValue
      error.getMessage should include(errorMessage)
      verifyNoInteractions(mockStubsConnector)
    }

    "return the response from the stubs connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.updateSubmissionSuccess(mockitoEq(request))(any[HeaderCarrier]()))
        .thenReturn(Future.successful(response))

      service.updateSubmissionSuccess(request).futureValue shouldBe response
      verifyNoInteractions(mockCandeConnector)
    }

    "propagate errors from the stubs connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      val errorMessage = "Stubs failure"
      when(mockStubsConnector.updateSubmissionSuccess(any())(any[HeaderCarrier]()))
        .thenReturn(Future.failed(new RuntimeException(errorMessage)))

      val error = the[RuntimeException] thrownBy service.updateSubmissionSuccess(request).futureValue
      error.getMessage should include(errorMessage)
      verifyNoInteractions(mockCandeConnector)
    }
  }

  "EuVatCandeService.getApplicationHeader" should {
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

    "return the response from the rds cande connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = false"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockCandeConnector.getApplicationHeader(any[Long]())(any()))
        .thenReturn(Future.successful(response))

      service.getApplicationHeader(133L).futureValue shouldBe response
      verify(mockCandeConnector, times(1)).getApplicationHeader(any[Long]())(any())
    }

    "return the response from the stubs connector" in {
      val configuration = Configuration(ConfigFactory.parseString("feature-switch.rds-cande-stubbed = true"))
      val mockCandeConnector = mock[RdsCandeProxyConnector]
      val mockStubsConnector = mock[EuVatStubsConnector]
      val service = new EuVatCandeService(mockCandeConnector, mockStubsConnector, configuration)

      when(mockStubsConnector.getApplicationHeader(any[Long]())(any()))
        .thenReturn(Future.successful(response))

      service.getApplicationHeader(133L).futureValue shouldBe response
      verify(mockStubsConnector, times(1)).getApplicationHeader(any[Long]())(any())
    }
  }

}
