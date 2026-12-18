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
import play.api.libs.json.Json

class AmendApplicationResponseSpec extends AnyWordSpec with Matchers {

  "AmendApplicationResponse JSON format" should {

    "serialize to JSON correctly" in {
      Json.toJson(AmendApplicationResponse(newApplicationId = 405L, newUpdateSequenceNum = 1)) shouldBe Json.obj(
        "newApplicationId"     -> 405,
        "newUpdateSequenceNum" -> 1
      )
    }

    "deserialize from JSON correctly" in {
      Json.obj("newApplicationId" -> 405, "newUpdateSequenceNum" -> 1).as[AmendApplicationResponse] shouldBe
        AmendApplicationResponse(newApplicationId = 405L, newUpdateSequenceNum = 1)
    }

    "fail to deserialize when newApplicationId is missing" in {
      Json.obj("newUpdateSequenceNum" -> 1).validate[AmendApplicationResponse].isError shouldBe true
    }

    "fail to deserialize when newUpdateSequenceNum is missing" in {
      Json.obj("newApplicationId" -> 405).validate[AmendApplicationResponse].isError shouldBe true
    }
  }
}
