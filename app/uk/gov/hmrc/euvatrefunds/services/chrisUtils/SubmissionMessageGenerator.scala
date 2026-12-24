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
import uk.gov.hmrc.euvatrefunds.models.SubmissionSubmitter
import uk.gov.hmrc.euvatrefunds.models.responses.*

import java.io.{ByteArrayOutputStream, StringWriter}
import java.nio.charset.StandardCharsets
import java.time.{LocalDateTime, format}
import java.util.Base64
import java.util.UUID
import java.util.zip.{ZipEntry, ZipOutputStream}
import javax.inject.{Inject, Singleton}
import javax.xml.XMLConstants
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
  private val namespacePrefixes = Map(
    messageNamespace   -> "urn",
    vatRefundNamespace -> "urn1",
    commonNamespace    -> "urn2"
  )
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
    originatingCountry: String,
    submitter: SubmissionSubmitter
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
    val envelopeXml = createEnvelope(adjustedApplication, attachments, fiscalisXml, messageId, correlationId, submitter)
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
    val root = createRoot(
      document,
      messageNamespace,
      "FiscalisMessage",
      Seq(messageNamespace, vatRefundNamespace, commonNamespace),
      namespacePrefixes(messageNamespace)
    )
    document.appendChild(root)

    val header = append(document, root, "Header")
    text(document, header, "OriginatingCountry", originatingCountry)
    text(document, header, "DestinationCountries", refundCountry(application))
    text(document, header, "MessageId", messageId)
    application.correlationId.filter(_.trim.nonEmpty).foreach(id => text(document, header, "CorrelationId", id))
    text(document, header, "Timestamp", dateTime(applicationVersion))
    application.applicationLanguage
      .filter(_.trim.nonEmpty)
      .foreach(language => text(document, header, "Language", language.take(2).toLowerCase))

    val body = append(document, root, "Body")
    body.setAttribute("applicationId", "VATRefund")
    val applicationElement = appendInNamespace(document, body, vatRefundNamespace, "VATRefundApplication")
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
    val reference = append(document, parent, "ApplicationReference")
    text(document, reference, "ReferenceNumber", required(application.applicationNumber, "application number"))
    text(document, reference, "RefundingCountryCode", refundCountry(application))
    text(document, reference, "Version", dateTime(applicationVersion))
  }

  private def appendApplicant(
    document: Document,
    parent: Element,
    application: SubmissionApplicationDetails,
    knownFacts: Option[TraderKnownFactsResponse],
    originatingCountry: String
  ): Unit = {
    val applicant = append(document, parent, "Applicant")
    appendTrader(document, applicant, knownFacts, "applicant", application.applicantTelephoneNumber)
    text(document, applicant, "CountryCode", originatingCountry)
    val id = append(document, applicant, "EUTraderID")
    val vat = text(document, id, "VATIdentificationNumber", required(application.applicantVatRegNumber, "applicant VAT registration number"))
    vat.setAttribute("issuedBy", originatingCountry)
    text(document, applicant, "EmailAddress", required(application.applicantEmailAddress, "applicant email address"))
  }

  private def appendRepresentative(
    document: Document,
    parent: Element,
    application: SubmissionApplicationDetails,
    knownFacts: Option[TraderKnownFactsResponse]
  ): Unit =
    application.representativeId.foreach { representativeId =>
      val representative = append(document, parent, "Representative")
      appendTrader(document, representative, knownFacts, "agent", application.representativeTelephoneNum)
      text(document, representative, "CountryCode", required(application.representativeCountry, "agent country"))
      text(document, representative, "EmailAddress", required(application.representativeEmailAddress, "agent email address"))
      val id = text(document, representative, "RepresentativeID", representativeId)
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
    val nameElement = append(document, parent, "Name")
    textInNamespace(document, nameElement, commonNamespace, "NameFree", name)
    text(document, parent, "AddressFree", address)
    telephoneNumber
      .map(_.trim)
      .filter(_.nonEmpty)
      .foreach(phone => text(document, parent, "TelephoneNumber", normalizePhoneNumber(phone)))
  }

  private def traderDetails(knownFacts: Option[TraderKnownFactsResponse], traderDescription: String): (String, String) =
    knownFacts match {
      case None => ("", "")
      case Some(facts) =>
        val name = facts.traderName
          .flatMap(Option(_))
          .map(trimBetweenWords)
          .filter(value => value.nonEmpty && !value.equalsIgnoreCase("unknown"))
          .getOrElse {
            throw new IllegalStateException(s"$traderDescription known facts must contain a trader name")
          }
        val address =
          Seq(facts.addressLine1, facts.addressLine2, facts.addressLine3, facts.addressLine4, facts.addressLine5, facts.postCode).flatten
            .map(_.trim)
            .filter(_.nonEmpty)
            .mkString("\n")
        (name, address)
    }

  private def appendRefundPeriod(document: Document, parent: Element, application: SubmissionApplicationDetails): Unit = {
    val period = append(document, parent, "RefundPeriod")
    textInNamespace(document, period, commonNamespace, "StartDate", date(required(application.periodStartDate, "refund period start date")))
    textInNamespace(document, period, commonNamespace, "EndDate", date(required(application.periodEndDate, "refund period end date")))
  }

  private def appendBusinessDescription(document: Document, parent: Element, application: SubmissionApplicationDetails): Unit = {
    val activityCodes = Seq(
      application.businessActivityCode1,
      application.businessActivityCode2,
      application.businessActivityCode3
    ).flatten.map(_.trim).filter(_.nonEmpty)
    if (activityCodes.isEmpty) throw new IllegalStateException("At least one business activity code is required")
    val description = append(document, parent, "BusinessDescription")
    activityCodes.foreach(code => text(document, description, "BusinessActivity", code))
  }

  private def appendBankAccount(document: Document, parent: Element, application: SubmissionApplicationDetails): Unit = {
    val bank = append(document, parent, "DetailedBankAccount")
    text(document, bank, "OwnerName", required(application.bankAccountOwnerName, "bank account owner name"))
    text(document, bank, "OwnerType", bankAccountOwnerType(application.bankAccountOwnerType))
    text(document, bank, "IBAN", required(application.ibanCode, "bank IBAN"))
    text(document, bank, "BIC", required(application.bicCode, "bank BIC"))
    text(document, bank, "Currency", required(application.bankAccountCurrencyCode, "bank account currency"))
  }

  private def appendImport(
    document: Document,
    parent: Element,
    item: SubmissionImportationDetails,
    sequenceNumber: Int,
    application: SubmissionApplicationDetails
  ): Unit = {
    val information = append(document, parent, "ImportInformation")
    text(document, information, "SequenceNumber", sequenceNumber.toString)
    if (
      item.hasSadReferenceNumber.exists { value =>
        value.trim.equalsIgnoreCase("Y") || value.trim.equalsIgnoreCase("true")
      }
    ) {
      text(document, information, "ReferenceNumber", required(item.sadReferenceNumber, "import SAD reference number"))
    } else {
      text(document, information, "ReferenceInformation", required(item.referenceInformation, "import reference information"))
    }
    text(document, information, "IssuingDate", date(required(item.issuingDate, "import issuing date")))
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
    val information = append(document, parent, "PurchaseInformation")
    information.setAttribute(
      "simplifiedInvoice",
      item.simplifiedInvoiceIndicator.map(_.trim.toLowerCase) match {
        case Some("y" | "yes" | "true" | "1") => "true"
        case Some("n" | "no" | "false" | "0") => "false"
        case _                                => throw new IllegalStateException("Purchase simplified invoice indicator is missing or invalid")
      }
    )
    text(document, information, "SequenceNumber", sequenceNumber.toString)
    text(document, information, "ReferenceNumber", required(item.invoiceNumber, "purchase invoice number"))
    text(document, information, "IssuingDate", date(required(item.invoiceDate, "purchase invoice date")))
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
    val supplier = append(document, parent, "Supplier")
    appendSupplierBase(document, supplier, name, Seq(addressLine1, addressLine2, addressLine3))
    text(document, supplier, "CountryCode", countryCode.trim.toUpperCase)
  }

  private def appendPurchaseSupplier(
    document: Document,
    parent: Element,
    item: SubmissionPurchaseDetails,
    application: SubmissionApplicationDetails
  ): Unit = {
    val supplier = append(document, parent, "EUSupplier")
    appendSupplierBase(document, supplier, item.supplierName, Seq(item.supplierAddressLine1, item.supplierAddressLine2, item.supplierAddressLine3))
    val vatNumber = item.supplierVatNumber.map(_.trim).filter(_.nonEmpty)
    val taxIdentifier = item.supplierTaxIdentifier.map(_.trim).filter(_.nonEmpty)
    val country = refundCountryFromCode(application)
    text(document, supplier, "CountryCode", country)
    (vatNumber, taxIdentifier) match {
      case (Some(number), _) =>
        val traderId = append(document, supplier, "EUTraderID")
        val vat = text(document, traderId, "VATIdentificationNumber", number)
        vat.setAttribute("issuedBy", country)
      case (None, Some(identifier)) =>
        val traderId = append(document, supplier, "EUTraderID")
        val taxId = text(document, traderId, "TaxReferenceNumber", identifier)
        taxId.setAttribute("issuedBy", country)
      case _ => ()
    }
  }

  private def appendSupplierBase(document: Document, parent: Element, name: Option[String], addressLines: Seq[Option[String]]): Unit = {
    val nameElement = append(document, parent, "Name")
    textInNamespace(document, nameElement, commonNamespace, "NameFree", name.map(trimBetweenWords).getOrElse(""))
    text(
      document,
      parent,
      "AddressFree",
      addressLines.flatten.map(_.trim).filter(_.nonEmpty).mkString("\n")
    )
  }

  private def trimBetweenWords(value: String): String =
    value.trim.replaceAll("\\s{1,}", " ")

  private def appendGoodsDescription(
    document: Document,
    parent: Element,
    code: String,
    subCode: Option[String],
    freeText: Option[String],
    application: SubmissionApplicationDetails
  ): Unit = {
    val goods = append(document, parent, "GoodsDescription")
    text(document, goods, "Code", code)
    subCode.filter(_.trim.nonEmpty).foreach(value => text(document, goods, "SubCode", value.trim))
    freeText.filter(_.trim.nonEmpty).foreach { value =>
      val description = text(document, goods, "FreeText", value.trim)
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
    val transaction = append(document, parent, "TransactionDescription")
    money(document, transaction, "TaxableAmount", taxableAmount, currency)
    money(document, transaction, "VATAmount", vatAmount, currency)
    val deduction = append(document, parent, "Deduction")
    money(document, deduction, "DeductibleVATAmount", deductibleVatAmount, currency)
  }

  private def money(document: Document, parent: Element, name: String, amount: BigDecimal, currency: String): Unit = {
    val element = text(document, parent, name, amount.bigDecimal.stripTrailingZeros.toPlainString)
    element.setAttribute("currency", currency.trim.toUpperCase)
  }

  private def appendDocumentCopy(document: Document, parent: Element, attachment: SubmissionAttachmentDetails): Unit = {
    val copy = append(document, parent, "DocumentCopy")
    text(document, copy, "FileType", attachmentMimeType(attachment.fileType))
    text(document, copy, "FileName", attachmentZipName(attachment))
    attachment.fileDescription
      .filter(_.trim.nonEmpty)
      .foreach(description => text(document, copy, "FileDescription", description.trim))
  }

  private def createEnvelope(
    application: SubmissionApplicationDetails,
    attachments: Seq[SubmissionAttachmentDetails],
    fiscalisXml: String,
    messageId: String,
    correlationId: String,
    submitter: SubmissionSubmitter
  ): String = {
    val document = newDocument()
    val root = createRoot(document, chrisNamespace, "ChRISEnvelope", Seq(chrisNamespace), "")
    document.appendChild(root)
    text(document, root, "EnvelopeVersion", "2.0")

    val header = append(document, root, "Header")
    text(document, header, "MessageClass", "HMRC-EUVAT-REFUND")
    text(document, header, "Qualifier", "request")
    text(document, header, "Function", "submit")
    val sender = append(document, header, "Sender")
    text(document, sender, "System", "Portal")
    text(document, sender, "CorrelatingID", correlationId)
    text(document, sender, "ReceiptDate", dateTime(LocalDateTime.now()))
    val vendor = append(document, sender, "VendorDetails")
    text(document, vendor, "URI", appConfig.chrisVendorUri)
    text(document, vendor, "Name", appConfig.chrisVendorName)
    text(document, vendor, "Product", appConfig.chrisVendorProduct)
    text(document, vendor, "Version", appConfig.chrisVendorVersion)

    val body = append(document, root, "Body")
    val request = appendInNamespace(document, body, messageNamespace, "VATRefundRequest")
    val metadata = append(document, request, "MetaData")
    text(document, metadata, "RefundPeriodEnd", date(required(application.periodEndDate, "refund period end date")))
    text(document, metadata, "MessageID", messageId)
    application.correlationId.filter(_.trim.nonEmpty).foreach(id => text(document, metadata, "CorrelationId", id))
    text(document, metadata, "Submitter", submitter.xmlValue)
    val vatDetails = append(document, metadata, "VATRegistrationDetails")
    text(document, vatDetails, "TraderVATNumber", required(application.applicantVatRegNumber, "applicant VAT registration number"))
    application.representativeId.foreach(id => text(document, vatDetails, "AgentVATNumber", id))
    val appDetails = append(document, metadata, "ApplicationDetails")
    text(document, appDetails, "ApplicationReference", required(application.applicationNumber, "application number"))
    text(document, appDetails, "Amendment", "false")
    text(document, appDetails, "RefundCountryCode", refundCountry(application))

    if (attachments.nonEmpty) {
      val attachmentList = append(document, metadata, "Attachments")
      attachments.foreach { attachment =>
        val entry = append(document, attachmentList, "Attachment")
        text(document, entry, "Size", required(attachment.fileSize, "attachment size").toString)
        text(document, entry, "Type", attachmentMimeType(attachment.fileType))
      }
    }
    text(document, metadata, "Payload", Base64.getEncoder.encodeToString(createZip(fiscalisXml, attachments)))
    serialize(document)
  }

  private def createZip(fiscalisXml: String, attachments: Seq[SubmissionAttachmentDetails]): Array[Byte] = {
    val output = new ByteArrayOutputStream()
    val zip = new ZipOutputStream(output)
    try {
      addZipEntry(zip, "message.xml", fiscalisXml.getBytes(StandardCharsets.UTF_8))
      attachments.foreach { attachment =>
        val name = attachmentZipName(attachment)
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

  private def attachmentZipName(attachment: SubmissionAttachmentDetails): String = {
    val number = required(attachment.attachmentNumber, "attachment number")
    s"${number}_${safeFileName(attachment.fileName)}"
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

  private def createRoot(
    document: Document,
    namespace: String,
    name: String,
    declaredNamespaces: Seq[String],
    prefix: String
  ): Element = {
    val element = createElement(document, namespace, name, prefix)
    declaredNamespaces.foreach { declaredNamespace =>
      val declaredPrefix =
        if (prefix.isEmpty && declaredNamespace == namespace) "" else namespacePrefixes(declaredNamespace)
      val attributeName = if (declaredPrefix.isEmpty) "xmlns" else s"xmlns:$declaredPrefix"
      element.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, attributeName, declaredNamespace)
    }
    element
  }

  private def createElement(document: Document, namespace: String, name: String, prefix: String): Element = {
    val qualifiedName = if (prefix.isEmpty) name else s"$prefix:$name"
    document.createElementNS(namespace, qualifiedName)
  }

  private def append(document: Document, parent: Element, name: String): Element = {
    val namespace = Option(parent.getNamespaceURI).getOrElse("")
    val prefix = elementPrefix(parent, namespace)
    val element = createElement(document, namespace, name, prefix)
    parent.appendChild(element)
    element
  }

  private def appendInNamespace(document: Document, parent: Element, namespace: String, name: String): Element = {
    val prefix = elementPrefix(parent, namespace)
    val element = createElement(document, namespace, name, prefix)
    if (prefix.isEmpty && Option(parent.getNamespaceURI).getOrElse("") != namespace) {
      element.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns", namespace)
    }
    parent.appendChild(element)
    element
  }

  private def elementPrefix(parent: Element, namespace: String): String =
    if (parent.getPrefix == null) ""
    else namespacePrefixes.getOrElse(namespace, throw new IllegalArgumentException(s"Unsupported XML namespace: $namespace"))

  private def text(document: Document, parent: Element, name: String, value: String): Element = {
    val element = append(document, parent, name)
    element.setTextContent(value)
    element
  }

  private def textInNamespace(document: Document, parent: Element, namespace: String, name: String, value: String): Element = {
    val element = appendInNamespace(document, parent, namespace, name)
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
