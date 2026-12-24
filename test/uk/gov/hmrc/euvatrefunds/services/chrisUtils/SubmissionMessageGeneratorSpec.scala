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

package uk.gov.hmrc.euvatrefunds.services.chrisUtils

import com.typesafe.config.ConfigFactory
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.Configuration
import play.api.Environment
import play.api.Mode
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.models.SubmissionSubmitter
import uk.gov.hmrc.euvatrefunds.models.responses.{SubmissionApplicationDetails, SubmissionAttachmentDetails, SubmissionImportationDetails, SubmissionPurchaseDetails, TraderKnownFactsResponse}

import java.io.{ByteArrayInputStream, File}
import java.time.LocalDateTime
import java.util.Base64
import java.util.zip.ZipInputStream

class SubmissionMessageGeneratorSpec extends AnyWordSpec with Matchers {

  private val configuration = Configuration(
    ConfigFactory.parseString(
      """
        |appName = euvat-refunds
        |chris.vendor.uri = "1352"
        |chris.vendor.name = "Aspire"
        |chris.vendor.product = "Aspire HMRC-EUVAT-REFUND"
        |chris.vendor.version = "1.0"
        |euvat.submission.schemas.fiscalis = "conf/xsds/vatrefund_v1.xsd"
        |euvat.submission.schemas.envelope = "conf/xsds/ChRISEnvelope-v2-1.xsd"
        |euvat.submission.schemas.envelopePayload = "conf/xsds/VATRefundRequest.xsd"
        |microservice.services.chris.fixedLengthIds = true
        |""".stripMargin
    )
  )

  private val appConfig = new AppConfig(configuration)
  private val generator = new SubmissionMessageGenerator(appConfig)
  private val validator = new SchemaValidator(configuration, new Environment(new File("."), getClass.getClassLoader, Mode.Test))

  private val application = SubmissionApplicationDetails(
    applicationId              = 123L,
    applicationNumber          = Some("GB12345"),
    refundingCountryCode       = Some("DE"),
    applicationVersion         = Some(LocalDateTime.parse("2026-01-01T00:00:00")),
    periodStartDate            = Some(LocalDateTime.parse("2025-01-01T00:00:00")),
    periodEndDate              = Some(LocalDateTime.parse("2025-12-31T00:00:00")),
    applicantVatRegNumber      = Some("123456789"),
    applicantEmailAddress      = Some("applicant@example.com"),
    applicantTelephoneNumber   = None,
    representativeId           = None,
    representativeIdType       = None,
    representativeCountry      = None,
    representativeEmailAddress = None,
    representativeTelephoneNum = None,
    applicationLanguage        = Some("en"),
    bankAccountOwnerName       = Some("Applicant"),
    bankAccountOwnerType       = Some("applicant"),
    ibanCode                   = Some("DE89370400440532013000"),
    bicCode                    = Some("COBADEFFXXX"),
    bankAccountCurrencyCode    = Some("EUR"),
    businessActivityCode1      = Some("1234"),
    businessActivityCode2      = None,
    businessActivityCode3      = None,
    messageId                  = Some("Message-123"),
    correlationId              = None,
    cipherText                 = None,
    encryptionStatus           = None,
    updateSeqNumber            = 1,
    applicationStatus          = None,
    submissionStatus           = None
  )

  private def withoutElementPrefixes(xml: String): String =
    xml.replaceAll("(<\\/?)[\\w.-]+:", "$1")

  private val knownFacts = TraderKnownFactsResponse(
    vatRegNumber = 123456789,
    traderName   = Some("  Example   Trader  "),
    addressLine1 = Some("  First line "),
    addressLine2 = Some(" "),
    addressLine3 = Some("Third line"),
    addressLine4 = None,
    addressLine5 = None
  )

  private def generateSubmission(
    applicationDetails: SubmissionApplicationDetails = application,
    applicantFacts: Option[TraderKnownFactsResponse] = Some(knownFacts),
    agentFacts: Option[TraderKnownFactsResponse] = None,
    importDetails: Seq[SubmissionImportationDetails] = Seq.empty,
    purchaseDetails: Seq[SubmissionPurchaseDetails] = Seq.empty,
    attachmentDetails: Seq[SubmissionAttachmentDetails] = Seq.empty,
    originatingCountry: String = "XI",
    submitter: SubmissionSubmitter = SubmissionSubmitter.Company
  ): GeneratedSubmission =
    generator.generate(
      applicationDetails,
      LocalDateTime.parse("2026-01-02T03:04:05"),
      applicantFacts,
      agentFacts,
      importDetails,
      purchaseDetails,
      attachmentDetails,
      originatingCountry,
      submitter
    )

  "SubmissionMessageGenerator" should {
    "generate a Fiscalis message and ChRIS envelope containing the zipped supporting files" in {
      val content = Base64.getEncoder.encodeToString("PDF".getBytes("UTF-8"))
      val attachment = SubmissionAttachmentDetails(
        attachmentNumber = Some(1),
        fileName         = Some("receipt.jpg"),
        fileType         = Some("jpg"),
        fileDescription  = Some("Receipt"),
        fileSize         = Some(3),
        fileContent      = Some(content)
      )

      val generated = generator.generate(
        application,
        LocalDateTime.parse("2026-01-02T03:04:05"),
        Some(knownFacts),
        None,
        Seq.empty,
        Seq.empty,
        Seq(attachment),
        "XI",
        SubmissionSubmitter.Company
      )

      withoutElementPrefixes(generated.fiscalisXml) should include("<NameFree>Example Trader</NameFree>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<AddressFree>First line\nThird line</AddressFree>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<FileType>image/jpeg</FileType>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<IBAN>DE89370400440532013000</IBAN>")
      generated.envelopeXml                         should include("<System>Portal</System>")
      generated.envelopeXml                         should include("<MessageClass>HMRC-EUVAT-REFUND</MessageClass>")
      generated.envelopeXml                         should include("<Type>image/jpeg</Type>")

      val payload = "<Payload>([^<]+)</Payload>".r.findFirstMatchIn(generated.envelopeXml).get.group(1)
      val zip = new ZipInputStream(new ByteArrayInputStream(Base64.getDecoder.decode(payload)))
      try {
        val entries = Iterator.continually(zip.getNextEntry).takeWhile(_ != null).map(_.getName).toList
        entries shouldBe List("message.xml", "1_receipt.jpg")
      } finally {
        zip.close()
      }
    }

    "include same-named attachments as separate entries using their attachment numbers" in {
      val contentOne = Base64.getEncoder.encodeToString("first".getBytes("UTF-8"))
      val contentTwo = Base64.getEncoder.encodeToString("second".getBytes("UTF-8"))
      val attachments = Seq(
        SubmissionAttachmentDetails(Some(1), Some("draft-add-attachment.jpg"), Some("jpg"), None, Some(5), Some(contentOne)),
        SubmissionAttachmentDetails(Some(2), Some("draft-add-attachment.jpg"), Some("jpg"), None, Some(6), Some(contentTwo))
      )
      val generated = generateSubmission(attachmentDetails = attachments)

      withoutElementPrefixes(generated.fiscalisXml) should include("<FileName>1_draft-add-attachment.jpg</FileName>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<FileName>2_draft-add-attachment.jpg</FileName>")

      val payload = "<Payload>([^<]+)</Payload>".r.findFirstMatchIn(generated.envelopeXml).get.group(1)
      val zip = new ZipInputStream(new ByteArrayInputStream(Base64.getDecoder.decode(payload)))
      try {
        val entries = Iterator.continually(zip.getNextEntry).takeWhile(_ != null).map(_.getName).toList
        entries shouldBe List("message.xml", "1_draft-add-attachment.jpg", "2_draft-add-attachment.jpg")
      } finally {
        zip.close()
      }
    }

    "accept applicant and representative bank account owner types" in {
      Seq("applicant", "representative").foreach { ownerType =>
        val generated = generateSubmission(
          applicationDetails = application.copy(bankAccountOwnerType = Some(ownerType))
        )

        withoutElementPrefixes(generated.fiscalisXml) should include(s"<OwnerType>$ownerType</OwnerType>")
      }
    }

    "preserve an XI application-reference prefix in the ChRIS envelope as in legacy Java" in {
      val applicationNumber = "XI0000000000865661"
      val generated = generateSubmission(applicationDetails = application.copy(applicationNumber = Some(applicationNumber)))

      generated.envelopeXml                         should include(s"<ApplicationReference>$applicationNumber</ApplicationReference>")
      withoutElementPrefixes(generated.fiscalisXml) should include(s"<ReferenceNumber>$applicationNumber</ReferenceNumber>")
    }

    "adjust message and correlation IDs for Fiscalis and envelope XML" in {
      val adjustedMessageId = "GB" + ("A" * 42)
      val adjustedCorrelationId = "GB123" + ("_" * 39)
      val generated = generateSubmission(
        applicationDetails = application.copy(
          messageId     = Some("XI" + ("A" * 50)),
          correlationId = Some("XI123")
        )
      )

      withoutElementPrefixes(generated.fiscalisXml) should include(s"<MessageId>$adjustedMessageId</MessageId>")
      withoutElementPrefixes(generated.fiscalisXml) should include(s"<CorrelationId>$adjustedCorrelationId</CorrelationId>")
      generated.envelopeXml                         should include(s"<MessageID>$adjustedMessageId</MessageID>")
      generated.envelopeXml                         should include(s"<CorrelationId>$adjustedCorrelationId</CorrelationId>")
    }

    "write the generated correlation ID only on the envelope sender, as in legacy" in {
      val generated = generateSubmission()
      val header = generated.envelopeXml.split("<Header>", 2)(1).split("</Header>", 2)(0)
      val headerFields = header.split("<Sender>", 2)(0)
      val sender = header.split("<Sender>", 2)(1).split("</Sender>", 2)(0)

      headerFields should not include "<CorrelatingID>"
      headerFields should not include "<TransactionID>"
      sender       should include(s"<CorrelatingID>${generated.correlationId}</CorrelatingID>")
    }

    "generate prefixed Fiscalis elements and an unprefixed, namespace-qualified ChRIS envelope" in {
      val generated = generateSubmission()

      generated.fiscalisXml should include("<urn:FiscalisMessage")
      generated.fiscalisXml should include("<urn1:IBAN>DE89370400440532013000</urn1:IBAN>")
      generated.fiscalisXml should include("""xmlns:urn="urn:ec.europa.eu:taxud:fiscalis:message:v1"""")
      generated.fiscalisXml should include("""xmlns:urn1="urn:ec.europa.eu:taxud:fiscalis:vatrefund:v1"""")
      generated.fiscalisXml should include("""xmlns:urn2="urn:ec.europa.eu:taxud:fiscalis:common:v1"""")
      generated.fiscalisXml should include("""<urn:Body applicationId="VATRefund">""")
      generated.envelopeXml should include("""<ChRISEnvelope xmlns="http://www.hmrc.gov.uk/ChRIS/Envelope/2"""")
      generated.envelopeXml should include("""<VATRefundRequest xmlns="urn:ec.europa.eu:taxud:fiscalis:message:v1"""")
      generated.envelopeXml should not include "<chris:"
      validator.validateFiscalis(generated.fiscalisXml)
      validator.validateEnvelope(generated.envelopeXml)
    }

    "serialize absent known facts as empty name and address values" in {
      val generated = generator.generate(
        application,
        LocalDateTime.parse("2026-01-02T03:04:05"),
        None,
        None,
        Seq.empty,
        Seq.empty,
        Seq.empty,
        "XI",
        SubmissionSubmitter.Company
      )

      withoutElementPrefixes(generated.fiscalisXml) should include("<NameFree/>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<AddressFree/>")
    }

    "separate each applicant address line with a newline" in {
      val facts = knownFacts.copy(
        addressLine1 = Some("Line 1"),
        addressLine2 = Some("Line 2"),
        addressLine3 = Some("Line 3"),
        addressLine4 = Some("Line 4"),
        addressLine5 = Some("Line 5"),
        postCode     = Some("AB12 3CD")
      )
      val generated = generateSubmission(applicantFacts = Some(facts))

      withoutElementPrefixes(generated.fiscalisXml) should include(
        "<AddressFree>Line 1\nLine 2\nLine 3\nLine 4\nLine 5\nAB12 3CD</AddressFree>"
      )
    }

    "serialize the refunding country code without schema validation" in {
      val generated = generator.generate(
        application.copy(refundingCountryCode = Some("INVALID")),
        LocalDateTime.parse("2026-01-02T03:04:05"),
        Some(knownFacts),
        None,
        Seq.empty,
        Seq.empty,
        Seq.empty,
        "XI",
        SubmissionSubmitter.Company
      )

      withoutElementPrefixes(generated.fiscalisXml) should include("<DestinationCountries>INVALID</DestinationCountries>")
    }

    "include import and purchase details with unique sequence numbers" in {
      val importDetails = SubmissionImportationDetails(
        itemNumber                  = Some(1),
        goodsDescriptionCategory    = Some("1"),
        goodsDescriptionText        = None,
        goodsDescriptionSubCategory = None,
        sadReferenceNumber          = None,
        hasSadReferenceNumber       = Some("N"),
        referenceInformation        = Some("Import-1"),
        issuingDate                 = Some(LocalDateTime.parse("2025-02-01T00:00:00")),
        supplierName                = Some("  Import   Supplier Ltd  "),
        supplierAddressLine1        = Some("Import Street"),
        supplierAddressLine2        = None,
        supplierAddressLine3        = None,
        supplierCountryCode         = Some("FR"),
        currencyCode                = Some("EUR"),
        taxableAmount               = Some(BigDecimal("100.00")),
        vatAmount                   = Some(BigDecimal("20.00")),
        deductibleVatAmount         = Some(BigDecimal("20.00"))
      )
      val purchase = SubmissionPurchaseDetails(
        itemNumber                  = Some(2),
        goodsDescriptionCategory    = Some("1"),
        goodsDescriptionText        = None,
        goodsDescriptionSubCategory = None,
        simplifiedInvoiceIndicator  = Some("N"),
        supplierName                = Some("  Purchase   Supplier Ltd  "),
        supplierAddressLine1        = Some("Purchase Street"),
        supplierAddressLine2        = Some("Unit 2"),
        supplierAddressLine3        = None,
        supplierVatNumber           = Some("123456"),
        supplierTaxIdentifier       = None,
        invoiceDate                 = Some(LocalDateTime.parse("2025-03-01T00:00:00")),
        invoiceNumber               = Some("Invoice-1"),
        currencyCode                = Some("EUR"),
        taxableAmount               = Some(BigDecimal("200.00")),
        vatAmount                   = Some(BigDecimal("40.00")),
        deductibleVatAmount         = Some(BigDecimal("40.00"))
      )

      val importWithSadReference = importDetails.copy(
        itemNumber            = Some(3),
        hasSadReferenceNumber = Some("true"),
        sadReferenceNumber    = Some("SAD-REF-2"),
        referenceInformation  = None,
        goodsDescriptionText  = Some("  Office supplies  ")
      )
      val purchaseWithTaxIdentifier = purchase.copy(
        itemNumber                 = Some(4),
        simplifiedInvoiceIndicator = Some(" yes "),
        supplierVatNumber          = None,
        supplierTaxIdentifier      = Some("TAX-123")
      )

      val generated = generateSubmission(
        importDetails   = Seq(importDetails, importWithSadReference),
        purchaseDetails = Seq(purchase, purchaseWithTaxIdentifier)
      )

      withoutElementPrefixes(generated.fiscalisXml) should include("<ImportInformation>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<PurchaseInformation simplifiedInvoice=\"false\">")
      withoutElementPrefixes(generated.fiscalisXml) should include("<PurchaseInformation simplifiedInvoice=\"true\">")
      withoutElementPrefixes(generated.fiscalisXml) should include("<NameFree>Import Supplier Ltd</NameFree>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<NameFree>Purchase Supplier Ltd</NameFree>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<AddressFree>Purchase Street\nUnit 2</AddressFree>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<ReferenceInformation>Import-1</ReferenceInformation>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<ReferenceNumber>SAD-REF-2</ReferenceNumber>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<FreeText language=\"en\">Office supplies</FreeText>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<TaxReferenceNumber issuedBy=\"DE\">TAX-123</TaxReferenceNumber>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<SequenceNumber>4</SequenceNumber>")
    }

    "include representative details, normalize identifiers, and map refunding country aliases" in {
      val representativeFacts = knownFacts.copy(
        traderName   = Some("  Agent   & Company  "),
        addressLine1 = Some("  Agent Street "),
        addressLine2 = None,
        addressLine3 = None
      )
      val applicationWithRepresentative = application.copy(
        refundingCountryCode       = Some("MC"),
        applicantTelephoneNumber   = Some("+44 (0)20-1234 5678"),
        bankAccountOwnerType       = Some("thirdParty"),
        representativeId           = Some("DE123456"),
        representativeIdType       = Some("NVAT"),
        representativeCountry      = Some("DE"),
        representativeEmailAddress = Some("agent@example.com"),
        representativeTelephoneNum = Some(" 067890 "),
        applicationLanguage        = Some("FR"),
        correlationId              = Some("A" * 44)
      )

      val generated = generateSubmission(
        applicationDetails = applicationWithRepresentative,
        agentFacts         = Some(representativeFacts),
        originatingCountry = "DE",
        submitter          = SubmissionSubmitter.Agent
      )

      withoutElementPrefixes(generated.fiscalisXml) should include("<OwnerType>representative</OwnerType>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<NameFree>Agent &amp; Company</NameFree>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<AddressFree>Agent Street</AddressFree>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<TelephoneNumber>+4402012345678</TelephoneNumber>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<TelephoneNumber>067890</TelephoneNumber>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<Language>fr</Language>")
      withoutElementPrefixes(generated.fiscalisXml) should include("<RefundingCountryCode>FR</RefundingCountryCode>")
      generated.envelopeXml                         should include("<Submitter>Agent</Submitter>")
      generated.envelopeXml                         should include("<AgentVATNumber>DE123456</AgentVATNumber>")
      generated.envelopeXml                         should include("<CorrelationId>" + ("A" * 44) + "</CorrelationId>")

      Seq("IC" -> "ES", "XI" -> "ES", "XJ" -> "ES", "MC" -> "FR").foreach { case (country, expected) =>
        val aliased = generateSubmission(
          applicationDetails = application.copy(refundingCountryCode = Some(country)),
          applicantFacts     = None,
          originatingCountry = "GB"
        )

        withoutElementPrefixes(aliased.fiscalisXml) should include(s"<DestinationCountries>$expected</DestinationCountries>")
        withoutElementPrefixes(aliased.fiscalisXml) should include(s"<RefundingCountryCode>$expected</RefundingCountryCode>")
      }
    }

    "serialize the authenticated submitter type" in {
      Seq(
        SubmissionSubmitter.Agent      -> "Agent",
        SubmissionSubmitter.Company    -> "Company",
        SubmissionSubmitter.Individual -> "Individual"
      ).foreach { case (submitter, xmlValue) =>
        val generated = generateSubmission(submitter = submitter)

        generated.envelopeXml should include(s"<Submitter>$xmlValue</Submitter>")
      }
    }

    "reject missing required values and invalid supporting attachment data" in {
      val missingMessageId = intercept[IllegalStateException] {
        generateSubmission(applicationDetails = application.copy(messageId = Some("  ")))
      }
      missingMessageId.getMessage shouldBe "Missing required application message ID"

      val attachment = SubmissionAttachmentDetails(
        attachmentNumber = Some(1),
        fileName         = Some("receipt.pdf"),
        fileType         = Some("application/pdf"),
        fileDescription  = None,
        fileSize         = Some(3),
        fileContent      = Some(Base64.getEncoder.encodeToString("PDF".getBytes("UTF-8")))
      )

      val blankFileName = intercept[IllegalStateException] {
        generateSubmission(attachmentDetails = Seq(attachment.copy(fileName = Some(" "))))
      }
      blankFileName.getMessage shouldBe "Missing required attachment file name"

      Seq(".", "..", "../receipt.pdf", "dir\\receipt.pdf").foreach { fileName =>
        val exception = intercept[IllegalStateException] {
          generateSubmission(attachmentDetails = Seq(attachment.copy(fileName = Some(fileName))))
        }
        exception.getMessage shouldBe "Attachment file name is invalid"
      }

      val missingContent = intercept[IllegalStateException] {
        generateSubmission(attachmentDetails = Seq(attachment.copy(fileContent = None)))
      }
      missingContent.getMessage shouldBe "Missing required attachment content for 1_receipt.pdf"

      val invalidBase64 = intercept[IllegalStateException] {
        generateSubmission(attachmentDetails = Seq(attachment.copy(fileContent = Some("not base64"))))
      }
      invalidBase64.getMessage shouldBe "Attachment content is not valid Base64: 1_receipt.pdf"

      val unsupportedFileType = intercept[IllegalStateException] {
        generateSubmission(attachmentDetails = Seq(attachment.copy(fileType = Some("png"))))
      }
      unsupportedFileType.getMessage shouldBe "Unsupported attachment file type: png"

      val invalidPhoneNumber = intercept[IllegalStateException] {
        generateSubmission(applicationDetails = application.copy(applicantTelephoneNumber = Some("123 ext 4")))
      }
      invalidPhoneNumber.getMessage shouldBe "Phone number is not valid for the submission schema"
    }

    "fail when known facts contain no usable trader name" in {
      Seq(Some(" Unknown "), Some("  "), Some(null: String)).foreach { traderName =>
        intercept[IllegalStateException] {
          generator.generate(
            application,
            LocalDateTime.parse("2026-01-02T03:04:05"),
            Some(knownFacts.copy(traderName = traderName)),
            None,
            Seq.empty,
            Seq.empty,
            Seq.empty,
            "XI",
            SubmissionSubmitter.Company
          )
        }
      }
    }
  }
}
