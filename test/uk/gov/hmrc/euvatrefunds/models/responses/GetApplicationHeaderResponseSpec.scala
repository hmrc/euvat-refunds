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

package uk.gov.hmrc.euvatrefunds.models.responses

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.libs.json.{JsObject, Json}

import java.time.LocalDateTime

class GetApplicationHeaderResponseSpec extends AnyWordSpec with Matchers {

  private val header = ApplicationHeader(
    applicationId        = 133L,
    applicationNumber    = Some("GB123456789"),
    refundingCountryCode = Some("LV"),
    periodStartDate      = Some(LocalDateTime.of(2020, 1, 1, 0, 0)),
    periodEndDate        = Some(LocalDateTime.of(2020, 12, 31, 23, 59, 59)),
    applicationStatus    = Some("D"),
    submissionStatus     = None,
    applicationVersion   = Some(LocalDateTime.of(2026, 12, 1, 10, 0)),
    updateSeqNumber      = Some(2)
  )

  "GetApplicationHeaderResponse" should {
    "serialise and deserialise round trip" in {
      val response = GetApplicationHeaderResponse(List(header))
      Json.toJson(response).as[GetApplicationHeaderResponse] shouldBe response
    }

    "omit submissionStatus when it is None" in {
      val json = Json.toJson(GetApplicationHeaderResponse(List(header)))
      (json \ "applicationHeader")(0).as[JsObject].keys should not contain "submissionStatus"
    }

    "read a header with only applicationId present" in {
      val json = Json.obj("applicationHeader" -> Json.arr(Json.obj("applicationId" -> 133)))
      json.as[GetApplicationHeaderResponse].applicationHeader.head shouldBe
        ApplicationHeader(133L, None, None, None, None, None, None, None, None)
    }
  }
}
