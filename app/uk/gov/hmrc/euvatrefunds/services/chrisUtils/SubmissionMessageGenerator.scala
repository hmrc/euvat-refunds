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

import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.models.responses.*

import java.io.{ByteArrayOutputStream, StringWriter}
import java.nio.charset.StandardCharsets
import java.time.{LocalDateTime, format}
import java.util.Base64
import java.util.UUID
import java.util.zip.{ZipEntry, ZipOutputStream}
import javax.inject.{Inject, Singleton}
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.{OutputKeys, TransformerFactory}
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.{Document, Element}

case class GeneratedSubmission(fiscalisXml: String, envelopeXml: String, correlationId: String)

@Singleton
class SubmissionMessageGenerator @Inject() (appConfig: AppConfig) {

  private val messageNamespace = "urn:ec.europa.eu:taxud:fiscalis:message:v1"
  private val vatRefundNamespace = "urn:ec.europa.eu:taxud:fiscalis:vatrefund:v1"
  private val commonNamespace = "urn:ec.europa.eu:taxud:fiscalis:common:v1"
  private val chrisNamespace = "http://www.hmrc.gov.uk/ChRIS/Envelope/2"
  private val dateFormatter = format.DateTimeFormatter.ISO_LOCAL_DATE
  private val dateTimeFormatter = format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

  def generate(
    application: SubmissionApplicationDetails,
    applicationVersion: LocalDateTime,
    applicantKnownFacts: Option[TraderKnownFactsResponse],
    agentKnownFacts: Option[TraderKnownFactsResponse],
    imports: Seq[SubmissionImportationDetails],
    purchases: Seq[SubmissionPurchaseDetails],
    attachments: Seq[SubmissionAttachmentDetails],
    originatingCountry: String
  ): GeneratedSubmission = {
    val messageId = adjustMessageId(required(application.messageId, "application message ID"))
    val adjustedApplication = application.copy(
      correlationId = application.correlationId.filter(_.trim.nonEmpty).map(adjustMessageId)
    )
    val correlationId = UUID.randomUUID().toString.replace("-", "").toUpperCase
    val fiscalisXml = createFiscalisMessage(
      adjustedApplication,
      applicationVersion,
      applicantKnownFacts,
      agentKnownFacts,
      imports,
      purchases,
      attachments,
      originatingCountry,
      messageId
    )
    val envelopeXml = createEnvelope(adjustedApplication, attachments, fiscalisXml, messageId, correlationId)
    GeneratedSubmission(fiscalisXml, envelopeXml, correlationId)
  }

  private def createFiscalisMessage(
    application: SubmissionApplicationDetails,
    applicationVersion: LocalDateTime,
    applicantKnownFacts: Option[TraderKnownFactsResponse],
    agentKnownFacts: Option[TraderKnownFactsResponse],
    imports: Seq[SubmissionImportationDetails],
    purchases: Seq[SubmissionPurchaseDetails],
    attachments: Seq[SubmissionAttachmentDetails],
    originatingCountry: String,
    messageId: String
  ): String = {
    val document = newDocument()
    val root = document.createElementNS(messageNamespace, "msg:FiscalisMessage")
    root.setAttribute("xmlns:msg", messageNamespace)
    root.setAttribute("xmlns:vr", vatRefundNamespace)
    root.setAttribute("xmlns:cm", commonNamespace)
    document.appendChild(root)

    val header = append(document, root, messageNamespace, "msg:Header")
    text(document, header, messageNamespace, "msg:OriginatingCountry", originatingCountry)
    text(document, header, messageNamespace, "msg:DestinationCountries", refundCountry(application))
    text(document, header, messageNamespace, "msg:MessageId", messageId)
    application.correlationId.filter(_.trim.nonEmpty).foreach(id => text(document, header, messageNamespace, "msg:CorrelationId", id))
    text(document, header, messageNamespace, "msg:Timestamp", dateTime(applicationVersion))
    application.applicationLanguage
      .filter(_.trim.nonEmpty)
      .foreach(language => text(document, header, messageNamespace, "msg:Language", language.take(2).toLowerCase))

    val body = append(document, root, messageNamespace, "msg:Body")
    body.setAttribute("applicationId", application.applicationId.toString)
    val applicationElement = append(document, body, vatRefundNamespace, "vr:VATRefundApplication")
    appendApplicationReference(document, applicationElement, application, applicationVersion)
    appendApplicant(document, applicationElement, application, applicantKnownFacts, originatingCountry)
    appendRepresentative(document, applicationElement, application, agentKnownFacts)
    appendRefundPeriod(document, applicationElement, application)
    appendBusinessDescription(document, applicationElement, application)
    appendBankAccount(document, applicationElement, application)
    imports.zipWithIndex.foreach { case (item, index) => appendImport(document, applicationElement, item, index + 1, application) }
    purchases.zipWithIndex.foreach { case (item, index) =>
      appendPurchase(document, applicationElement, item, imports.size + index + 1, application)
    }
    attachments.foreach(appendDocumentCopy(document, applicationElement, _))
    serialize(document)
  }

  private def appendApplicationReference(
    document: Document,
    parent: Element,
    application: SubmissionApplicationDetails,
    applicationVersion: LocalDateTime
  ): Unit = {
    val reference = append(document, parent, vatRefundNamespace, "vr:ApplicationReference")
    text(document, reference, vatRefundNamespace, "vr:ReferenceNumber", required(application.applicationNumber, "application number"))
    text(document, reference, vatRefundNamespace, "vr:RefundingCountryCode", refundCountry(application))
    text(document, reference, vatRefundNamespace, "vr:Version", dateTime(applicationVersion))
  }

  private def appendApplicant(
    document: Document,
    parent: Element,
    application: SubmissionApplicationDetails,
    knownFacts: Option[TraderKnownFactsResponse],
    originatingCountry: String
  ): Unit = {
    val applicant = append(document, parent, vatRefundNamespace, "vr:Applicant")
    appendTrader(document, applicant, knownFacts, "applicant", application.applicantTelephoneNumber)
    text(document, applicant, vatRefundNamespace, "vr:CountryCode", originatingCountry)
    val id = append(document, applicant, vatRefundNamespace, "vr:EUTraderID")
    val vat = text(document,
                   id,
                   vatRefundNamespace,
                   "vr:VATIdentificationNumber",
                   required(application.applicantVatRegNumber, "applicant VAT registration number")
                  )
    vat.setAttribute("issuedBy", originatingCountry)
    text(document, applicant, vatRefundNamespace, "vr:EmailAddress", required(application.applicantEmailAddress, "applicant email address"))
  }

  private def appendRepresentative(
    document: Document,
    parent: Element,
    application: SubmissionApplicationDetails,
    knownFacts: Option[TraderKnownFactsResponse]
  ): Unit =
    application.representativeId.foreach { representativeId =>
      val representative = append(document, parent, vatRefundNamespace, "vr:Representative")
      appendTrader(document, representative, knownFacts, "agent", application.representativeTelephoneNum)
      text(document, representative, vatRefundNamespace, "vr:CountryCode", required(application.representativeCountry, "agent country"))
      text(document, representative, vatRefundNamespace, "vr:EmailAddress", required(application.representativeEmailAddress, "agent email address"))
      val id = text(document, representative, vatRefundNamespace, "vr:RepresentativeID", representativeId)
      id.setAttribute("issuedBy", required(application.representativeCountry, "agent country"))
      id.setAttribute("identificationType", required(application.representativeIdType, "agent identification type"))
    }

  private def appendTrader(
    document: Document,
    parent: Element,
    knownFacts: Option[TraderKnownFactsResponse],
    traderDescription: String,
    telephoneNumber: Option[String]
  ): Unit = {
    val (name, address) = traderDetails(knownFacts, traderDescription)
    val nameElement = append(document, parent, vatRefundNamespace, "vr:Name")
    text(document, nameElement, commonNamespace, "cm:NameFree", name)
    text(document, parent, vatRefundNamespace, "vr:AddressFree", address)
    telephoneNumber
      .map(_.trim)
      .filter(_.nonEmpty)
      .foreach(phone => text(document, parent, vatRefundNamespace, "vr:TelephoneNumber", normalizePhoneNumber(phone)))
  }

  private def traderDetails(knownFacts: Option[TraderKnownFactsResponse], traderDescription: String): (String, String) =
    knownFacts match {
      case None => ("", "")
      case Some(facts) =>
        val name = facts.traderName
          .flatMap(Option(_))
          .map(_.trim)
          .filter(value => value.nonEmpty && !value.equalsIgnoreCase("unknown"))
          .getOrElse {
            throw new IllegalStateException(s"$traderDescription known facts must contain a trader name")
          }
        val address = Seq(facts.addressLine1, facts.addressLine2, facts.addressLine3, facts.addressLine4, facts.addressLine5).flatten
          .map(_.trim)
          .filter(_.nonEmpty)
          .mkString(" ")
        (name, address)
    }

  private def appendRefundPeriod(document: Document, parent: Element, application: SubmissionApplicationDetails): Unit = {
    val period = append(document, parent, vatRefundNamespace, "vr:RefundPeriod")
    text(document, period, commonNamespace, "cm:StartDate", date(required(application.periodStartDate, "refund period start date")))
    text(document, period, commonNamespace, "cm:EndDate", date(required(application.periodEndDate, "refund period end date")))
  }

  private def appendBusinessDescription(document: Document, parent: Element, application: SubmissionApplicationDetails): Unit = {
    val activityCodes = Seq(
      application.businessActivityCode1,
      application.businessActivityCode2,
      application.businessActivityCode3
    ).flatten.map(_.trim).filter(_.nonEmpty)
    if (activityCodes.isEmpty) throw new IllegalStateException("At least one business activity code is required")
    val description = append(document, parent, vatRefundNamespace, "vr:BusinessDescription")
    activityCodes.foreach(code => text(document, description, vatRefundNamespace, "vr:BusinessActivity", code))
  }

  private def appendBankAccount(document: Document, parent: Element, application: SubmissionApplicationDetails): Unit = {
    val bank = append(document, parent, vatRefundNamespace, "vr:DetailedBankAccount")
    text(document, bank, vatRefundNamespace, "vr:OwnerName", required(application.bankAccountOwnerName, "bank account owner name"))
    text(document, bank, vatRefundNamespace, "vr:OwnerType", bankAccountOwnerType(application.bankAccountOwnerType))
    text(document, bank, vatRefundNamespace, "vr:IBAN", required(application.ibanCode, "bank IBAN"))
    text(document, bank, vatRefundNamespace, "vr:BIC", required(application.bicCode, "bank BIC"))
    text(document, bank, vatRefundNamespace, "vr:Currency", required(application.bankAccountCurrencyCode, "bank account currency"))
  }

  private def appendImport(
    document: Document,
    parent: Element,
    item: SubmissionImportationDetails,
    sequenceNumber: Int,
    application: SubmissionApplicationDetails
  ): Unit = {
    val information = append(document, parent, vatRefundNamespace, "vr:ImportInformation")
    text(document, information, vatRefundNamespace, "vr:SequenceNumber", sequenceNumber.toString)
    if (
      item.hasSadReferenceNumber.exists { value =>
        value.trim.equalsIgnoreCase("Y") || value.trim.equalsIgnoreCase("true")
      }
    ) {
      text(document, information, vatRefundNamespace, "vr:ReferenceNumber", required(item.sadReferenceNumber, "import SAD reference number"))
    } else {
      text(document, information, vatRefundNamespace, "vr:ReferenceInformation", required(item.referenceInformation, "import reference information"))
    }
    text(document, information, vatRefundNamespace, "vr:IssuingDate", date(required(item.issuingDate, "import issuing date")))
    appendSupplier(
      document,
      information,
      item.supplierName,
      item.supplierAddressLine1,
      item.supplierAddressLine2,
      item.supplierAddressLine3,
      required(item.supplierCountryCode, "import supplier country")
    )
    appendGoodsDescription(
      document,
      information,
      required(item.goodsDescriptionCategory, "import goods description code"),
      item.goodsDescriptionSubCategory,
      item.goodsDescriptionText,
      application
    )
    appendTransaction(
      document,
      information,
      required(item.taxableAmount, "import taxable amount"),
      required(item.vatAmount, "import VAT amount"),
      required(item.deductibleVatAmount, "import deductible VAT amount"),
      required(item.currencyCode, "import currency")
    )
  }

  private def appendPurchase(
    document: Document,
    parent: Element,
    item: SubmissionPurchaseDetails,
    sequenceNumber: Int,
    application: SubmissionApplicationDetails
  ): Unit = {
    val information = append(document, parent, vatRefundNamespace, "vr:PurchaseInformation")
    information.setAttribute(
      "simplifiedInvoice",
      item.simplifiedInvoiceIndicator.map(_.trim.toLowerCase) match {
        case Some("y" | "yes" | "true" | "1") => "true"
        case Some("n" | "no" | "false" | "0") => "false"
        case _                                => throw new IllegalStateException("Purchase simplified invoice indicator is missing or invalid")
      }
    )
    text(document, information, vatRefundNamespace, "vr:SequenceNumber", sequenceNumber.toString)
    text(document, information, vatRefundNamespace, "vr:ReferenceNumber", required(item.invoiceNumber, "purchase invoice number"))
    text(document, information, vatRefundNamespace, "vr:IssuingDate", date(required(item.invoiceDate, "purchase invoice date")))
    appendPurchaseSupplier(document, information, item, application)
    appendGoodsDescription(
      document,
      information,
      required(item.goodsDescriptionCategory, "purchase goods description code"),
      item.goodsDescriptionSubCategory,
      item.goodsDescriptionText,
      application
    )
    appendTransaction(
      document,
      information,
      required(item.taxableAmount, "purchase taxable amount"),
      required(item.vatAmount, "purchase VAT amount"),
      required(item.deductibleVatAmount, "purchase deductible VAT amount"),
      required(item.currencyCode, "purchase currency")
    )
  }

  private def appendSupplier(
    document: Document,
    parent: Element,
    name: Option[String],
    addressLine1: Option[String],
    addressLine2: Option[String],
    addressLine3: Option[String],
    countryCode: String
  ): Unit = {
    val supplier = append(document, parent, vatRefundNamespace, "vr:Supplier")
    appendSupplierBase(document, supplier, name, Seq(addressLine1, addressLine2, addressLine3))
    text(document, supplier, vatRefundNamespace, "vr:CountryCode", countryCode.trim.toUpperCase)
  }

  private def appendPurchaseSupplier(
    document: Document,
    parent: Element,
    item: SubmissionPurchaseDetails,
    application: SubmissionApplicationDetails
  ): Unit = {
    val supplier = append(document, parent, vatRefundNamespace, "vr:EUSupplier")
    appendSupplierBase(document, supplier, item.supplierName, Seq(item.supplierAddressLine1, item.supplierAddressLine2, item.supplierAddressLine3))
    val vatNumber = item.supplierVatNumber.map(_.trim).filter(_.nonEmpty)
    val taxIdentifier = item.supplierTaxIdentifier.map(_.trim).filter(_.nonEmpty)
    val country = refundCountryFromCode(application)
    text(document, supplier, vatRefundNamespace, "vr:CountryCode", country)
    (vatNumber, taxIdentifier) match {
      case (Some(number), _) =>
        val traderId = append(document, supplier, vatRefundNamespace, "vr:EUTraderID")
        val vat = text(document, traderId, vatRefundNamespace, "vr:VATIdentificationNumber", number)
        vat.setAttribute("issuedBy", country)
      case (None, Some(identifier)) =>
        val traderId = append(document, supplier, vatRefundNamespace, "vr:EUTraderID")
        val taxId = text(document, traderId, vatRefundNamespace, "vr:TaxReferenceNumber", identifier)
        taxId.setAttribute("issuedBy", country)
      case _ => ()
    }
  }

  private def appendSupplierBase(document: Document, parent: Element, name: Option[String], addressLines: Seq[Option[String]]): Unit = {
    val nameElement = append(document, parent, vatRefundNamespace, "vr:Name")
    text(document, nameElement, commonNamespace, "cm:NameFree", name.map(_.trim).getOrElse(""))
    text(
      document,
      parent,
      vatRefundNamespace,
      "vr:AddressFree",
      addressLines.flatten.map(_.trim).filter(_.nonEmpty).mkString(" ")
    )
  }

  private def appendGoodsDescription(
    document: Document,
    parent: Element,
    code: String,
    subCode: Option[String],
    freeText: Option[String],
    application: SubmissionApplicationDetails
  ): Unit = {
    val goods = append(document, parent, vatRefundNamespace, "vr:GoodsDescription")
    text(document, goods, vatRefundNamespace, "vr:Code", code)
    subCode.filter(_.trim.nonEmpty).foreach(value => text(document, goods, vatRefundNamespace, "vr:SubCode", value.trim))
    freeText.filter(_.trim.nonEmpty).foreach { value =>
      val description = text(document, goods, vatRefundNamespace, "vr:FreeText", value.trim)
      description.setAttribute("language", application.applicationLanguage.map(_.take(2).toLowerCase).getOrElse("en"))
    }
  }

  private def appendTransaction(
    document: Document,
    parent: Element,
    taxableAmount: BigDecimal,
    vatAmount: BigDecimal,
    deductibleVatAmount: BigDecimal,
    currency: String
  ): Unit = {
    val transaction = append(document, parent, vatRefundNamespace, "vr:TransactionDescription")
    money(document, transaction, "vr:TaxableAmount", taxableAmount, currency)
    money(document, transaction, "vr:VATAmount", vatAmount, currency)
    val deduction = append(document, parent, vatRefundNamespace, "vr:Deduction")
    money(document, deduction, "vr:DeductibleVATAmount", deductibleVatAmount, currency)
  }

  private def money(document: Document, parent: Element, name: String, amount: BigDecimal, currency: String): Unit = {
    val element = text(document, parent, vatRefundNamespace, name, amount.bigDecimal.stripTrailingZeros.toPlainString)
    element.setAttribute("currency", currency.trim.toUpperCase)
  }

  private def appendDocumentCopy(document: Document, parent: Element, attachment: SubmissionAttachmentDetails): Unit = {
    val copy = append(document, parent, vatRefundNamespace, "vr:DocumentCopy")
    text(document, copy, vatRefundNamespace, "vr:FileType", attachmentMimeType(attachment.fileType))
    text(document, copy, vatRefundNamespace, "vr:FileName", safeFileName(attachment.fileName))
    attachment.fileDescription
      .filter(_.trim.nonEmpty)
      .foreach(description => text(document, copy, vatRefundNamespace, "vr:FileDescription", description.trim))
  }

  private def createEnvelope(
    application: SubmissionApplicationDetails,
    attachments: Seq[SubmissionAttachmentDetails],
    fiscalisXml: String,
    messageId: String,
    correlationId: String
  ): String = {
    val document = newDocument()
    val root = document.createElementNS(chrisNamespace, "chris:ChRISEnvelope")
    root.setAttribute("xmlns:chris", chrisNamespace)
    root.setAttribute("xmlns:msg", messageNamespace)
    document.appendChild(root)
    text(document, root, chrisNamespace, "chris:EnvelopeVersion", "2.0")

    val header = append(document, root, chrisNamespace, "chris:Header")
    text(document, header, chrisNamespace, "chris:CorrelatingID", correlationId)
    text(document, header, chrisNamespace, "chris:MessageClass", "HMRC-EUVAT-REFUND")
    text(document, header, chrisNamespace, "chris:Qualifier", "request")
    text(document, header, chrisNamespace, "chris:TransactionID", correlationId)
    text(document, header, chrisNamespace, "chris:Function", "submit")
    val sender = append(document, header, chrisNamespace, "chris:Sender")
    text(document, sender, chrisNamespace, "chris:System", "euvat-refunds")
    text(document, sender, chrisNamespace, "chris:CorrelatingID", correlationId)
    text(document, sender, chrisNamespace, "chris:ReceiptDate", dateTime(LocalDateTime.now()))
    val vendor = append(document, sender, chrisNamespace, "chris:VendorDetails")
    text(document, vendor, chrisNamespace, "chris:URI", appConfig.chrisVendorUri)
    text(document, vendor, chrisNamespace, "chris:Name", appConfig.chrisVendorName)
    text(document, vendor, chrisNamespace, "chris:Product", appConfig.chrisVendorProduct)
    text(document, vendor, chrisNamespace, "chris:Version", appConfig.chrisVendorVersion)

    val body = append(document, root, chrisNamespace, "chris:Body")
    val request = append(document, body, messageNamespace, "msg:VATRefundRequest")
    val metadata = append(document, request, messageNamespace, "msg:MetaData")
    text(document, metadata, messageNamespace, "msg:RefundPeriodEnd", date(required(application.periodEndDate, "refund period end date")))
    text(document, metadata, messageNamespace, "msg:MessageID", messageId)
    application.correlationId.filter(_.trim.nonEmpty).foreach(id => text(document, metadata, messageNamespace, "msg:CorrelationId", id))
    text(document, metadata, messageNamespace, "msg:Submitter", if (application.representativeId.isDefined) "Agent" else "Company")
    val vatDetails = append(document, metadata, messageNamespace, "msg:VATRegistrationDetails")
    text(document,
         vatDetails,
         messageNamespace,
         "msg:TraderVATNumber",
         required(application.applicantVatRegNumber, "applicant VAT registration number")
        )
    application.representativeId.foreach(id => text(document, vatDetails, messageNamespace, "msg:AgentVATNumber", id))
    val appDetails = append(document, metadata, messageNamespace, "msg:ApplicationDetails")
    text(document, appDetails, messageNamespace, "msg:ApplicationReference", envelopeApplicationReference(application))
    text(document, appDetails, messageNamespace, "msg:Amendment", "false")
    text(document, appDetails, messageNamespace, "msg:RefundCountryCode", refundCountry(application))

    if (attachments.nonEmpty) {
      val attachmentList = append(document, metadata, messageNamespace, "msg:Attachments")
      attachments.foreach { attachment =>
        val entry = append(document, attachmentList, messageNamespace, "msg:Attachment")
        text(document, entry, messageNamespace, "msg:Size", required(attachment.fileSize, "attachment size").toString)
        text(document, entry, messageNamespace, "msg:Type", attachmentMimeType(attachment.fileType))
      }
    }
    text(document, metadata, messageNamespace, "msg:Payload", Base64.getEncoder.encodeToString(createZip(fiscalisXml, attachments)))
    serialize(document)
  }

  private def createZip(fiscalisXml: String, attachments: Seq[SubmissionAttachmentDetails]): Array[Byte] = {
    val output = new ByteArrayOutputStream()
    val zip = new ZipOutputStream(output)
    try {
      addZipEntry(zip, "message.xml", fiscalisXml.getBytes(StandardCharsets.UTF_8))
      attachments.foreach { attachment =>
        val name = safeFileName(attachment.fileName)
        val content = required(attachment.fileContent, s"attachment content for $name")
        val bytes =
          try Base64.getDecoder.decode(content)
          catch {
            case ex: IllegalArgumentException =>
              throw new IllegalStateException(s"Attachment content is not valid Base64: $name", ex)
          }
        addZipEntry(zip, name, bytes)
      }
      zip.finish()
      output.toByteArray
    } finally {
      zip.close()
    }
  }

  private def addZipEntry(zip: ZipOutputStream, name: String, bytes: Array[Byte]): Unit = {
    zip.putNextEntry(new ZipEntry(name))
    zip.write(bytes)
    zip.closeEntry()
  }

  private def safeFileName(fileName: Option[String]): String = {
    val name = required(fileName, "attachment file name").trim
    if (name.isEmpty || name == "." || name == ".." || name.contains("/") || name.contains("\\")) {
      throw new IllegalStateException("Attachment file name is invalid")
    }
    name
  }

  private def refundCountry(application: SubmissionApplicationDetails): String =
    refundCountryFromCode(application)

  private def refundCountryFromCode(application: SubmissionApplicationDetails): String =
    required(application.refundingCountryCode, "refunding country code").toUpperCase match {
      case "IC" | "XI" | "XJ" => "ES"
      case "MC"               => "FR"
      case country            => country
    }

  private def normalizePhoneNumber(phoneNumber: String): String = {
    val acceptedInput = """\+?[0-9()\-\s]+""".r
    val normalized = phoneNumber.replaceAll("[()\\-\\s]", "")
    val xsdFormat = """\+?[0-9]{1,20}""".r

    if (!acceptedInput.matches(phoneNumber) || !xsdFormat.matches(normalized)) {
      throw new IllegalStateException("Phone number is not valid for the submission schema")
    }

    normalized
  }

  private def bankAccountOwnerType(ownerType: Option[String]): String =
    required(ownerType, "bank account owner type").trim.toLowerCase match {
      case "applicant"      => "applicant"
      case "representative" => "representative"
      case "thirdparty"     => "representative"
      case value            => throw new IllegalStateException(s"Unsupported bank account owner type: $value")
    }

  private val attachmentMimeTypes = Map(
    "pdf"             -> "application/pdf",
    "jpg"             -> "image/jpeg",
    "jpeg"            -> "image/jpeg",
    "tif"             -> "image/tiff",
    "tiff"            -> "image/tiff",
    "zip"             -> "application/zip",
    "application/pdf" -> "application/pdf",
    "image/jpeg"      -> "image/jpeg",
    "image/tiff"      -> "image/tiff",
    "application/zip" -> "application/zip"
  )

  private def attachmentMimeType(fileType: Option[String]): String = {
    val value = required(fileType, "attachment file type").trim.toLowerCase.stripPrefix(".")
    attachmentMimeTypes.getOrElse(value, throw new IllegalStateException(s"Unsupported attachment file type: $value"))
  }

  private def envelopeApplicationReference(application: SubmissionApplicationDetails): String =
    required(application.applicationNumber, "application number") match {
      case applicationNumber if applicationNumber.startsWith("XI") => s"GB${applicationNumber.drop(2)}"
      case applicationNumber                                       => applicationNumber
    }

  private def required[A](value: Option[A], description: String): A =
    value
      .filter {
        case string: String => string.trim.nonEmpty
        case _              => true
      }
      .getOrElse(throw new IllegalStateException(s"Missing required $description"))

  private def adjustMessageId(id: String): String = {
    val adjusted = id.replace("XI", "GB")
    if (!appConfig.chrisFixedLengthIds) adjusted
    else adjusted.take(44).padTo(44, '_')
  }

  private def date(value: LocalDateTime): String = dateFormatter.format(value.toLocalDate)

  private def dateTime(value: LocalDateTime): String = dateTimeFormatter.format(value)

  private def newDocument(): Document =
    DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()

  private def append(document: Document, parent: Element, namespace: String, name: String): Element = {
    val element = document.createElementNS(namespace, name)
    parent.appendChild(element)
    element
  }

  private def text(document: Document, parent: Element, namespace: String, name: String, value: String): Element = {
    val element = append(document, parent, namespace, name)
    element.setTextContent(value)
    element
  }

  private def serialize(document: Document): String = {
    val transformer = TransformerFactory.newInstance().newTransformer()
    transformer.setOutputProperty(OutputKeys.ENCODING, StandardCharsets.UTF_8.name())
    transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
    transformer.setOutputProperty(OutputKeys.INDENT, "no")
    val output = new StringWriter()
    transformer.transform(new DOMSource(document), new StreamResult(output))
    output.toString
  }
}
