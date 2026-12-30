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
import uk.gov.hmrc.euvatrefunds.models.FinalValidationError
import uk.gov.hmrc.euvatrefunds.models.FinalValidationError.*
import uk.gov.hmrc.euvatrefunds.models.responses.{SubmissionApplicationDetails, SubmissionImportationDetails, SubmissionPurchaseDetails, TraderKnownFactsResponse}

import java.time.LocalDate
import javax.inject.{Inject, Singleton}

@Singleton
class FinalValidationService @Inject() (appConfig: AppConfig) extends Logging {

  private val singleMarketEarliestDate: LocalDate = LocalDate.of(2021, 1, 1)
  private val exemptPeriodStart: LocalDate = LocalDate.of(2020, 1, 1)
  private val exemptPeriodEnd: LocalDate = LocalDate.of(2020, 12, 31)
  private val helpdeskTraderPrefix: String = "helpdeskvrn"

  def validate(
    application: SubmissionApplicationDetails,
    purchases: List[SubmissionPurchaseDetails],
    imports: List[SubmissionImportationDetails],
    knownFacts: TraderKnownFactsResponse
  ): Either[FinalValidationError, Unit] = {
    val vrn = application.applicantVatRegNumber.map(normaliseVrn).getOrElse("")
    val singleMarket = knownFacts.singleMarketIndicator.contains(1)
    val startDate = application.periodStartDate.map(_.toLocalDate)
    val endDate = application.periodEndDate.map(_.toLocalDate)

    val failure =
      checkEligibility(vrn, singleMarket, startDate, endDate)
        .orElse(checkCounts(purchases, imports))
        .orElse(checkNotAlreadySubmitted(application))
        .orElse(checkBrexitDates(singleMarket, startDate, endDate))
        .orElse(checkHelpdesk(vrn, knownFacts))
        .orElse(checkMissingTrader(knownFacts))

    failure.foreach(error => logger.warn(s"Final validation failed for applicationId: ${application.applicationId} - ${error.check} ${error.code}"))
    failure.toLeft(())
  }

  // F7.4(a) - Single Market path OR Exempt GB path
  private[services] def checkEligibility(
    vrn: String,
    singleMarket: Boolean,
    startDate: Option[LocalDate],
    endDate: Option[LocalDate]
  ): Option[FinalValidationError] =
    (startDate, endDate) match {
      case (Some(start), Some(end)) if !start.isAfter(end) =>
        val singleMarketPath = singleMarket && !start.isBefore(singleMarketEarliestDate) && !end.isBefore(singleMarketEarliestDate)
        val exemptGbPath = isExemptVrn(vrn) && isInExemptPeriod(start) && isInExemptPeriod(end)

        if (singleMarketPath || exemptGbPath) None else Some(NotEligible)

      case _ => Some(NotEligible)
    }

  // F7.4(b) - at least one purchase or import from the F7.3 data; attachments are optional
  private[services] def checkCounts(purchases: List[SubmissionPurchaseDetails],
                                    imports: List[SubmissionImportationDetails]
                                   ): Option[FinalValidationError] =
    if (purchases.size + imports.size >= 1) None else Some(NoPurchaseOrImport)

  // F7.4(c) - submissionStatus from the F7.3 application details must be empty or null
  private[services] def checkNotAlreadySubmitted(application: SubmissionApplicationDetails): Option[FinalValidationError] =
    if (application.submissionStatus.exists(_.trim.nonEmpty)) Some(AlreadySubmitted) else None

  // F7.4(d) - both dates before lastVatReturnDate and bypassed for Single Market traders
  private[services] def checkBrexitDates(
    singleMarket: Boolean,
    startDate: Option[LocalDate],
    endDate: Option[LocalDate]
  ): Option[FinalValidationError] =
    if (singleMarket) None
    else if (!startDate.exists(_.isBefore(appConfig.lastVatReturnDate))) Some(PeriodStartAfterBrexit)
    else if (!endDate.exists(_.isBefore(appConfig.lastVatReturnDate))) Some(PeriodEndAfterBrexit)
    else None

  // F7.4(e) - help desk trader name or VRN in the configured list
  private[services] def checkHelpdesk(vrn: String, knownFacts: TraderKnownFactsResponse): Option[FinalValidationError] = {
    val helpdeskName = knownFacts.traderName.exists(_.trim.toLowerCase.startsWith(helpdeskTraderPrefix))
    val helpdeskVrn = appConfig.helpdeskVrns.map(normaliseVrn).contains(vrn)

    if (helpdeskName || helpdeskVrn) Some(HelpdeskVrn) else None
  }

  // F7.4(f) - missing trader indicator "Y"
  private[services] def checkMissingTrader(knownFacts: TraderKnownFactsResponse): Option[FinalValidationError] =
    if (knownFacts.missingTraderIndicator.exists(_.trim.equalsIgnoreCase("Y"))) Some(MissingTrader) else None

  private def isExemptVrn(vrn: String): Boolean =
    (appConfig.refundCanCreateVrns ++ appConfig.refundCanAmendVrns).map(normaliseVrn).contains(vrn)

  private def isInExemptPeriod(date: LocalDate): Boolean =
    !date.isBefore(exemptPeriodStart) && !date.isAfter(exemptPeriodEnd)

  private def normaliseVrn(vrn: String): String = vrn.filter(_.isDigit)
}
