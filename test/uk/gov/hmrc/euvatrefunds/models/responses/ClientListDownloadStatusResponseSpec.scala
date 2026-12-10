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

class ClientListDownloadStatusResponseSpec extends AnyWordSpec with Matchers {

  "ClientListDownloadStatusResponse" should {

    "serialize the response to JSON" in {
      val response = ClientListDownloadStatusResponse("1")

      Json.toJson(response) shouldBe Json.obj(
        "status" -> "1"
      )
    }

    "deserialize a valid JSON response" in {
      val json = Json.obj(
        "status" -> "1"
      )

      json.as[ClientListDownloadStatusResponse] shouldBe
        ClientListDownloadStatusResponse("1")
    }

    "serialize and deserialize all supported status values" in {
      val statuses = Seq("-1", "0", "1", "2")

      statuses.foreach { status =>
        val response = ClientListDownloadStatusResponse(status)

        val json = Json.toJson(response)

        json.as[ClientListDownloadStatusResponse] shouldBe response
      }
    }

    "fail to deserialize when status is missing" in {
      val json = Json.obj()

      json.validate[ClientListDownloadStatusResponse] shouldBe a[JsError]
    }

    "fail to deserialize when status is a number" in {
      val json = Json.obj(
        "status" -> 1
      )

      json.validate[ClientListDownloadStatusResponse] shouldBe a[JsError]
    }

    "fail to deserialize when status is null" in {
      val json = Json.obj(
        "status" -> JsNull
      )

      json.validate[ClientListDownloadStatusResponse] shouldBe a[JsError]
    }

    "fail to deserialize when status is a boolean" in {
      val json = Json.obj(
        "status" -> true
      )

      json.validate[ClientListDownloadStatusResponse] shouldBe a[JsError]
    }
  }
}
