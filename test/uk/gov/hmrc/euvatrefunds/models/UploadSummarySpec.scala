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

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.libs.json.{JsError, JsSuccess, Json}
import uk.gov.hmrc.euvatrefunds.models.upload.FileStatus

class UploadSummarySpec extends AnyWordSpec with Matchers {

  private val uploadId =
    "upload-123"

  private val reference =
    "reference-123"

  private val uploadUrl =
    "https://example.com/upload"

  private val fields =
    Map(
      "key"    -> reference,
      "policy" -> "test-policy"
    )

  private val uploadSummary =
    UploadSummary(
      uploadId       = uploadId,
      reference      = reference,
      fileStatus     = FileStatus.AwaitingUpload,
      fileName       = None,
      uploadUrl      = uploadUrl,
      fields         = Some(fields),
      failureDetails = None
    )

  "UploadSummary writes" should {

    "write the mandatory fields" in {
      val json =
        Json.toJson(uploadSummary)(
          UploadSummary.writes
        )

      (json \ "uploadId").as[String] shouldBe
        uploadId

      (json \ "reference").as[String] shouldBe
        reference

      (json \ "fileStatus").as[String] shouldBe
        FileStatus.AwaitingUpload.jsonValue
    }

    "write uploadUrl and fields when fields are present" in {
      val json =
        Json.toJson(uploadSummary)(
          UploadSummary.writes
        )

      (json \ "uploadUrl").as[String] shouldBe
        uploadUrl

      (json \ "fields")
        .as[Map[String, String]] shouldBe fields
    }

    "omit uploadUrl and fields when fields are absent" in {
      val summary =
        uploadSummary.copy(
          fields = None
        )

      val json =
        Json.toJson(summary)(
          UploadSummary.writes
        )

      (json \ "uploadUrl").toOption shouldBe None
      (json \ "fields").toOption    shouldBe None
    }

    "write READY status" in {
      val summary =
        uploadSummary.copy(
          fileStatus = FileStatus.Ready,
          fileName   = Some("invoice.pdf")
        )

      val json =
        Json.toJson(summary)(
          UploadSummary.writes
        )

      (json \ "fileStatus").as[String] shouldBe
        FileStatus.Ready.jsonValue
    }

    "write FAILED status" in {
      val summary =
        uploadSummary.copy(
          fileStatus = FileStatus.Failed
        )

      val json =
        Json.toJson(summary)(
          UploadSummary.writes
        )

      (json \ "fileStatus").as[String] shouldBe
        FileStatus.Failed.jsonValue
    }
  }

  "UploadSummary format" should {

    "round trip an awaiting upload summary" in {
      val json =
        Json.toJson(uploadSummary)(
          UploadSummary.format
        )

      json.validate[UploadSummary](
        UploadSummary.format
      ) shouldBe JsSuccess(uploadSummary)
    }

    "round trip a Ready upload summary with a filename" in {
      val summary =
        uploadSummary.copy(
          fileStatus = FileStatus.Ready,
          fileName   = Some("invoice.pdf")
        )

      val json =
        Json.toJson(summary)(
          UploadSummary.format
        )

      json.validate[UploadSummary](
        UploadSummary.format
      ) shouldBe JsSuccess(summary)
    }

    "read a summary when optional fields are absent" in {
      val json =
        Json.obj(
          "uploadId"   -> uploadId,
          "reference"  -> reference,
          "fileStatus" -> FileStatus.AwaitingUpload,
          "fileName"   -> None,
          "uploadUrl"  -> uploadUrl
        )

      json.validate[UploadSummary](
        UploadSummary.format
      ) shouldBe JsSuccess(
        UploadSummary(
          uploadId       = uploadId,
          reference      = reference,
          fileStatus     = FileStatus.AwaitingUpload,
          fileName       = None,
          uploadUrl      = uploadUrl,
          fields         = None,
          failureDetails = None
        )
      )
    }

    "fail to read a summary when uploadId is missing" in {
      val json =
        Json
          .toJson(uploadSummary)(
            UploadSummary.format
          )
          .as[play.api.libs.json.JsObject] -
          "uploadId"

      json.validate[UploadSummary](
        UploadSummary.format
      ) shouldBe a[JsError]
    }

    "fail to read a summary when reference is missing" in {
      val json =
        Json
          .toJson(uploadSummary)(
            UploadSummary.format
          )
          .as[play.api.libs.json.JsObject] -
          "reference"

      json.validate[UploadSummary](
        UploadSummary.format
      ) shouldBe a[JsError]
    }

    "fail to read a summary when fileStatus is unknown" in {
      val json =
        Json
          .toJson(uploadSummary)(
            UploadSummary.format
          )
          .as[play.api.libs.json.JsObject] +
          (
            "fileStatus" ->
              Json.toJson("UNKNOWN")
          )

      json.validate[UploadSummary](
        UploadSummary.format
      ) shouldBe a[JsError]
    }

    "fail to read a summary when uploadUrl is missing" in {
      val json =
        Json
          .toJson(uploadSummary)(
            UploadSummary.format
          )
          .as[play.api.libs.json.JsObject] -
          "uploadUrl"

      json.validate[UploadSummary](
        UploadSummary.format
      ) shouldBe a[JsError]
    }
  }
}
