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
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.*
import org.scalatest.OptionValues
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.prop.TableDrivenPropertyChecks
import org.scalatest.prop.TableDrivenPropertyChecks.*
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.connectors.ChrisConnector
import uk.gov.hmrc.euvatrefunds.models.requests.{UpdateApplicationVersionRequest, UpdateSubmissionSuccessRequest}
import uk.gov.hmrc.euvatrefunds.models.responses.*
import uk.gov.hmrc.euvatrefunds.models.{FinalValidationError, FinalValidationException}
import uk.gov.hmrc.euvatrefunds.services.chrisUtils.{GeneratedSubmission, SchemaValidator, SubmissionMessageGenerator}
import uk.gov.hmrc.euvatrefunds.services.encryption.AesEncryption
import uk.gov.hmrc.http.{HeaderCarrier, HttpResponse}

import java.time.LocalDateTime
import scala.concurrent.{ExecutionContext, Future}

class SubmitApplicationServiceSpec extends AnyWordSpec with Matchers with MockitoSugar with ScalaFutures with OptionValues {

  implicit private val ec: ExecutionContext = ExecutionContext.global
  implicit private val hc: HeaderCarrier = HeaderCarrier()

  private val applicationId = 123L
  private val application = SubmissionApplicationDetails(
    applicationId              = applicationId,
    applicationNumber          = Some("GB12345"),
    refundingCountryCode       = Some("DE"),
    applicationVersion         = None,
    periodStartDate            = None,
    periodEndDate              = None,
    applicantVatRegNumber      = Some("123456789"),
    applicantEmailAddress      = None,
    applicantTelephoneNumber   = None,
    representativeId           = None,
    representativeIdType       = None,
    representativeCountry      = None,
    representativeEmailAddress = None,
    representativeTelephoneNum = None,
    applicationLanguage        = None,
    bankAccountOwnerName       = None,
    bankAccountOwnerType       = None,
    ibanCode                   = None,
    bicCode                    = None,
    bankAccountCurrencyCode    = None,
    businessActivityCode1      = None,
    businessActivityCode2      = None,
    businessActivityCode3      = None,
    messageId                  = Some("Message-123"),
    correlationId              = None,
    cipherText                 = None,
    encryptionStatus           = None,
    updateSeqNumber            = 2,
    applicationStatus          = Option("D"),
    submissionStatus           = None
  )
  private val imports = List(
    SubmissionImportationDetails(None, Some("1"), None, None, None, None, None, None, None, None, None, None, None, None, None, None, None)
  )
  private val purchases = List(
    SubmissionPurchaseDetails(None, Some("1"), None, None, None, None, None, None, None, None, None, None, None, None, None, None, None)
  )
  private val attachments = List(SubmissionAttachmentDetails(Some(1), Some("invoice.pdf"), Some("application/pdf"), None, Some(3), Some("UEZERg==")))
  private val submissionResponse = GetApplicationForSubmissionResponse(List(application), imports, purchases, attachments)
  private val applicationVersion = LocalDateTime.parse("2026-01-02T03:04:05")
  private val submissionDateTime = LocalDateTime.parse("2026-01-03T04:05:06")
  private val generated = GeneratedSubmission("fiscalis-xml", "envelope-xml", "correlation-id")
  private val applicantFacts = TraderKnownFactsResponse(123456789)

  private case class Harness(
    service: SubmitApplicationService,
    candeService: EuVatCandeService,
    cacheService: EuVatCacheService,
    chrisConnector: ChrisConnector,
    generator: SubmissionMessageGenerator,
    validator: SchemaValidator,
    aesEncryption: AesEncryption,
    finalValidation: FinalValidationService
  )

  private def harness(
    applicantKnownFacts: Option[TraderKnownFactsResponse] = Some(applicantFacts),
    exemptApplicantVrn: Boolean = false
  ): Harness = {
    val candeService = mock[EuVatCandeService]
    val cacheService = mock[EuVatCacheService]
    val chrisConnector = mock[ChrisConnector]
    val generator = mock[SubmissionMessageGenerator]
    val validator = mock[SchemaValidator]
    val aesEncryption = mock[AesEncryption]
    val finalValidation = mock[FinalValidationService]
    val exemptVrnConfig = if (exemptApplicantVrn) """["123456789"]""" else "[]"
    val configuration = Configuration(
      ConfigFactory.parseString(
        s"""
          |appName = euvat-refunds
          |chris.exemptVatRegistrationNumbers = $exemptVrnConfig
          |""".stripMargin
      )
    )
    val originatingCountry = if (exemptApplicantVrn) "GB" else "XI"
    val service = new SubmitApplicationService(
      candeService,
      cacheService,
      chrisConnector,
      generator,
      validator,
      aesEncryption,
      finalValidation,
      new AppConfig(configuration)
    )

    when(finalValidation.validate(any(), any(), any(), any())).thenReturn(Right(()))
    when(candeService.getApplicationForSubmission(applicationId)(hc))
      .thenReturn(Future.successful(submissionResponse))
    when(cacheService.retrieveTraderKnownFacts("123456789")(hc))
      .thenReturn(Future.successful(applicantKnownFacts))
    when(candeService.updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc))
      .thenReturn(Future.successful(UpdateApplicationVersionResponse(applicationVersion, 3)))
    when(candeService.getSubmissionDateTime(applicationId)(hc))
      .thenReturn(Future.successful(SubmissionDateResponse(submissionDateTime.toString)))
    when(
      generator.generate(
        application,
        applicationVersion,
        applicantKnownFacts,
        None,
        imports,
        purchases,
        attachments,
        originatingCountry
      )
    ).thenReturn(generated)

    Harness(service, candeService, cacheService, chrisConnector, generator, validator, aesEncryption, finalValidation)
    when(chrisConnector.submitEnvelope(generated.envelopeXml, generated.correlationId)(hc))
      .thenReturn(Future.successful(HttpResponse(200)))

    val updateSubmissionSuccessRequest = UpdateSubmissionSuccessRequest(
      applicationId        = applicationId,
      applicationStatus    = application.applicationStatus.value,
      submitterId          = "na",
      submitterType        = "na",
      updateSequenceNumber = 3
    )
    when(candeService.updateSubmissionSuccess(updateSubmissionSuccessRequest)(hc))
      .thenReturn(Future.successful(UpdateSubmissionSuccessResponse(4)))

    Harness(service, candeService, cacheService, chrisConnector, generator, validator, aesEncryption, finalValidation)
  }

  "SubmitApplicationService.submit" should {
    "use the submission aggregate for generation, validate both XML documents, and return success" in {
      val h = harness()

      val result = h.service.submit(applicationId, "VatRegNo", "123456789").futureValue

      result shouldBe SubmitApplicationResponse("GB12345", submissionDateTime, 4)
      val submissionOrder = org.mockito.Mockito.inOrder(h.chrisConnector, h.candeService)
      submissionOrder.verify(h.chrisConnector).submitEnvelope(generated.envelopeXml, generated.correlationId)(hc)
      submissionOrder
        .verify(h.candeService)
        .updateSubmissionSuccess(
          UpdateSubmissionSuccessRequest(applicationId, "D", "na", "na", 3)
        )(hc)
      submissionOrder.verify(h.candeService).getSubmissionDateTime(applicationId)(hc)
      verify(h.candeService).getApplicationForSubmission(applicationId)(hc)
      verify(h.candeService).updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc)
      verify(h.finalValidation).validate(application, purchases, imports, applicantFacts)
      verify(h.candeService).updateSubmissionSuccess(
        UpdateSubmissionSuccessRequest(applicationId, "D", "na", "na", 3)
      )(hc)
      verify(h.generator).generate(
        application,
        applicationVersion,
        Some(applicantFacts),
        None,
        imports,
        purchases,
        attachments,
        "XI"
      )
      verify(h.validator).validateFiscalis(generated.fiscalisXml)
      verify(h.validator).validateEnvelope(generated.envelopeXml)
      verify(h.candeService).getSubmissionDateTime(applicationId)(hc)
      verify(h.aesEncryption, never()).decrypt(any[String])
    }

    "decrypt encrypted bank details before generating the submission XML" in {
      val encryptedApplication = application.copy(
        ibanCode         = Some("encrypted-iban"),
        bicCode          = Some("encrypted-bic"),
        cipherText       = Some("encrypted-cipher-text"),
        encryptionStatus = Some("E")
      )
      val decryptedApplication = encryptedApplication.copy(
        ibanCode         = Some("GB00TESTIBANXX"),
        bicCode          = Some("TESTBIC"),
        cipherText       = Some("knowntext"),
        encryptionStatus = Some("M")
      )
      val h = harness()

      when(h.candeService.getApplicationForSubmission(applicationId)(hc))
        .thenReturn(Future.successful(submissionResponse.copy(applicationDetails = List(encryptedApplication))))
      when(h.aesEncryption.decrypt("encrypted-iban")).thenReturn("GB00TESTIBANXX")
      when(h.aesEncryption.decrypt("encrypted-bic")).thenReturn("TESTBIC")
      when(h.aesEncryption.decrypt("encrypted-cipher-text")).thenReturn("knowntext")
      when(
        h.generator.generate(
          decryptedApplication,
          applicationVersion,
          Some(applicantFacts),
          None,
          imports,
          purchases,
          attachments,
          "XI"
        )
      ).thenReturn(generated)

      h.service.submit(applicationId, "VatRegNo", "123456789").futureValue shouldBe
        SubmitApplicationResponse("GB12345", submissionDateTime, 4)

      verify(h.aesEncryption).decrypt("encrypted-iban")
      verify(h.aesEncryption).decrypt("encrypted-bic")
      verify(h.aesEncryption).decrypt("encrypted-cipher-text")
      verify(h.generator).generate(
        decryptedApplication,
        applicationVersion,
        Some(applicantFacts),
        None,
        imports,
        purchases,
        attachments,
        "XI"
      )
    }

    "stop processing if encrypted bank details cannot be decrypted" in {
      val encryptedApplication = application.copy(
        ibanCode         = Some("invalid-ciphertext"),
        encryptionStatus = Some("E")
      )
      val h = harness()
      val decryptionFailure = new IllegalArgumentException("Invalid encrypted value")

      when(h.candeService.getApplicationForSubmission(applicationId)(hc))
        .thenReturn(Future.successful(submissionResponse.copy(applicationDetails = List(encryptedApplication))))
      when(h.aesEncryption.decrypt("invalid-ciphertext")).thenThrow(decryptionFailure)

      h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue shouldBe decryptionFailure

      verify(h.candeService, never()).updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc)
      verify(h.generator, never()).generate(
        any[SubmissionApplicationDetails],
        any[LocalDateTime],
        any[Option[TraderKnownFactsResponse]],
        any[Option[TraderKnownFactsResponse]],
        any[List[SubmissionImportationDetails]],
        any[List[SubmissionPurchaseDetails]],
        any[List[SubmissionAttachmentDetails]],
        any[String]
      )
    }

    "reject an unsupported bank details encryption status" in {
      val applicationWithUnsupportedStatus = application.copy(encryptionStatus = Some("X"))
      val h = harness()

      when(h.candeService.getApplicationForSubmission(applicationId)(hc))
        .thenReturn(Future.successful(submissionResponse.copy(applicationDetails = List(applicationWithUnsupportedStatus))))

      val failure = h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue

      failure            shouldBe a[IllegalStateException]
      failure.getMessage shouldBe "Unsupported bank-details encryption status: X"
      verify(h.candeService, never()).updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc)
    }

    "fail when submission data retrieval fails" in {
      val h = harness()
      val retrievalFailure = new IllegalStateException("Application retrieval failed")
      when(h.candeService.getApplicationForSubmission(applicationId)(hc))
        .thenReturn(Future.failed(retrievalFailure))

      h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue shouldBe retrievalFailure
      verify(h.candeService, never()).updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc)
      verify(h.candeService, never()).getSubmissionDateTime(applicationId)(hc)
    }

    "fail when the retrieved aggregate does not contain the requested application" in {
      val h = harness()
      val response = submissionResponse.copy(applicationDetails = List(application.copy(applicationId = applicationId + 1)))
      when(h.candeService.getApplicationForSubmission(applicationId)(hc)).thenReturn(Future.successful(response))

      val failure = h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue

      failure            shouldBe a[IllegalStateException]
      failure.getMessage shouldBe s"Application not found: $applicationId"
      verify(h.cacheService, never()).retrieveTraderKnownFacts("123456789")(hc)
      verify(h.candeService, never()).updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc)
    }

    "fail when the application number or applicant VRN is missing" in {
      val invalidApplications = Seq(
        application.copy(applicationNumber = Some(" ")) -> "Missing required application number",
        application.copy(applicantVatRegNumber = None)  -> "Missing required applicant VAT registration number"
      )

      invalidApplications.foreach { case (invalidApplication, expectedMessage) =>
        val h = harness()
        val response = submissionResponse.copy(applicationDetails = List(invalidApplication))
        when(h.candeService.getApplicationForSubmission(applicationId)(hc)).thenReturn(Future.successful(response))

        val failure = h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue

        failure            shouldBe a[IllegalStateException]
        failure.getMessage shouldBe expectedMessage
        verify(h.candeService, never()).updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc)
      }
    }

    "reject known-facts lookups when the authenticated applicant identifier does not match" in {
      Seq(
        "Other"    -> "123456789",
        "VatRegNo" -> "987654321"
      ).foreach { case (identifierName, identifierValue) =>
        val h = harness()

        val failure = h.service.submit(applicationId, identifierName, identifierValue).failed.futureValue

        failure.getMessage shouldBe
          "Known-facts lookup for an applicant VRN other than the authenticated VRN is not supported by rds-datacache-proxy"
        verify(h.cacheService, never()).retrieveTraderKnownFacts("123456789")(hc)
        verify(h.candeService, never()).updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc)
      }
    }

    "fail when the authenticated applicant cannot retrieve an application's agent known facts" in {
      val h = harness()
      val applicationWithAgent = application.copy(representativeId = Some("987654321"))
      val response = submissionResponse.copy(applicationDetails = List(applicationWithAgent))
      when(h.candeService.getApplicationForSubmission(applicationId)(hc)).thenReturn(Future.successful(response))

      val failure = h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue

      failure.getMessage shouldBe
        "Known-facts lookup for the agent VRN is not supported by rds-datacache-proxy for this authenticated applicant"
      verify(h.cacheService).retrieveTraderKnownFacts("123456789")(hc)
      verify(h.cacheService, never()).retrieveTraderKnownFacts("987654321")(hc)
      verify(h.candeService, never()).updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc)
    }

    "use GB as the originating country for an exempt applicant VRN" in {
      val facts = TraderKnownFactsResponse(123456789, traderName = Some("Applicant"))
      val h = harness(applicantKnownFacts = Some(facts), exemptApplicantVrn = true)

      h.service.submit(applicationId, "VatRegNo", "123456789").futureValue shouldBe
        SubmitApplicationResponse("GB12345", submissionDateTime, 4)

      verify(h.cacheService).retrieveTraderKnownFacts("123456789")(hc)
      verify(h.generator).generate(
        application,
        applicationVersion,
        Some(facts),
        None,
        imports,
        purchases,
        attachments,
        "GB"
      )
    }

    "fail when message generation throws" in {
      val h = harness()
      val generationFailure = new IllegalStateException("Message generation failed")
      doThrow(generationFailure)
        .when(h.generator)
        .generate(
          application,
          applicationVersion,
          Some(applicantFacts),
          None,
          imports,
          purchases,
          attachments,
          "XI"
        )

      h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue shouldBe generationFailure
      verify(h.candeService, never()).getSubmissionDateTime(applicationId)(hc)
    }

    "fail and not return success when Fiscalis XSD validation fails" in {
      val h = harness()
      val validationFailure = new IllegalStateException("Invalid Fiscalis XML")
      doThrow(validationFailure).when(h.validator).validateFiscalis(generated.fiscalisXml)

      h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue shouldBe validationFailure
      verify(h.validator, never()).validateEnvelope(any[String])
      verify(h.candeService, never()).getSubmissionDateTime(applicationId)(hc)
    }

    "fail and not return success when envelope XSD validation fails" in {
      val h = harness()
      val validationFailure = new IllegalStateException("Invalid envelope XML")
      doThrow(validationFailure).when(h.validator).validateEnvelope(generated.envelopeXml)

      h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue shouldBe validationFailure
      verify(h.candeService, never()).getSubmissionDateTime(applicationId)(hc)
    }

    "fail when application version update fails" in {
      val h = harness()
      val updateFailure = new IllegalStateException("Application version update failed")
      when(h.candeService.updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc))
        .thenReturn(Future.failed(updateFailure))

      h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue shouldBe updateFailure
      verify(h.generator, never()).generate(
        any[SubmissionApplicationDetails],
        any[LocalDateTime],
        any[Option[TraderKnownFactsResponse]],
        any[Option[TraderKnownFactsResponse]],
        any[List[SubmissionImportationDetails]],
        any[List[SubmissionPurchaseDetails]],
        any[List[SubmissionAttachmentDetails]],
        any[String]
      )
    }

    "fail when submission date retrieval fails" in {
      val h = harness()
      val dateFailure = new IllegalStateException("Submission date retrieval failed")
      when(h.candeService.getSubmissionDateTime(applicationId)(hc)).thenReturn(Future.failed(dateFailure))

      h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue shouldBe dateFailure
    }

    "stop with a FinalValidationException before any update when final validation fails" in {
      val h = harness()
      when(h.finalValidation.validate(any(), any(), any(), any())).thenReturn(Left(FinalValidationError.AlreadySubmitted))

      h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue shouldBe
        FinalValidationException(FinalValidationError.AlreadySubmitted)

      verify(h.candeService, never()).updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc)
      verify(h.validator, never()).validateFiscalis(any[String])
      verify(h.candeService, never()).getSubmissionDateTime(applicationId)(hc)
    }

    "fail before final validation when applicant known facts are not found" in {
      val h = harness(applicantKnownFacts = None)

      h.service.submit(applicationId, "VatRegNo", "123456789").failed.futureValue.getMessage shouldBe
        "Missing required applicant known facts"

      verify(h.finalValidation, never()).validate(any(), any(), any(), any())
      verify(h.candeService, never()).updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, 2))(hc)
    }

    "succeed when ChRIS submission returns status >= 200 and <= 207" in {
      forAll(Table("ChRIS status", 200 to 207: _*)) { status =>
        val h = harness()
        when(h.chrisConnector.submitEnvelope(any(), any())(any())).thenReturn(Future.successful(HttpResponse(status)))

        val result = h.service.submit(applicationId, "VatRegNo", "123456789").futureValue
        result shouldBe SubmitApplicationResponse(application.applicationNumber.value, submissionDateTime, 4)
      }
    }

    "fail when ChRIS submission returns status < 200" in {
      forAll(Table("ChRIS status", 0 until 200: _*)) { status =>
        val h = harness()
        when(h.chrisConnector.submitEnvelope(any(), any())(any())).thenReturn(Future.successful(HttpResponse(status)))

        val result = the[Exception] thrownBy h.service.submit(applicationId, "VatRegNo", "123456789").futureValue
        result.getMessage should include(s"ChRIS submission failed for applicationId: $applicationId")
      }
    }

    "fail when ChRIS submission returns status > 207" in {
      forAll(Table("ChRIS status", 208 to 599: _*)) { status =>
        val h = harness()
        when(h.chrisConnector.submitEnvelope(any(), any())(any())).thenReturn(Future.successful(HttpResponse(status)))

        val result = the[Exception] thrownBy h.service.submit(applicationId, "VatRegNo", "123456789").futureValue
        result.getMessage should include(s"ChRIS submission failed for applicationId: $applicationId")
      }
    }

    "fail when ChRIS submission fails" in {
      val h = harness()
      val errorMessage = "ChRIS submission failed"
      val error = new RuntimeException(errorMessage)
      when(h.chrisConnector.submitEnvelope(any(), any())(any())).thenReturn(Future.failed(error))

      val result = the[Exception] thrownBy h.service.submit(applicationId, "VatRegNo", "123456789").futureValue
      result.getMessage should include(errorMessage)
    }

    "fail when update submission success fails" in {
      val h = harness()
      val errorMessage = "Submission success update failed"
      val error = new RuntimeException(errorMessage)
      when(h.candeService.updateSubmissionSuccess(any())(any())).thenReturn(Future.failed(error))

      val result = the[Exception] thrownBy h.service.submit(applicationId, "VatRegNo", "123456789").futureValue
      result.getMessage should include(errorMessage)
    }
  }
}
