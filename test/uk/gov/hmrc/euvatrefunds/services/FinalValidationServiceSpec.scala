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

import org.mockito.ArgumentMatchers.{any, eq as mockitoEq}
import org.mockito.Mockito.*
import org.scalatest.BeforeAndAfterEach
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.models.responses.*
import uk.gov.hmrc.euvatrefunds.models.FinalValidationResult.*
import uk.gov.hmrc.http.HeaderCarrier

import java.time.{LocalDate, LocalDateTime}
import scala.concurrent.{ExecutionContext, Future}

class FinalValidationServiceSpec extends AnyWordSpec with Matchers with MockitoSugar with ScalaFutures with BeforeAndAfterEach {

  implicit val ec: ExecutionContext = ExecutionContext.global
  implicit val hc: HeaderCarrier = HeaderCarrier()

  private val applicationId = 133L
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

  private val candeService = mock[EuVatCandeService]
  private val cacheService = mock[EuVatCacheService]
  private val service = new FinalValidationService(candeService, cacheService, appConfig)

  override def beforeEach(): Unit = {
    super.beforeEach()
    reset(candeService, cacheService)
  }

  private def date(day: Int, month: Int, year: Int): Option[LocalDateTime] = Some(LocalDateTime.of(year, month, day, 0, 0))

  private def details(
    vrn: Option[String] = Some(s"GB$singleMarketVrn"),
    start: Option[LocalDateTime] = date(1, 1, 2021),
    end: Option[LocalDateTime] = date(30, 3, 2021)
  ): SubmissionApplicationDetails =
    SubmissionApplicationDetails(
      applicationId              = applicationId,
      applicationNumber          = Some("1"),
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
      submissionStatus           = None
    )

  private def header(submissionStatus: Option[String]): ApplicationHeader =
    ApplicationHeader(applicationId, Some("1"), Some("LV"), None, None, Some("D"), submissionStatus, None, Some(1))

  private def stubKnownFacts(singleMarketIndicator: Option[Int],
                             traderName: Option[String] = Some("Test Trader"),
                             missingTraderIndicator: Option[String] = Some("N")
                            ): Unit =
    when(cacheService.retrieveTraderKnownFacts(any[String]())(any()))
      .thenReturn(
        Future.successful(
          TraderKnownFactsResponse(vatRegNumber           = 123456789,
                                   traderName             = traderName,
                                   missingTraderIndicator = missingTraderIndicator,
                                   singleMarketIndicator  = singleMarketIndicator
                                  )
        )
      )

  private def stubCounts(purchaseCount: Int = 1, importCount: Int = 0): Unit =
    when(candeService.getApplicationCounts(mockitoEq(applicationId))(any()))
      .thenReturn(Future.successful(ApplicationCountsResponse(purchaseCount, importCount, 0)))

  private def stubHeader(headers: List[ApplicationHeader] = List(header(None))): Unit =
    when(candeService.getApplicationHeader(mockitoEq(applicationId))(any()))
      .thenReturn(Future.successful(GetApplicationHeaderResponse(headers)))

  private def stubAllPassing(singleMarketIndicator: Option[Int] = Some(1)): Unit = {
    stubKnownFacts(singleMarketIndicator)
    stubCounts()
    stubHeader()
  }

  "FinalValidationService.validate(applicationId)" should {
    "use the F7.3 application details and pass when all checks pass" in {
      when(candeService.getApplicationForSubmission(mockitoEq(applicationId))(any()))
        .thenReturn(Future.successful(GetApplicationForSubmissionResponse(List(details()), Nil, Nil, Nil)))
      stubAllPassing()

      service.validate(applicationId).futureValue shouldBe Passed
    }

    "fail when F7.3 returns no application details" in {
      when(candeService.getApplicationForSubmission(mockitoEq(applicationId))(any()))
        .thenReturn(Future.successful(GetApplicationForSubmissionResponse(Nil, Nil, Nil, Nil)))

      service.validate(applicationId).failed.futureValue shouldBe an[IllegalStateException]
    }
  }

  "F7.4(a) Submission eligibility" should {
    "call known facts with the VRN without the GB prefix" in {
      stubAllPassing()

      service.validate(applicationId, details()).futureValue shouldBe Passed
      verify(cacheService).retrieveTraderKnownFacts(mockitoEq(singleMarketVrn))(any())
    }

    "pass the Single Market path when the period starts on 01/01/2021" in {
      stubAllPassing()
      service.validate(applicationId, details(start = date(1, 1, 2021), end = date(31, 1, 2021))).futureValue shouldBe Passed
    }

    "fail the Single Market path when the period starts on 31/12/2020" in {
      stubAllPassing()
      service.validate(applicationId, details(start = date(31, 12, 2020), end = date(31, 1, 2021))).futureValue shouldBe NotEligible
    }

    "fail when singleMarketIndicator is 0 and the VRN is not exempt" in {
      stubAllPassing(singleMarketIndicator = Some(0))
      service.validate(applicationId, details()).futureValue shouldBe NotEligible
    }

    "fail when singleMarketIndicator is missing and the VRN is not exempt" in {
      stubAllPassing(singleMarketIndicator = None)
      service.validate(applicationId, details()).futureValue shouldBe NotEligible
    }

    "pass the Exempt GB path for a create VRN with 01/01/2020 - 31/12/2020" in {
      stubAllPassing(singleMarketIndicator = Some(0))
      service
        .validate(applicationId, details(vrn = Some(exemptCreateVrn), start = date(1, 1, 2020), end = date(31, 12, 2020)))
        .futureValue shouldBe Passed
    }

    "pass the Exempt GB path for an amend VRN" in {
      stubAllPassing(singleMarketIndicator = Some(0))
      service
        .validate(applicationId, details(vrn = Some(exemptAmendVrn), start = date(1, 6, 2020), end = date(30, 6, 2020)))
        .futureValue shouldBe Passed
    }

    "fail the Exempt GB path when the period ends on 01/01/2021" in {
      stubAllPassing(singleMarketIndicator = Some(0))
      service
        .validate(applicationId, details(vrn = Some(exemptCreateVrn), start = date(1, 1, 2020), end = date(1, 1, 2021)))
        .futureValue shouldBe NotEligible
    }

    "fail the Exempt GB path when the period starts on 31/12/2019" in {
      stubAllPassing(singleMarketIndicator = Some(0))
      service
        .validate(applicationId, details(vrn = Some(exemptCreateVrn), start = date(31, 12, 2019), end = date(31, 1, 2020)))
        .futureValue shouldBe NotEligible
    }

    "fail when the start date is after the end date" in {
      stubAllPassing()
      service.validate(applicationId, details(start = date(1, 3, 2021), end = date(1, 2, 2021))).futureValue shouldBe NotEligible
    }

    "fail when a period date is missing" in {
      stubAllPassing()
      service.validate(applicationId, details(end = None)).futureValue shouldBe NotEligible
    }

    "stop before the counts call when it fails" in {
      stubAllPassing(singleMarketIndicator = Some(0))
      service.validate(applicationId, details()).futureValue shouldBe NotEligible
      verify(candeService, never()).getApplicationCounts(any[Long]())(any())
      verify(candeService, never()).getApplicationHeader(any[Long]())(any())
    }

    "fail with an exception when the applicant VRN is missing" in {
      service.validate(applicationId, details(vrn = None)).failed.futureValue shouldBe an[IllegalStateException]
    }

    "propagate a known facts failure" in {
      when(cacheService.retrieveTraderKnownFacts(any[String]())(any())).thenReturn(Future.failed(new RuntimeException("KF down")))
      service.validate(applicationId, details()).failed.futureValue.getMessage shouldBe "KF down"
    }
  }

  "F7.4(b) Application counts" should {
    "pass with one purchase and no imports" in {
      stubAllPassing()
      stubCounts(purchaseCount = 1, importCount = 0)
      service.validate(applicationId, details()).futureValue shouldBe Passed
    }

    "pass with one import and no purchases" in {
      stubAllPassing()
      stubCounts(purchaseCount = 0, importCount = 1)
      service.validate(applicationId, details()).futureValue shouldBe Passed
    }

    "fail when purchases and imports are both 0 and stop before the header call" in {
      stubAllPassing()
      stubCounts(purchaseCount = 0, importCount = 0)
      service.validate(applicationId, details()).futureValue shouldBe NoPurchaseOrImport
      verify(candeService, never()).getApplicationHeader(any[Long]())(any())
    }

    "propagate a counts failure" in {
      stubAllPassing()
      when(candeService.getApplicationCounts(any[Long]())(any())).thenReturn(Future.failed(new RuntimeException("counts down")))
      service.validate(applicationId, details()).failed.futureValue.getMessage shouldBe "counts down"
    }
  }

  "F7.4(c) Submission guard" should {
    "pass when submissionStatus is an empty string" in {
      stubAllPassing()
      stubHeader(List(header(Some(""))))
      service.validate(applicationId, details()).futureValue shouldBe Passed
    }

    "fail when submissionStatus has a value" in {
      stubAllPassing()
      stubHeader(List(header(Some("S"))))
      service.validate(applicationId, details()).futureValue shouldBe AlreadySubmitted
    }

    "fail with an exception when no header is returned" in {
      stubAllPassing()
      stubHeader(Nil)
      service.validate(applicationId, details()).failed.futureValue shouldBe an[IllegalStateException]
    }

    "fail with an exception when more than one header is returned" in {
      stubAllPassing()
      stubHeader(List(header(None), header(None)))
      service.validate(applicationId, details()).failed.futureValue shouldBe an[IllegalStateException]
    }
  }

  "F7.4(d) Brexit dates" should {
    "be bypassed for Single Market traders" in {
      stubAllPassing()
      service.validate(applicationId, details(start = date(1, 4, 2021), end = date(30, 6, 2021))).futureValue shouldBe Passed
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
      stubAllPassing()
      stubKnownFacts(Some(1), traderName = Some("HelpDeskVRN 01"))
      service.validate(applicationId, details()).futureValue shouldBe HelpdeskVrn
    }

    "fail when the VRN is in the helpdesk list" in {
      stubAllPassing()
      service.validate(applicationId, details(vrn = Some(s"GB$helpdeskListVrn"))).futureValue shouldBe HelpdeskVrn
    }

    "pass when the trader name only contains helpdeskvrn later on" in {
      stubAllPassing()
      stubKnownFacts(Some(1), traderName = Some("Trader helpdeskvrn"))
      service.validate(applicationId, details()).futureValue shouldBe Passed
    }
  }

  "F7.4(f) Missing Trader Indicator" should {
    "fail when the missingTraderIndicator is Y" in {
      stubAllPassing()
      stubKnownFacts(Some(1), missingTraderIndicator = Some("Y"))
      service.validate(applicationId, details()).futureValue shouldBe MissingTrader
    }

    "fail when the missingTraderIndicator is a lower case y" in {
      stubAllPassing()
      stubKnownFacts(Some(1), missingTraderIndicator = Some("y"))
      service.validate(applicationId, details()).futureValue shouldBe MissingTrader
    }

    "fail when the VRN is in the helpdesk list" in {
      stubAllPassing()
      service.validate(applicationId, details(vrn = Some(s"GB$helpdeskListVrn"))).futureValue shouldBe HelpdeskVrn
    }

    "pass when the missingTraderIndicator is N" in {
      stubAllPassing()
      stubKnownFacts(Some(1), missingTraderIndicator = Some("N"))
      service.validate(applicationId, details()).futureValue shouldBe Passed
    }

    "pass when the missingTraderIndicator is missing" in {
      stubAllPassing()
      stubKnownFacts(Some(1), missingTraderIndicator = None)
      service.validate(applicationId, details()).futureValue shouldBe Passed
    }
  }

}
