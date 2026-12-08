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

import play.api.Logging
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.models.responses.{SubmissionApplicationDetails, TraderKnownFactsResponse}
import uk.gov.hmrc.euvatrefunds.models.FinalValidationResult
import uk.gov.hmrc.euvatrefunds.models.FinalValidationResult.*
import uk.gov.hmrc.http.HeaderCarrier

import java.time.LocalDate
import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

@Singleton
class FinalValidationService @Inject() (
  candeService: EuVatCandeService,
  cacheService: EuVatCacheService,
  appConfig: AppConfig
)(implicit ec: ExecutionContext)
    extends Logging {

  private val singleMarketEarliestDate: LocalDate = LocalDate.of(2021, 1, 1)
  private val exemptPeriodStart: LocalDate = LocalDate.of(2020, 1, 1)
  private val exemptPeriodEnd: LocalDate = LocalDate.of(2020, 12, 31)
  private val helpdeskTraderPrefix: String = "helpdeskvrn"

  def validate(applicationId: Long)(implicit hc: HeaderCarrier): Future[FinalValidationResult] =
    candeService.getApplicationForSubmission(applicationId).flatMap { submission =>
      submission.applicationDetails.headOption match {
        case Some(details) => validate(applicationId, details)
        case None          => Future.failed(new IllegalStateException(s"No application details returned for applicationId: $applicationId"))
      }
    }

  def validate(applicationId: Long, details: SubmissionApplicationDetails)(implicit hc: HeaderCarrier): Future[FinalValidationResult] =
    details.applicantVatRegNumber.map(normaliseVrn).filter(_.nonEmpty) match {
      case None =>
        Future.failed(new IllegalStateException(s"No applicant VRN for applicationId: $applicationId"))

      case Some(vrn) =>
        cacheService
          .retrieveTraderKnownFacts(vrn)
          .flatMap { knownFacts =>
            val singleMarket = knownFacts.singleMarketIndicator.contains(1)
            val startDate = details.periodStartDate.map(_.toLocalDate)
            val endDate = details.periodEndDate.map(_.toLocalDate)

            checkEligibility(vrn, singleMarket, startDate, endDate) match {
              case Some(failure) => Future.successful(failure)
              case None =>
                checkCounts(applicationId).flatMap {
                  case Some(failure) => Future.successful(failure)
                  case None =>
                    checkNotAlreadySubmitted(applicationId).map {
                      case Some(failure) => failure
                      case None =>
                        checkBrexitDates(singleMarket, startDate, endDate)
                          .orElse(checkHelpdesk(vrn, knownFacts))
                          .orElse(checkMissingTrader(knownFacts))
                          .getOrElse(Passed)
                    }
                }
            }
          }
          .map { result =>
            if (result != Passed) logger.warn(s"Final validation failed for applicationId: $applicationId - ${result.check} ${result.code}")
            result
          }
    }

  // F7.4(a) - Single Market path OR Exempt GB path
  private[services] def checkEligibility(
    vrn: String,
    singleMarket: Boolean,
    startDate: Option[LocalDate],
    endDate: Option[LocalDate]
  ): Option[FinalValidationResult] =
    (startDate, endDate) match {
      case (Some(start), Some(end)) if !start.isAfter(end) =>
        val singleMarketPath =
          singleMarket && !start.isBefore(singleMarketEarliestDate) && !end.isBefore(singleMarketEarliestDate)
        val exemptGbPath =
          isExemptVrn(vrn) && isInExemptPeriod(start) && isInExemptPeriod(end)

        if (singleMarketPath || exemptGbPath) None else Some(NotEligible)

      case _ => Some(NotEligible)
    }

  // F7.4(b) - at least one purchase or import is required and attachments are optional
  private def checkCounts(applicationId: Long)(implicit hc: HeaderCarrier): Future[Option[FinalValidationResult]] =
    candeService.getApplicationCounts(applicationId).map { counts =>
      if (counts.purchaseCount + counts.importCount >= 1) None else Some(NoPurchaseOrImport)
    }

  // F7.4(c) - submissionStatus must be empty or null
  private def checkNotAlreadySubmitted(applicationId: Long)(implicit hc: HeaderCarrier): Future[Option[FinalValidationResult]] =
    candeService.getApplicationHeader(applicationId).flatMap { response =>
      response.applicationHeader match {
        case header :: Nil =>
          Future.successful(if (header.submissionStatus.exists(_.trim.nonEmpty)) Some(AlreadySubmitted) else None)
        case Nil =>
          Future.failed(new IllegalStateException(s"No application header returned for applicationId: $applicationId"))
        case _ =>
          Future.failed(new IllegalStateException(s"More than one application header returned for applicationId: $applicationId"))
      }
    }

  // F7.4(d) - both dates before lastVatReturnDate, bypassed for Single Market traders
  private[services] def checkBrexitDates(
    singleMarket: Boolean,
    startDate: Option[LocalDate],
    endDate: Option[LocalDate]
  ): Option[FinalValidationResult] =
    if (singleMarket) None
    else if (!startDate.exists(_.isBefore(appConfig.lastVatReturnDate))) Some(PeriodStartAfterBrexit)
    else if (!endDate.exists(_.isBefore(appConfig.lastVatReturnDate))) Some(PeriodEndAfterBrexit)
    else None

  // F7.4(e) - help desk trader name or VRN in the configured list
  private[services] def checkHelpdesk(vrn: String, knownFacts: TraderKnownFactsResponse): Option[FinalValidationResult] = {
    val helpdeskName = knownFacts.traderName.exists(_.trim.toLowerCase.startsWith(helpdeskTraderPrefix))
    val helpdeskVrn = appConfig.helpdeskVrns.map(normaliseVrn).contains(vrn)

    if (helpdeskName || helpdeskVrn) Some(HelpdeskVrn) else None
  }

  // F7.4(f) - check missing trader indicator
  private[services] def checkMissingTrader(knownFacts: TraderKnownFactsResponse): Option[FinalValidationResult] = {
    if (knownFacts.missingTraderIndicator.exists(_.trim.equalsIgnoreCase("Y"))) Some(MissingTrader) else None
  }

  private def isExemptVrn(vrn: String): Boolean =
    (appConfig.refundCanCreateVrns ++ appConfig.refundCanAmendVrns).map(normaliseVrn).contains(vrn)

  private def isInExemptPeriod(date: LocalDate): Boolean =
    !date.isBefore(exemptPeriodStart) && !date.isAfter(exemptPeriodEnd)

  private def normaliseVrn(vrn: String): String = vrn.filter(_.isDigit)
}
