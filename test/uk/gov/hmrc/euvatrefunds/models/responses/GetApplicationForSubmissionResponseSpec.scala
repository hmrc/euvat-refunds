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

package uk.gov.hmrc.euvatrefunds.models.responses

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.libs.json.{JsObject, Json}

import java.time.LocalDateTime

class GetApplicationForSubmissionResponseSpec extends AnyWordSpec with Matchers {

  private val date = LocalDateTime.of(2026, 5, 14, 0, 0)

  private val applicationDetails = SubmissionApplicationDetails(
    applicationId              = 133L,
    applicationNumber          = Some("GB123456"),
    refundingCountryCode       = Some("LV"),
    applicationVersion         = Some(date),
    periodStartDate            = Some(date),
    periodEndDate              = Some(date),
    applicantVatRegNumber      = Some("787878787"),
    applicantEmailAddress      = Some("test@test.com"),
    applicantTelephoneNumber   = Some("123456789"),
    representativeId           = Some("456456456"),
    representativeIdType       = Some("VRN"),
    representativeCountry      = Some("GB"),
    representativeEmailAddress = Some("rep@test.com"),
    representativeTelephoneNum = Some("987654321"),
    applicationLanguage        = Some("en"),
    bankAccountOwnerName       = Some("Test Owner"),
    bankAccountOwnerType       = Some("APPLICANT"),
    ibanCode                   = Some("encrypted-iban"),
    bicCode                    = Some("encrypted-bic"),
    bankAccountCurrencyCode    = Some("EUR"),
    businessActivityCode1      = Some("7090"),
    businessActivityCode2      = None,
    businessActivityCode3      = None,
    messageId                  = Some("message-id"),
    correlationId              = Some("correlation-id"),
    cipherText                 = Some("cipher"),
    encryptionStatus           = Some("ENCRYPTED"),
    updateSeqNumber            = 3,
    applicationStatus          = Some("D"),
    submissionStatus           = Some("P")
  )

  private val importationDetails = SubmissionImportationDetails(
    itemNumber                  = Some(1),
    goodsDescriptionCategory    = Some("1"),
    goodsDescriptionText        = Some("Fuel"),
    goodsDescriptionSubCategory = Some("1.1"),
    sadReferenceNumber          = Some("SAD123"),
    hasSadReferenceNumber       = Some("true"),
    referenceInformation        = Some("Ref info"),
    issuingDate                 = Some(date),
    supplierName                = Some("Supplier"),
    supplierAddressLine1        = Some("1 High Street"),
    supplierAddressLine2        = None,
    supplierAddressLine3        = None,
    supplierCountryCode         = Some("LV"),
    currencyCode                = Some("EUR"),
    taxableAmount               = Some(BigDecimal("100.00")),
    vatAmount                   = Some(BigDecimal("20.00")),
    deductibleVatAmount         = Some(BigDecimal("20.00"))
  )

  private val purchaseDetails = SubmissionPurchaseDetails(
    itemNumber                  = Some(2),
    goodsDescriptionCategory    = Some("2"),
    goodsDescriptionText        = Some("Hotel"),
    goodsDescriptionSubCategory = None,
    simplifiedInvoiceIndicator  = Some("false"),
    supplierName                = Some("Supplier"),
    supplierAddressLine1        = Some("2 High Street"),
    supplierAddressLine2        = None,
    supplierAddressLine3        = None,
    supplierVatNumber           = Some("LV123456789"),
    supplierTaxIdentifier       = None,
    invoiceDate                 = Some(date),
    invoiceNumber               = Some("INV-1"),
    currencyCode                = Some("EUR"),
    taxableAmount               = Some(BigDecimal("50.00")),
    vatAmount                   = Some(BigDecimal("10.00")),
    deductibleVatAmount         = Some(BigDecimal("10.00"))
  )

  private val attachmentDetails = SubmissionAttachmentDetails(
    attachmentNumber = Some(1),
    fileName         = Some("invoice.pdf"),
    fileType         = Some("pdf"),
    fileDescription  = Some("Invoice"),
    fileSize         = Some(42),
    fileContent      = Some("dGVzdCBmaWxlIGNvbnRlbnQ=")
  )

  private val fullResponse = GetApplicationForSubmissionResponse(
    applicationDetails = List(applicationDetails),
    importationDetails = List(importationDetails),
    purchaseDetails    = List(purchaseDetails),
    attachmentDetails  = List(attachmentDetails)
  )

  "GetApplicationForSubmissionResponse JSON format" should {

    "round trip to and from JSON" in {
      Json.toJson(fullResponse).as[GetApplicationForSubmissionResponse] shouldBe fullResponse
    }

    "serialize the top level lists with the expected keys" in {
      Json.toJson(fullResponse).as[JsObject].keys shouldBe
        Set("applicationDetails", "importationDetails", "purchaseDetails", "attachmentDetails")
    }

    "serialize empty lists" in {
      Json.toJson(GetApplicationForSubmissionResponse(List.empty, List.empty, List.empty, List.empty)) shouldBe Json.obj(
        "applicationDetails" -> Json.arr(),
        "importationDetails" -> Json.arr(),
        "purchaseDetails"    -> Json.arr(),
        "attachmentDetails"  -> Json.arr()
      )
    }

    "fail to deserialize when a top level list is missing" in {
      Json
        .obj("applicationDetails" -> Json.arr(), "importationDetails" -> Json.arr(), "purchaseDetails" -> Json.arr())
        .validate[GetApplicationForSubmissionResponse]
        .isError shouldBe true
    }
  }

  "SubmissionApplicationDetails JSON format" should {

    "serialize dates as ISO local date time and leave out None fields" in {
      val json = Json.toJson(applicationDetails).as[JsObject]

      (json \ "periodStartDate").as[String] shouldBe "2026-05-14T00:00:00"
      json.keys                               should not contain "businessActivityCode2"
    }

    "deserialize when only applicationId and updateSeqNumber are present" in {
      val result = Json.obj("applicationId" -> 133, "updateSeqNumber" -> 1).as[SubmissionApplicationDetails]

      result.applicationId     shouldBe 133L
      result.updateSeqNumber   shouldBe 1
      result.applicationNumber shouldBe None
      result.ibanCode          shouldBe None
      result.submissionStatus  shouldBe None
    }

    Seq("applicationId", "updateSeqNumber").foreach { field =>
      s"fail to deserialize when $field is missing" in {
        (Json.obj("applicationId" -> 133, "updateSeqNumber" -> 1) - field)
          .validate[SubmissionApplicationDetails]
          .isError shouldBe true
      }
    }
  }

  "SubmissionImportationDetails JSON format" should {

    "serialize amounts as JSON numbers" in {
      (Json.toJson(importationDetails) \ "taxableAmount").as[BigDecimal] shouldBe BigDecimal("100.00")
    }

    "deserialize an empty object with all fields as None" in {
      Json.obj().as[SubmissionImportationDetails] shouldBe
        SubmissionImportationDetails(None, None, None, None, None, None, None, None, None, None, None, None, None, None, None, None, None)
    }
  }

  "SubmissionPurchaseDetails JSON format" should {

    "round trip to and from JSON" in {
      Json.toJson(purchaseDetails).as[SubmissionPurchaseDetails] shouldBe purchaseDetails
    }

    "deserialize an empty object with all fields as None" in {
      Json.obj().as[SubmissionPurchaseDetails] shouldBe
        SubmissionPurchaseDetails(None, None, None, None, None, None, None, None, None, None, None, None, None, None, None, None, None)
    }
  }

  "SubmissionAttachmentDetails JSON format" should {

    "round trip to and from JSON" in {
      Json.toJson(attachmentDetails).as[SubmissionAttachmentDetails] shouldBe attachmentDetails
    }

    "deserialize an empty object with all fields as None" in {
      Json.obj().as[SubmissionAttachmentDetails] shouldBe
        SubmissionAttachmentDetails(None, None, None, None, None, None)
    }
  }
}
