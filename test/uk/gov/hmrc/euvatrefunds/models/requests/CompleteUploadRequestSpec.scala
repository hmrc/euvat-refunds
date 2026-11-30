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
import play.api.libs.json.{JsError, JsSuccess, Json}

class CompleteUploadRequestSpec extends AnyWordSpec with Matchers:

  "CompleteUploadRequest format" should {

    "write a request with a file description" in {
      val request =
        CompleteUploadRequest(
          fileDescription      = Some("Supporting invoice"),
          updateSequenceNumber = 3
        )

      Json.toJson(request) shouldBe Json.obj(
        "fileDescription"      -> "Supporting invoice",
        "updateSequenceNumber" -> 3
      )
    }

    "write a request without a file description" in {
      val request =
        CompleteUploadRequest(
          fileDescription      = None,
          updateSequenceNumber = 3
        )

      val json =
        Json.toJson(request)

      (json \ "fileDescription").toOption     shouldBe None
      (json \ "updateSequenceNumber").as[Int] shouldBe 3
    }

    "read a valid request with a file description" in {
      val json =
        Json.obj(
          "fileDescription"      -> "Supporting invoice",
          "updateSequenceNumber" -> 3
        )

      json.validate[CompleteUploadRequest] shouldBe
        JsSuccess(
          CompleteUploadRequest(
            fileDescription      = Some("Supporting invoice"),
            updateSequenceNumber = 3
          )
        )
    }

    "read a valid request when file description is absent" in {
      val json =
        Json.obj(
          "updateSequenceNumber" -> 3
        )

      json.validate[CompleteUploadRequest] shouldBe
        JsSuccess(
          CompleteUploadRequest(
            fileDescription      = None,
            updateSequenceNumber = 3
          )
        )
    }

    "round trip a request" in {
      val request =
        CompleteUploadRequest(
          fileDescription      = Some("VAT invoice"),
          updateSequenceNumber = 7
        )

      Json
        .toJson(request)
        .validate[CompleteUploadRequest] shouldBe JsSuccess(request)
    }

    "fail to read a request when updateSequenceNumber is missing" in {
      val json =
        Json.obj(
          "fileDescription" -> "Supporting invoice"
        )

      json.validate[CompleteUploadRequest] shouldBe a[JsError]
    }

    "fail to read a request when updateSequenceNumber has the wrong type" in {
      val json =
        Json.obj(
          "fileDescription"      -> "Supporting invoice",
          "updateSequenceNumber" -> "three"
        )

      json.validate[CompleteUploadRequest] shouldBe a[JsError]
    }

    "fail to read a request when fileDescription has the wrong type" in {
      val json =
        Json.obj(
          "fileDescription"      -> 123,
          "updateSequenceNumber" -> 3
        )

      json.validate[CompleteUploadRequest] shouldBe a[JsError]
    }
  }
