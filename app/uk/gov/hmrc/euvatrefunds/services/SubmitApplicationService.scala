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

import com.google.inject.Inject
import play.api.Logging
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.connectors.ChrisConnector
import uk.gov.hmrc.euvatrefunds.models.SubmissionSubmitter
import uk.gov.hmrc.euvatrefunds.models.requests.{UpdateApplicationDetailsRequest, UpdateApplicationVersionRequest, UpdateSubmissionSuccessRequest}
import uk.gov.hmrc.euvatrefunds.models.responses.*
import uk.gov.hmrc.euvatrefunds.models.{FinalValidationError, FinalValidationException}
import uk.gov.hmrc.euvatrefunds.services.chrisUtils.{SchemaValidator, SubmissionMessageGenerator}
import uk.gov.hmrc.euvatrefunds.services.encryption.AesEncryption
import uk.gov.hmrc.http.{HeaderCarrier, HttpResponse}

import java.time.LocalDateTime
import scala.concurrent.{ExecutionContext, Future}

class SubmitApplicationService @Inject() (
  candeService: EuVatCandeService,
  cacheService: EuVatCacheService,
  chrisConnector: ChrisConnector,
  messageGenerator: SubmissionMessageGenerator,
  schemaValidator: SchemaValidator,
  aesEncryption: AesEncryption,
  finalValidationService: FinalValidationService,
  appConfig: AppConfig
)(implicit ec: ExecutionContext)
    extends Logging {

  private case class ApplicationSubmissionData(
    originalApplication: SubmissionApplicationDetails,
    application: SubmissionApplicationDetails,
    imports: List[SubmissionImportationDetails],
    purchases: List[SubmissionPurchaseDetails],
    attachments: List[SubmissionAttachmentDetails]
  )

  def submit(
    applicationId: Long,
    identifierName: String,
    identifierValue: String,
    submitter: SubmissionSubmitter
  )(implicit hc: HeaderCarrier): Future[SubmitApplicationResponse] =
    for {
      submissionData <- getApplication(applicationId)
      application = submissionData.application
      updateDetailsRequest <- createUpdateApplicationDetailsRequest(submissionData.originalApplication)
      applicationNumber    <- required(application.applicationNumber, "application number")
      applicantVrn         <- required(application.applicantVatRegNumber, "applicant VAT registration number")
      applicantKnownFacts  <- retrieveApplicantFacts(identifierName, identifierValue, applicantVrn)
      knownFacts           <- required(applicantKnownFacts, "applicant known facts")
      _                    <- finalValidation(submissionData, knownFacts)
      agentKnownFacts      <- retrieveAgentFacts(application, identifierName, identifierValue)
      version              <- candeService.updateApplicationVersion(UpdateApplicationVersionRequest(applicationId, application.updateSeqNumber))
      generated = messageGenerator.generate(
                    application,
                    version.applicationVersion,
                    applicantKnownFacts,
                    agentKnownFacts,
                    submissionData.imports,
                    submissionData.purchases,
                    submissionData.attachments,
                    if (appConfig.exemptVatRegistrationNumbers.contains(applicantVrn)) "GB" else "XI",
                    submitter
                  )
      _ =
        if (appConfig.validateSubmissionXml) {
          schemaValidator.validateFiscalis(generated.fiscalisXml)
          schemaValidator.validateEnvelope(generated.envelopeXml)
        }
      submissionResponse <- chrisConnector.submitEnvelope(generated.envelopeXml, generated.correlationId)
      updateResponse     <- handleChrisResponse(application, version.updateSequenceNumber, submissionResponse)
      encryptionStatusResponse <- candeService.updateEncryptionStatus(
                                    updateDetailsRequest.copy(updateSequenceNumber = updateResponse.updateSequenceNumber),
                                    application.ibanCode,
                                    application.bicCode
                                  )
      submissionDate <- candeService.getSubmissionDateTime(applicationId)
    } yield SubmitApplicationResponse(
      applicationNumber,
      LocalDateTime.parse(submissionDate.submissionDate),
      encryptionStatusResponse.updateSequenceNumber
    )

  private def getApplication(applicationId: Long)(implicit hc: HeaderCarrier): Future[ApplicationSubmissionData] =
    candeService.getApplicationForSubmission(applicationId).flatMap { response =>
      response.applicationDetails.find(_.applicationId == applicationId) match {
        case Some(application) =>
          Future.successful(
            ApplicationSubmissionData(
              originalApplication = application,
              application         = decryptBankDetails(application),
              imports             = response.importationDetails,
              purchases           = response.purchaseDetails,
              attachments         = response.attachmentDetails
            )
          )
        case None => Future.failed(new IllegalStateException(s"Application not found: $applicationId"))
      }
    }

  // F7.4 - runs on the F7.3 data and Known Facts already loaded, before anything is written or sent to ChRIS
  private def finalValidation(submissionData: ApplicationSubmissionData, knownFacts: TraderKnownFactsResponse): Future[Unit] =
    finalValidationService.validate(submissionData.application, submissionData.purchases, submissionData.imports, knownFacts) match {
      case Right(_)    => Future.unit
      case Left(error) => Future.failed(FinalValidationException(error))
    }

  private def createUpdateApplicationDetailsRequest(
    application: SubmissionApplicationDetails
  ): Future[UpdateApplicationDetailsRequest] =
    for {
      applicationLanguage <- required(application.applicationLanguage, "application language")
      refundingCountry    <- required(application.refundingCountryCode, "refunding country")
      periodStartDate     <- required(application.periodStartDate, "refund period start date")
      periodEndDate       <- required(application.periodEndDate, "refund period end date")
      applicantEmail      <- required(application.applicantEmailAddress, "applicant email address")
    } yield UpdateApplicationDetailsRequest(
      applicationId              = application.applicationId,
      applicationLanguage        = applicationLanguage,
      refundingCountry           = refundingCountry,
      periodStartDate            = periodStartDate,
      periodEndDate              = periodEndDate,
      applicantEmailAddress      = applicantEmail,
      applicantPhoneNumber       = application.applicantTelephoneNumber,
      representativeCountry      = application.representativeCountry,
      representativeEmailAddress = application.representativeEmailAddress,
      representativePhoneNumber  = application.representativeTelephoneNum,
      bankAccountOwnerName       = application.bankAccountOwnerName,
      bankAccountOwnerType       = application.bankAccountOwnerType,
      ibanCode                   = application.ibanCode,
      bicCode                    = application.bicCode,
      bankAccountCurrencyCode    = application.bankAccountCurrencyCode,
      businessActivityCode2      = application.businessActivityCode2,
      businessActivityCode3      = application.businessActivityCode3,
      cipherText                 = application.cipherText,
      encryptionStatus           = application.encryptionStatus,
      updateSequenceNumber       = application.updateSeqNumber
    )

  private def decryptBankDetails(application: SubmissionApplicationDetails): SubmissionApplicationDetails =
    application.encryptionStatus match {
      case Some("E") =>
        application.copy(
          ibanCode         = application.ibanCode.map(aesEncryption.decrypt),
          bicCode          = application.bicCode.map(aesEncryption.decrypt),
          cipherText       = application.cipherText.map(aesEncryption.decrypt),
          encryptionStatus = Some("M")
        )
      case Some("M") | None => application
      case Some(status)     => throw new IllegalStateException(s"Unsupported bank-details encryption status: $status")
    }

  private def retrieveApplicantFacts(
    identifierName: String,
    identifierValue: String,
    applicantVrn: String
  )(implicit hc: HeaderCarrier): Future[Option[TraderKnownFactsResponse]] =
    if (identifierName.equalsIgnoreCase("VatRegNo") && identifierValue == applicantVrn) {
      cacheService.retrieveTraderKnownFacts(applicantVrn)
    } else {
      Future.failed(
        new IllegalStateException(
          "Known-facts lookup for an applicant VRN other than the authenticated VRN is not supported by rds-datacache-proxy"
        )
      )
    }

  private def retrieveAgentFacts(
    application: SubmissionApplicationDetails,
    identifierName: String,
    identifierValue: String
  )(implicit hc: HeaderCarrier): Future[Option[TraderKnownFactsResponse]] =
    application.representativeId match {
      case None => Future.successful(None)
      case Some(agentVrn) if identifierName.toLowerCase.contains("agent") && identifierValue == agentVrn =>
        cacheService.retrieveTraderKnownFacts(agentVrn)
      case Some(_) =>
        Future.failed(
          new IllegalStateException(
            "Known-facts lookup for the agent VRN is not supported by rds-datacache-proxy for this authenticated applicant"
          )
        )
    }

  private def required[A](value: Option[A], description: String): Future[A] =
    value
      .filter {
        case string: String => string.trim.nonEmpty
        case _              => true
      }
      .map(Future.successful)
      .getOrElse(Future.failed(new IllegalStateException(s"Missing required $description")))

  private def handleChrisResponse(
    application: SubmissionApplicationDetails,
    updateSequenceNumber: Int,
    submissionResponse: HttpResponse
  )(implicit hc: HeaderCarrier) = {
    val applicationId = application.applicationId
    if (submissionResponse.status >= 200 && submissionResponse.status <= 207) {
      createUpdateSubmissionSuccessRequest(application, updateSequenceNumber) match {
        case None =>
          Future.failed(new RuntimeException("Failed to create UpdateSubmissionSuccessRequest"))
        case Some(request) =>
          candeService.updateSubmissionSuccess(request)
      }
    } else {
      logger.error(s"ChRIS submission failed with status:${submissionResponse.status} for applicationId: $applicationId")
      Future.failed(new RuntimeException(s"ChRIS submission failed for applicationId: $applicationId"))
    }
  }

  private def createUpdateSubmissionSuccessRequest(
    application: SubmissionApplicationDetails,
    updateSequenceNumber: Int
  ): Option[UpdateSubmissionSuccessRequest] = {
    application.applicationStatus.map { applicationStatus =>
      UpdateSubmissionSuccessRequest(
        applicationId        = application.applicationId,
        applicationStatus    = applicationStatus,
        submitterId          = "na",
        submitterType        = "na",
        updateSequenceNumber = updateSequenceNumber
      )
    }
  }
}
