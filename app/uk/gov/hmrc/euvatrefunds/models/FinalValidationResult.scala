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

import play.api.libs.json.{Json, Writes}

enum FinalValidationResult(val check: String, val code: String) {

  // TODO: Temporary Error mapping to test the result
  case Passed                 extends FinalValidationResult("F7.4", "VALID")
  case NotEligible            extends FinalValidationResult("F7.4(a)", "NOT_ELIGIBLE")
  case NoPurchaseOrImport     extends FinalValidationResult("F7.4(b)", "NO_PURCHASE_OR_IMPORT")
  case AlreadySubmitted       extends FinalValidationResult("F7.4(c)", "ALREADY_SUBMITTED")
  case PeriodStartAfterBrexit extends FinalValidationResult("F7.4(d)", "PERIOD_START_AFTER_BREXIT")
  case PeriodEndAfterBrexit   extends FinalValidationResult("F7.4(d)", "PERIOD_END_AFTER_BREXIT")
  case HelpdeskVrn            extends FinalValidationResult("F7.4(e)", "HELPDESK_VRN")
  case MissingTrader          extends FinalValidationResult("F7.4(f)", "MISSING_TRADER")
}

object FinalValidationResult {

  implicit val writes: Writes[FinalValidationResult] = Writes { result =>
    if (result == FinalValidationResult.Passed) Json.obj("valid" -> true)
    else Json.obj("valid"                                        -> false, "check" -> result.check, "code" -> result.code)
  }
}
