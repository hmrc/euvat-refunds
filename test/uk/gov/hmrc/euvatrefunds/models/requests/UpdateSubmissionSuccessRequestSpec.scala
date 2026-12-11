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

package uk.gov.hmrc.euvatrefunds.models.requests

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.libs.json.{JsObject, Json}

class UpdateSubmissionSuccessRequestSpec extends AnyWordSpec with Matchers {

  private val request = UpdateSubmissionSuccessRequest(
    applicationId        = 1L,
    applicationStatus    = "S",
    submitterId          = "na",
    submitterType        = "na",
    updateSequenceNumber = 2
  )

  private val requestJson: JsObject = Json.obj(
    "applicationId"        -> 1L,
    "applicationStatus"    -> "S",
    "submitterId"          -> "na",
    "submitterType"        -> "na",
    "updateSequenceNumber" -> 2
  )

  "UpdateSubmissionSuccessRequest JSON format" should {

    "serialize to JSON correctly" in {
      Json.toJson(request) shouldBe requestJson
    }

    "deserialize from JSON correctly" in {
      requestJson.as[UpdateSubmissionSuccessRequest] shouldBe request
    }

    "serialize and deserialize correctly" in {
      Json.toJson(request).as[UpdateSubmissionSuccessRequest] shouldBe request
    }
  }
}
