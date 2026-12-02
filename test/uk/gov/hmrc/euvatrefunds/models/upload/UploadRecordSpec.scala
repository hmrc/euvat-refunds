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

package uk.gov.hmrc.euvatrefunds.models.upload

import org.scalatest.OptionValues.convertOptionToValuable
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.libs.json.{JsArray, JsError, JsObject, JsSuccess, Json}

import java.time.Instant
import java.util.Base64

class UploadRecordSpec extends AnyWordSpec with Matchers {

  private val createdAt =
    Instant.parse("2026-11-26T10:00:00Z")

  private val updatedAt =
    Instant.parse("2026-11-26T10:05:00Z")

  private val uploadTimestamp =
    Instant.parse("2026-11-26T10:02:00Z")

  private val uploadUrl =
    "https://example.com/upload"

  private val downloadUrl =
    "https://example.com/download"

  private val fileContent =
    Array[Byte](1, 2, 3, 4, 5)

  private val fields =
    Map(
      "key"    -> "reference-123",
      "policy" -> "test-policy"
    )

  private val uploadDetails =
    UploadDetails(
      fileName        = "test.pdf",
      fileMimeType    = "application/pdf",
      uploadTimestamp = uploadTimestamp,
      checksum        = "396f101dd52e8b2ace0dcf5ed09b1d1f030e608938510ce46e7a5c7a4e775100",
      size            = 987L
    )

  private val failureDetails =
    FailureDetails(
      failureReason = FailureReason.Rejected,
      message       = "MIME type is not allowed"
    )

  private val awaitingUpload =
    UploadRecord(
      uploadId          = "upload-123",
      applicationId     = 12345L,
      reference         = "reference-123",
      fileStatus        = FileStatus.AwaitingUpload,
      uploadUrl         = uploadUrl,
      initiateTimestamp = createdAt,
      fields            = fields,
      downloadUrl       = None,
      uploadDetails     = None,
      failureDetails    = None,
      fileContent       = None,
      createdAt         = createdAt,
      updatedAt         = createdAt
    )

  "UploadRecord format" should {

    "write an awaiting upload using uploadId as the Mongo _id" in {
      val json =
        Json.toJson(awaitingUpload)(UploadRecord.format)

      (json \ "_id").as[String] shouldBe
        "upload-123"

      (json \ "applicationId").as[Long] shouldBe
        12345L

      (json \ "reference").as[String] shouldBe
        "reference-123"

      (json \ "fileStatus").as[FileStatus] shouldBe
        FileStatus.AwaitingUpload

      (json \ "uploadUrl").as[String] shouldBe
        uploadUrl

      (json \ "fields").as[Map[String, String]] shouldBe
        fields
    }

    "round trip an awaiting upload" in {
      val json =
        Json.toJson(awaitingUpload)(UploadRecord.format)

      json.validate[UploadRecord](UploadRecord.format) shouldBe
        JsSuccess(awaitingUpload)
    }

    "round trip a Ready upload including file content" in {
      val readyUpload =
        awaitingUpload.copy(
          fileStatus     = FileStatus.Ready,
          downloadUrl    = Some(downloadUrl),
          uploadDetails  = Some(uploadDetails),
          failureDetails = None,
          fileContent    = Some(fileContent),
          updatedAt      = updatedAt
        )

      val json =
        Json.toJson(readyUpload)(UploadRecord.format)

      val result =
        json.validate[UploadRecord](UploadRecord.format)

      result shouldBe a[JsSuccess[?]]

      val stored =
        result.get

      stored.uploadId          shouldBe readyUpload.uploadId
      stored.applicationId     shouldBe readyUpload.applicationId
      stored.reference         shouldBe readyUpload.reference
      stored.fileStatus        shouldBe FileStatus.Ready
      stored.uploadUrl         shouldBe readyUpload.uploadUrl
      stored.initiateTimestamp shouldBe readyUpload.initiateTimestamp
      stored.fields            shouldBe readyUpload.fields
      stored.downloadUrl       shouldBe Some(downloadUrl)
      stored.uploadDetails     shouldBe Some(uploadDetails)
      stored.failureDetails    shouldBe None
      stored.createdAt         shouldBe readyUpload.createdAt
      stored.updatedAt         shouldBe readyUpload.updatedAt

      stored.fileContent               should not be empty
      stored.fileContent.value.toSeq shouldBe fileContent.toSeq
    }

    "round trip a Failed upload without file content" in {
      val failedUpload =
        awaitingUpload.copy(
          fileStatus     = FileStatus.Failed,
          downloadUrl    = None,
          uploadDetails  = None,
          failureDetails = Some(failureDetails),
          fileContent    = None,
          updatedAt      = updatedAt
        )

      val json =
        Json.toJson(failedUpload)(UploadRecord.format)

      json.validate[UploadRecord](UploadRecord.format) shouldBe
        JsSuccess(failedUpload)
    }

    "write Ready status and callback details" in {
      val readyUpload =
        awaitingUpload.copy(
          fileStatus    = FileStatus.Ready,
          downloadUrl   = Some(downloadUrl),
          uploadDetails = Some(uploadDetails),
          fileContent   = Some(fileContent),
          updatedAt     = updatedAt
        )

      val json =
        Json.toJson(readyUpload)(UploadRecord.format)

      (json \ "fileStatus").as[String] shouldBe
        "READY"

      (json \ "downloadUrl").as[String] shouldBe
        downloadUrl

      (json \ "uploadDetails").as[UploadDetails] shouldBe
        uploadDetails
    }

    "write and read file content for a Ready upload" in {
      val readyUpload =
        awaitingUpload.copy(
          fileStatus    = FileStatus.Ready,
          downloadUrl   = Some(downloadUrl),
          uploadDetails = Some(uploadDetails),
          fileContent   = Some(fileContent),
          updatedAt     = updatedAt
        )

      val json =
        Json.toJson(readyUpload)(UploadRecord.format)

      val result =
        json
          .validate[UploadRecord](UploadRecord.format)
          .get

      result.fileContent should not be empty

      result.fileContent.value.toSeq shouldBe
        fileContent.toSeq
    }

    "write Failed status and failure details" in {
      val failedUpload =
        awaitingUpload.copy(
          fileStatus     = FileStatus.Failed,
          failureDetails = Some(failureDetails),
          fileContent    = None,
          updatedAt      = updatedAt
        )

      val json =
        Json.toJson(failedUpload)(UploadRecord.format)

      (json \ "fileStatus").as[String] shouldBe
        "FAILED"

      (json \ "failureDetails").as[FailureDetails] shouldBe
        failureDetails
    }

    "preserve the original upload information after moving to Ready" in {
      val readyUpload =
        awaitingUpload.copy(
          fileStatus    = FileStatus.Ready,
          downloadUrl   = Some(downloadUrl),
          uploadDetails = Some(uploadDetails),
          fileContent   = Some(fileContent),
          updatedAt     = updatedAt
        )

      readyUpload.uploadId shouldBe
        awaitingUpload.uploadId

      readyUpload.applicationId shouldBe
        awaitingUpload.applicationId

      readyUpload.reference shouldBe
        awaitingUpload.reference

      readyUpload.uploadUrl shouldBe
        awaitingUpload.uploadUrl

      readyUpload.initiateTimestamp shouldBe
        awaitingUpload.initiateTimestamp

      readyUpload.fields shouldBe
        awaitingUpload.fields

      readyUpload.createdAt shouldBe
        awaitingUpload.createdAt
    }

    "read an awaiting upload when optional callback fields are absent" in {
      val json =
        Json
          .toJson(awaitingUpload)(UploadRecord.format)
          .as[JsObject] -
          "downloadUrl" -
          "uploadDetails" -
          "failureDetails" -
          "fileContent"

      json.validate[UploadRecord](UploadRecord.format) shouldBe
        JsSuccess(awaitingUpload)
    }

    "read None when fileContent is absent" in {
      val json =
        Json
          .toJson(awaitingUpload)(UploadRecord.format)
          .as[JsObject] -
          "fileContent"

      val result =
        json
          .validate[UploadRecord](UploadRecord.format)
          .get

      result.fileContent shouldBe None
    }

    "write file content as a Base64 string rather than a JSON array" in {
      val fileContent =
        Array[Byte](1, 2, 3, 4, 5)

      val readyUpload =
        awaitingUpload.copy(
          fileStatus     = FileStatus.Ready,
          downloadUrl    = Some(downloadUrl),
          uploadDetails  = Some(uploadDetails),
          failureDetails = None,
          fileContent    = Some(fileContent),
          updatedAt      = updatedAt
        )

      val json =
        Json.toJson(readyUpload)(
          UploadRecord.format
        )

      (json \ "fileContent").as[String] shouldBe
        Base64.getEncoder
          .encodeToString(fileContent)

      (json \ "fileContent").isInstanceOf[JsArray] shouldBe
        false
    }

    "fail to read an upload when uploadUrl is missing" in {
      val json =
        Json
          .toJson(awaitingUpload)(UploadRecord.format)
          .as[JsObject] -
          "uploadUrl"

      json.validate[UploadRecord](UploadRecord.format) shouldBe
        a[JsError]
    }

    "fail to read an upload with an unknown file status" in {
      val json =
        Json
          .toJson(awaitingUpload)(UploadRecord.format)
          .as[JsObject] +
          ("fileStatus" -> Json.toJson("UNKNOWN"))

      json.validate[UploadRecord](UploadRecord.format) shouldBe
        a[JsError]
    }

    "fail to read an upload when _id is missing" in {
      val json =
        Json
          .toJson(awaitingUpload)(UploadRecord.format)
          .as[JsObject] -
          "_id"

      json.validate[UploadRecord](UploadRecord.format) shouldBe
        a[JsError]
    }
  }
}
