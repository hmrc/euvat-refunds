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

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.models.FinalValidationError.*
import uk.gov.hmrc.euvatrefunds.models.responses.*

import java.time.{LocalDate, LocalDateTime}

class FinalValidationServiceSpec extends AnyWordSpec with Matchers {

  private val singleMarketVrn = "123456789"
  private val exemptCreateVrn = "222222222"
  private val exemptAmendVrn = "333333333"
  private val helpdeskListVrn = "444444444"

  private val appConfig = new AppConfig(
    Configuration.from(
      Map(
        "appName"                         -> "euvat-refunds",
        "settings.refund.can.create.vrns" -> Seq(exemptCreateVrn),
        "settings.refund.can.amend.vrns"  -> Seq(exemptAmendVrn),
        "helpdeskVrn.vrns"                -> Seq(helpdeskListVrn),
        "lastVatReturnDate"               -> "31032021"
      )
    )
  )

  private val service = new FinalValidationService(appConfig)

  private val purchase =
    SubmissionPurchaseDetails(None, Some("1"), None, None, None, None, None, None, None, None, None, None, None, None, None, None, None)
  private val importation =
    SubmissionImportationDetails(None, Some("1"), None, None, None, None, None, None, None, None, None, None, None, None, None, None, None)

  private def date(day: Int, month: Int, year: Int): Option[LocalDateTime] = Some(LocalDateTime.of(year, month, day, 0, 0))

  private def application(
    vrn: Option[String] = Some(singleMarketVrn),
    start: Option[LocalDateTime] = date(1, 1, 2021),
    end: Option[LocalDateTime] = date(30, 3, 2021),
    submissionStatus: Option[String] = None
  ): SubmissionApplicationDetails =
    SubmissionApplicationDetails(
      applicationId              = 133L,
      applicationNumber          = Some("GB12345"),
      refundingCountryCode       = Some("LV"),
      applicationVersion         = None,
      periodStartDate            = start,
      periodEndDate              = end,
      applicantVatRegNumber      = vrn,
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
      messageId                  = None,
      correlationId              = None,
      cipherText                 = None,
      encryptionStatus           = None,
      updateSeqNumber            = 1,
      applicationStatus          = Some("D"),
      submissionStatus           = submissionStatus
    )

  private def facts(
    singleMarketIndicator: Option[Int] = Some(1),
    traderName: Option[String] = Some("Test Trader"),
    missingTraderIndicator: Option[String] = Some("N")
  ): TraderKnownFactsResponse =
    TraderKnownFactsResponse(
      vatRegNumber           = 123456789,
      traderName             = traderName,
      missingTraderIndicator = missingTraderIndicator,
      singleMarketIndicator  = singleMarketIndicator
    )

  private def validate(
    app: SubmissionApplicationDetails = application(),
    purchases: List[SubmissionPurchaseDetails] = List(purchase),
    imports: List[SubmissionImportationDetails] = Nil,
    knownFacts: TraderKnownFactsResponse = facts()
  ) =
    service.validate(app, purchases, imports, knownFacts)

  "FinalValidationService.validate" should {
    "pass when all checks pass" in {
      validate() shouldBe Right(())
    }

    "stop at the first failure" in {
      validate(app = application(end = date(1, 1, 2020), submissionStatus = Some("S")), purchases = Nil) shouldBe Left(NotEligible)
    }
  }

  "F7.4(a) Submission eligibility" should {
    "pass the Single Market path with a GB prefixed VRN" in {
      validate(app = application(vrn = Some(s"GB$singleMarketVrn"))) shouldBe Right(())
    }

    "pass the Single Market path when the period starts on 01/01/2021" in {
      validate(app = application(start = date(1, 1, 2021), end = date(31, 1, 2021))) shouldBe Right(())
    }

    "fail the Single Market path when the period starts on 31/12/2020" in {
      validate(app = application(start = date(31, 12, 2020), end = date(31, 1, 2021))) shouldBe Left(NotEligible)
    }

    "fail when singleMarketIndicator is 0 and the VRN is not exempt" in {
      validate(knownFacts = facts(singleMarketIndicator = Some(0))) shouldBe Left(NotEligible)
    }

    "fail when singleMarketIndicator is missing and the VRN is not exempt" in {
      validate(knownFacts = facts(singleMarketIndicator = None)) shouldBe Left(NotEligible)
    }

    "pass the Exempt GB path for a create VRN with 01/01/2020 - 31/12/2020" in {
      validate(
        app        = application(vrn = Some(exemptCreateVrn), start = date(1, 1, 2020), end = date(31, 12, 2020)),
        knownFacts = facts(singleMarketIndicator = Some(0))
      ) shouldBe Right(())
    }

    "pass the Exempt GB path for an amend VRN" in {
      validate(
        app        = application(vrn = Some(exemptAmendVrn), start = date(1, 6, 2020), end = date(30, 6, 2020)),
        knownFacts = facts(singleMarketIndicator = Some(0))
      ) shouldBe Right(())
    }

    "fail the Exempt GB path when the period ends on 01/01/2021" in {
      validate(
        app        = application(vrn = Some(exemptCreateVrn), start = date(1, 1, 2020), end = date(1, 1, 2021)),
        knownFacts = facts(singleMarketIndicator = Some(0))
      ) shouldBe Left(NotEligible)
    }

    "fail the Exempt GB path when the period starts on 31/12/2019" in {
      validate(
        app        = application(vrn = Some(exemptCreateVrn), start = date(31, 12, 2019), end = date(31, 1, 2020)),
        knownFacts = facts(singleMarketIndicator = Some(0))
      ) shouldBe Left(NotEligible)
    }

    "fail when the start date is after the end date" in {
      validate(app = application(start = date(1, 3, 2021), end = date(1, 2, 2021))) shouldBe Left(NotEligible)
    }

    "fail when a period date is missing" in {
      validate(app = application(end = None)) shouldBe Left(NotEligible)
    }
  }

  "F7.4(b) Purchases and imports" should {
    "pass with one purchase and no imports" in {
      validate(purchases = List(purchase), imports = Nil) shouldBe Right(())
    }

    "pass with one import and no purchases" in {
      validate(purchases = Nil, imports = List(importation)) shouldBe Right(())
    }

    "fail when there are no purchases or imports" in {
      validate(purchases = Nil, imports = Nil) shouldBe Left(NoPurchaseOrImport)
    }
  }

  "F7.4(c) Submission guard" should {
    "pass when submissionStatus is an empty string" in {
      validate(app = application(submissionStatus = Some(" "))) shouldBe Right(())
    }

    "fail when submissionStatus has a value" in {
      validate(app = application(submissionStatus = Some("S"))) shouldBe Left(AlreadySubmitted)
    }
  }

  "F7.4(d) Brexit dates" should {
    "be bypassed for Single Market traders" in {
      validate(app = application(start = date(1, 4, 2021), end = date(30, 6, 2021))) shouldBe Right(())
    }

    "pass for a non Single Market trader when both dates are before 31/03/2021" in {
      service.checkBrexitDates(singleMarket = false, Some(LocalDate.of(2020, 1, 1)), Some(LocalDate.of(2021, 3, 30))) shouldBe None
    }

    "fail with the start date error when the start date is 31/03/2021" in {
      service.checkBrexitDates(singleMarket = false, Some(LocalDate.of(2021, 3, 31)), Some(LocalDate.of(2021, 4, 30))) shouldBe Some(
        PeriodStartAfterBrexit
      )
    }

    "fail with the end date error when the end date is 31/03/2021" in {
      service.checkBrexitDates(singleMarket = false, Some(LocalDate.of(2020, 1, 1)), Some(LocalDate.of(2021, 3, 31))) shouldBe Some(
        PeriodEndAfterBrexit
      )
    }
  }

  "F7.4(e) Help desk VRN" should {
    "fail when the trader name starts with helpdeskvrn" in {
      validate(knownFacts = facts(traderName = Some("HelpDeskVRN 01"))) shouldBe Left(HelpdeskVrn)
    }

    "fail when the VRN is in the helpdesk list" in {
      validate(app = application(vrn = Some(s"GB$helpdeskListVrn"))) shouldBe Left(HelpdeskVrn)
    }

    "pass when the trader name only contains helpdeskvrn later on" in {
      validate(knownFacts = facts(traderName = Some("Trader helpdeskvrn"))) shouldBe Right(())
    }
  }

  "F7.4(f) Missing trader indicator" should {
    "fail when missingTraderIndicator is Y" in {
      validate(knownFacts = facts(missingTraderIndicator = Some("Y"))) shouldBe Left(MissingTrader)
    }

    "fail when missingTraderIndicator is lower case y with spaces" in {
      validate(knownFacts = facts(missingTraderIndicator = Some(" y "))) shouldBe Left(MissingTrader)
    }

    "pass when missingTraderIndicator is missing" in {
      validate(knownFacts = facts(missingTraderIndicator = None)) shouldBe Right(())
    }

    "not be reached when the help desk check fails first" in {
      validate(knownFacts = facts(traderName = Some("helpdeskvrn01"), missingTraderIndicator = Some("Y"))) shouldBe Left(HelpdeskVrn)
    }
  }
}
