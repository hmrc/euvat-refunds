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

import play.api.libs.json.*
import uk.gov.hmrc.euvatrefunds.models.upload.{FailureDetails, FileStatus}

final case class UploadSummary(
  uploadId: String,
  reference: String,
  fileStatus: FileStatus,
  fileName: Option[String],
  uploadUrl: String,
  fields: Option[Map[String, String]] = None,
  failureDetails: Option[FailureDetails]
)

object UploadSummary {

  implicit val writes: OWrites[UploadSummary] = (uploadSummary: UploadSummary) => {
    val mandatoryFields = Json.obj(
      "uploadId"   -> uploadSummary.uploadId,
      "reference"  -> uploadSummary.reference,
      "fileStatus" -> uploadSummary.fileStatus
    )

    (uploadSummary.uploadUrl, uploadSummary.fields) match {
      case (url, Some(fields)) => mandatoryFields + ("uploadUrl" -> Json.toJson(url)) + ("fields" -> Json.toJson(fields))
      case _                   => mandatoryFields
    }
  }

  implicit val format: OFormat[UploadSummary] = Json.format[UploadSummary]
}
