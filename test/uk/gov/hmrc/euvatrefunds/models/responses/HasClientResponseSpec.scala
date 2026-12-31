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
import play.api.libs.json.*

class HasClientResponseSpec extends AnyWordSpec with Matchers {

  "HasClientResponse" should {

    "serialize to JSON" in {
      Json.toJson(HasClientResponse(exists = true)) shouldBe Json.obj("exists" -> true)
    }

    "deserialize exists true and false" in {
      Json.obj("exists" -> true).as[HasClientResponse]  shouldBe HasClientResponse(true)
      Json.obj("exists" -> false).as[HasClientResponse] shouldBe HasClientResponse(false)
    }

    "fail to deserialize when exists is missing" in {
      Json.obj().validate[HasClientResponse] shouldBe a[JsError]
    }

    "fail to deserialize when exists is not a boolean" in {
      Json.obj("exists" -> "1").validate[HasClientResponse] shouldBe a[JsError]
    }
  }
}
