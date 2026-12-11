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

package uk.gov.hmrc.euvatrefunds.models

enum FinalValidationError(val check: String, val code: String, val messageKey: String) {

  // TODO: Temporary Error mapping to test the result, update once errors are finalized.
  case NotEligible extends FinalValidationError("F7.4(a)", "NOT_ELIGIBLE", "This application is not eligible for submission")
  case NoPurchaseOrImport
      extends FinalValidationError("F7.4(b)",
                                   "NO_PURCHASE_OR_IMPORT",
                                   "Please enter at least one purchase or import in order to save or submit this application."
                                  )
  case AlreadySubmitted       extends FinalValidationError("F7.4(c)", "ALREADY_SUBMITTED", "This application has already been submitted")
  case PeriodStartAfterBrexit extends FinalValidationError("F7.4(d)", "PERIOD_START_AFTER_BREXIT", "Period Start Date must be before UK exit from EU")
  case PeriodEndAfterBrexit   extends FinalValidationError("F7.4(d)", "PERIOD_END_AFTER_BREXIT", "Period End Date must be before UK exit from EU")
  case HelpdeskVrn extends FinalValidationError("F7.4(e)", "HELPDESK_VRN", "This application cannot be submitted as it is for HelpDesk users")
  case MissingTrader
      extends FinalValidationError(
        "F7.4(f)",
        "MISSING_TRADER",
        "HM Revenue & Customs (HMRC) do not hold the current address for the VAT Registration Number supplied. Please contact the HMRC Online Services Helpdesk to notify HMRC of the new address."
      )
}

final case class FinalValidationException(error: FinalValidationError)
    extends RuntimeException(s"Final validation failed: ${error.check} ${error.code}")
