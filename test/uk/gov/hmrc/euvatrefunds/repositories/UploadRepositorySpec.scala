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

package uk.gov.hmrc.euvatrefunds.repositories

import org.mockito.Mockito.when
import org.mongodb.scala.MongoClient.DEFAULT_CODEC_REGISTRY
import org.mongodb.scala.{Document, SingleObservableFuture}
import org.scalatest.BeforeAndAfterEach
import org.scalatest.OptionValues.convertOptionToValuable
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.euvatrefunds.models.upload.*
import uk.gov.hmrc.mongo.test.MongoSupport

import java.time.Instant
import java.util.concurrent.TimeUnit
import scala.concurrent.ExecutionContext
import scala.concurrent.duration.*

class UploadRepositorySpec extends AnyWordSpec with Matchers with ScalaFutures with MockitoSugar with MongoSupport with BeforeAndAfterEach:

  implicit private val ec: ExecutionContext =
    ExecutionContext.global

  override implicit val patienceConfig: PatienceConfig =
    PatienceConfig(
      timeout  = 5.seconds,
      interval = 50.millis
    )

  private val appConfig =
    mock[AppConfig]

  when(appConfig.validationStatusTtl)
    .thenReturn(1.day)

  when(appConfig.replaceIndexes)
    .thenReturn(false)

  private val repository =
    new UploadRepository(
      mongoComponent = mongoComponent,
      appConfig      = appConfig
    )

  private val applicationId =
    12345L

  private val anotherApplicationId =
    67890L

  private val attachmentNumber = 3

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
      applicationId     = applicationId,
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

  override protected def beforeEach(): Unit =
    super.beforeEach()

    repository.collection
      .deleteMany(Document())
      .toFuture()
      .futureValue

  private def insert(
    upload: UploadRecord
  ): Unit =
    repository.collection
      .insertOne(upload)
      .toFuture()
      .futureValue

  private def assertUploadEquals(
    actual: UploadRecord,
    expected: UploadRecord
  ): Unit =
    actual.copy(fileContent = None) shouldBe
      expected.copy(fileContent = None)

    actual.fileContent.map(_.toSeq) shouldBe
      expected.fileContent.map(_.toSeq)

  private def readyUpload(
    uploadId: String = awaitingUpload.uploadId,
    reference: String = awaitingUpload.reference
  ): UploadRecord =
    awaitingUpload.copy(
      uploadId       = uploadId,
      reference      = reference,
      fileStatus     = FileStatus.Ready,
      downloadUrl    = Some(downloadUrl),
      uploadDetails  = Some(uploadDetails),
      failureDetails = None,
      fileContent    = Some(fileContent),
      updatedAt      = updatedAt
    )

  private def failedUpload(
    uploadId: String = awaitingUpload.uploadId,
    reference: String = awaitingUpload.reference
  ): UploadRecord =
    awaitingUpload.copy(
      uploadId       = uploadId,
      reference      = reference,
      fileStatus     = FileStatus.Failed,
      downloadUrl    = None,
      uploadDetails  = None,
      failureDetails = Some(failureDetails),
      fileContent    = None,
      updatedAt      = updatedAt
    )

  "findAll" should {

    "return every upload belonging to the application" in {
      val ready =
        readyUpload(
          uploadId  = "upload-ready",
          reference = "reference-ready"
        )

      val failed =
        failedUpload(
          uploadId  = "upload-failed",
          reference = "reference-failed"
        )

      val anotherApplicationUpload =
        awaitingUpload.copy(
          uploadId      = "upload-other-application",
          applicationId = anotherApplicationId,
          reference     = "reference-other-application"
        )

      insert(ready)
      insert(failed)
      insert(anotherApplicationUpload)

      val results =
        repository
          .findAll(applicationId)
          .futureValue

      results should have size 2

      val resultsById =
        results.map(upload => upload.uploadId -> upload).toMap

      assertUploadEquals(
        resultsById("upload-ready"),
        ready
      )

      assertUploadEquals(
        resultsById("upload-failed"),
        failed
      )
    }

    "return an empty sequence when the application has no uploads" in {
      repository
        .findAll(applicationId)
        .futureValue shouldBe Seq.empty
    }
  }

  "find" should {

    "return the upload matching the upload ID" in {
      insert(awaitingUpload)

      repository
        .find(awaitingUpload.uploadId)
        .futureValue shouldBe Some(awaitingUpload)
    }

    "persist and retrieve file content for a Ready upload" in {
      val ready =
        readyUpload()

      insert(ready)

      val stored =
        repository
          .find(ready.uploadId)
          .futureValue
          .value

      assertUploadEquals(
        stored,
        ready
      )

      stored.fileContent should not be empty

      stored.fileContent.value.toSeq shouldBe
        fileContent.toSeq
    }

    "return None when the upload ID does not exist" in {
      repository
        .find("unknown-upload")
        .futureValue shouldBe None
    }
  }

  "findByReference" should {

    "return the upload matching both application ID and reference" in {
      insert(awaitingUpload)

      repository
        .findByReference(
          applicationId = applicationId,
          reference     = awaitingUpload.reference
        )
        .futureValue shouldBe Some(awaitingUpload)
    }

    "return a Ready upload including its file content" in {
      val ready =
        readyUpload()

      insert(ready)

      val stored =
        repository
          .findByReference(
            applicationId = applicationId,
            reference     = ready.reference
          )
          .futureValue
          .value

      assertUploadEquals(
        stored,
        ready
      )
    }

    "return None when the reference belongs to another application" in {
      insert(awaitingUpload)

      repository
        .findByReference(
          applicationId = anotherApplicationId,
          reference     = awaitingUpload.reference
        )
        .futureValue shouldBe None
    }

    "return None when the reference does not exist" in {
      repository
        .findByReference(
          applicationId = applicationId,
          reference     = "unknown-reference"
        )
        .futureValue shouldBe None
    }
  }

  "findAwaitingUpload" should {

    "return the awaiting upload for the application" in {
      insert(awaitingUpload)

      repository
        .findAwaitingUpload(applicationId)
        .futureValue shouldBe Some(awaitingUpload)
    }

    "ignore Ready and Failed uploads" in {
      insert(
        readyUpload(
          uploadId  = "upload-ready",
          reference = "reference-ready"
        )
      )

      insert(
        failedUpload(
          uploadId  = "upload-failed",
          reference = "reference-failed"
        )
      )

      repository
        .findAwaitingUpload(applicationId)
        .futureValue shouldBe None
    }

    "return None when the application has no awaiting upload" in {
      repository
        .findAwaitingUpload(applicationId)
        .futureValue shouldBe None
    }
  }

  "replaceAwaitingUpload" should {

    "insert a new awaiting upload when no existing upload is being replaced" in {
      val result =
        repository
          .replaceAwaitingUpload(
            newUpload = awaitingUpload,
            replacing = None
          )
          .futureValue

      result shouldBe true

      repository
        .find(awaitingUpload.uploadId)
        .futureValue shouldBe Some(awaitingUpload)
    }

    "delete the upload identified by the replacing reference and insert the new upload" in {
      val existingUpload =
        awaitingUpload.copy(
          uploadId  = "upload-old",
          reference = "reference-old",
          fields = Map(
            "key" -> "reference-old"
          )
        )

      val newUpload =
        awaitingUpload.copy(
          uploadId  = "upload-new",
          reference = "reference-new",
          fields = Map(
            "key" -> "reference-new"
          )
        )

      insert(existingUpload)

      val result =
        repository
          .replaceAwaitingUpload(
            newUpload = newUpload,
            replacing = Some(existingUpload.reference)
          )
          .futureValue

      result shouldBe true

      repository
        .find(existingUpload.uploadId)
        .futureValue shouldBe None

      repository
        .find(newUpload.uploadId)
        .futureValue shouldBe Some(newUpload)
    }

    "only delete the replacement upload belonging to the same application" in {
      val uploadForAnotherApplication =
        awaitingUpload.copy(
          uploadId      = "upload-other",
          applicationId = anotherApplicationId,
          reference     = "shared-replacement-reference"
        )

      val newUpload =
        awaitingUpload.copy(
          uploadId  = "upload-new",
          reference = "reference-new"
        )

      insert(uploadForAnotherApplication)

      repository
        .replaceAwaitingUpload(
          newUpload = newUpload,
          replacing = Some("shared-replacement-reference")
        )
        .futureValue shouldBe true

      repository
        .find(uploadForAnotherApplication.uploadId)
        .futureValue shouldBe Some(uploadForAnotherApplication)

      repository
        .find(newUpload.uploadId)
        .futureValue shouldBe Some(newUpload)
    }

    "reject a Ready upload" in {
      val ready =
        readyUpload()

      val thrown =
        repository
          .replaceAwaitingUpload(
            newUpload = ready,
            replacing = None
          )
          .failed
          .futureValue

      thrown shouldBe an[IllegalArgumentException]

      thrown.getMessage should include(
        FileStatus.AwaitingUpload.jsonValue
      )

      thrown.getMessage should include(
        FileStatus.Ready.jsonValue
      )

      repository
        .find(ready.uploadId)
        .futureValue shouldBe None
    }

    "reject a Failed upload" in {
      val failed =
        failedUpload()

      val thrown =
        repository
          .replaceAwaitingUpload(
            newUpload = failed,
            replacing = None
          )
          .failed
          .futureValue

      thrown shouldBe an[IllegalArgumentException]

      thrown.getMessage should include(
        FileStatus.AwaitingUpload.jsonValue
      )

      thrown.getMessage should include(
        FileStatus.Failed.jsonValue
      )

      repository
        .find(failed.uploadId)
        .futureValue shouldBe None
    }

    "return false when the upload ID already exists" in {
      insert(awaitingUpload)

      val result =
        repository
          .replaceAwaitingUpload(
            newUpload = awaitingUpload,
            replacing = None
          )
          .futureValue

      result shouldBe false
    }
  }

  "updateAwaitingUpload" should {

    "atomically change an awaiting upload to Ready" in {
      insert(awaitingUpload)

      val ready =
        readyUpload()

      val result =
        repository
          .updateAwaitingUpload(ready)
          .futureValue

      result shouldBe true

      val stored =
        repository
          .find(awaitingUpload.uploadId)
          .futureValue
          .value

      assertUploadEquals(
        stored,
        ready
      )
    }

    "store the downloaded file content when transitioning to Ready" in {
      insert(awaitingUpload)

      val ready =
        readyUpload()

      repository
        .updateAwaitingUpload(ready)
        .futureValue shouldBe true

      val stored =
        repository
          .find(awaitingUpload.uploadId)
          .futureValue
          .value

      stored.fileContent should not be empty

      stored.fileContent.value.toSeq shouldBe
        fileContent.toSeq
    }

    "atomically change an awaiting upload to Failed" in {
      insert(awaitingUpload)

      val failed =
        failedUpload()

      val result =
        repository
          .updateAwaitingUpload(failed)
          .futureValue

      result shouldBe true

      repository
        .find(awaitingUpload.uploadId)
        .futureValue shouldBe Some(failed)
    }

    "return false when the upload has already been handled" in {
      val storedReadyUpload =
        readyUpload()

      insert(storedReadyUpload)

      val failedUpdate =
        storedReadyUpload.copy(
          fileStatus     = FileStatus.Failed,
          downloadUrl    = None,
          uploadDetails  = None,
          failureDetails = Some(failureDetails),
          fileContent    = None
        )

      val result =
        repository
          .updateAwaitingUpload(failedUpdate)
          .futureValue

      result shouldBe false

      val stored =
        repository
          .find(storedReadyUpload.uploadId)
          .futureValue
          .value

      assertUploadEquals(
        stored,
        storedReadyUpload
      )
    }

    "return false when the upload ID does not exist" in {
      val ready =
        readyUpload()

      repository
        .updateAwaitingUpload(ready)
        .futureValue shouldBe false
    }

    "reject AwaitingUpload as a callback target status" in {
      val thrown =
        repository
          .updateAwaitingUpload(awaitingUpload)
          .failed
          .futureValue

      thrown shouldBe an[IllegalArgumentException]

      thrown.getMessage should include(
        FileStatus.Ready.jsonValue
      )

      thrown.getMessage should include(
        FileStatus.Failed.jsonValue
      )

      thrown.getMessage should include(
        FileStatus.AwaitingUpload.jsonValue
      )
    }

    "not modify the stored upload when the callback target status is invalid" in {
      insert(awaitingUpload)

      repository
        .updateAwaitingUpload(awaitingUpload)
        .failed
        .futureValue shouldBe an[IllegalArgumentException]

      repository
        .find(awaitingUpload.uploadId)
        .futureValue shouldBe Some(awaitingUpload)
    }
  }

  "deleteFileContent" should {

    "remove file content from an existing Ready upload" in {
      val ready =
        readyUpload()

      insert(ready)

      val result =
        repository
          .deleteFileContent(ready.uploadId)
          .futureValue

      result shouldBe true

      val stored =
        repository
          .find(ready.uploadId)
          .futureValue
          .value

      stored.fileContent shouldBe None
    }

    "leave all other upload data unchanged when removing file content" in {
      val ready =
        readyUpload()

      insert(ready)

      repository
        .deleteFileContent(ready.uploadId)
        .futureValue shouldBe true

      val stored =
        repository
          .find(ready.uploadId)
          .futureValue
          .value

      stored.copy(fileContent = None) shouldBe
        ready.copy(fileContent = None)
    }

    "retain the Ready status and upload metadata after removing file content" in {
      val ready =
        readyUpload()

      insert(ready)

      repository
        .deleteFileContent(ready.uploadId)
        .futureValue shouldBe true

      val stored =
        repository
          .find(ready.uploadId)
          .futureValue
          .value

      stored.fileStatus shouldBe
        FileStatus.Ready

      stored.downloadUrl shouldBe
        Some(downloadUrl)

      stored.uploadDetails shouldBe
        Some(uploadDetails)

      stored.failureDetails shouldBe None
    }

    "return false when the upload does not exist" in {
      repository
        .deleteFileContent("unknown-upload")
        .futureValue shouldBe false
    }

    "return false when file content has already been removed" in {
      val readyWithoutContent =
        readyUpload().copy(
          fileContent = None
        )

      insert(readyWithoutContent)

      repository
        .deleteFileContent(readyWithoutContent.uploadId)
        .futureValue shouldBe false
    }
  }

  "deleteUpload" should {

    "delete the upload matching the application ID and reference" in {
      insert(awaitingUpload)

      repository
        .deleteUpload(
          applicationId = applicationId,
          reference     = awaitingUpload.reference
        )
        .futureValue shouldBe true

      repository
        .find(awaitingUpload.uploadId)
        .futureValue shouldBe None
    }

    "keep the application's other uploads" in {
      val ready =
        readyUpload(
          uploadId  = "upload-ready",
          reference = "reference-ready"
        )

      insert(awaitingUpload)
      insert(ready)

      repository
        .deleteUpload(
          applicationId = applicationId,
          reference     = awaitingUpload.reference
        )
        .futureValue shouldBe true

      assertUploadEquals(
        repository
          .find(ready.uploadId)
          .futureValue
          .value,
        ready
      )
    }

    "return false and keep the upload when it belongs to another application" in {
      insert(awaitingUpload)

      repository
        .deleteUpload(
          applicationId = anotherApplicationId,
          reference     = awaitingUpload.reference
        )
        .futureValue shouldBe false

      repository
        .find(awaitingUpload.uploadId)
        .futureValue shouldBe Some(awaitingUpload)
    }

    "return false when the reference does not exist" in {
      repository
        .deleteUpload(
          applicationId = applicationId,
          reference     = "unknown-reference"
        )
        .futureValue shouldBe false
    }
  }

  "markAddedToCande" should {

    "remove the file content from an existing Ready upload" in {
      val ready = readyUpload()

      insert(ready)

      repository
        .markAddedToCande(
          uploadId         = ready.uploadId,
          attachmentNumber = attachmentNumber
        )
        .futureValue shouldBe true

      repository
        .find(ready.uploadId)
        .futureValue
        .value
        .fileContent shouldBe None
    }

    "store the attachment number" in {
      val ready = readyUpload()

      insert(ready)

      repository
        .markAddedToCande(
          uploadId         = ready.uploadId,
          attachmentNumber = attachmentNumber
        )
        .futureValue shouldBe true

      repository
        .find(ready.uploadId)
        .futureValue
        .value
        .attachmentNumber shouldBe Some(attachmentNumber)
    }

    "leave all other upload data unchanged" in {
      val ready = readyUpload()

      insert(ready)

      repository
        .markAddedToCande(
          uploadId         = ready.uploadId,
          attachmentNumber = attachmentNumber
        )
        .futureValue shouldBe true

      val stored =
        repository
          .find(ready.uploadId)
          .futureValue
          .value

      stored.copy(fileContent = None, attachmentNumber = None) shouldBe
        ready.copy(fileContent = None)
    }

    "return false when the upload does not exist" in {
      repository
        .markAddedToCande(
          uploadId         = "unknown-upload",
          attachmentNumber = attachmentNumber
        )
    }
  }

  "deleteAttachmentNumber" should {

    "delete the upload matching the application ID, attachment number and file name" in {
      val addedToCande =
        readyUpload().copy(
          fileContent      = None,
          attachmentNumber = Some(attachmentNumber)
        )

      insert(addedToCande)

      repository
        .deleteByAttachmentNumber(
          applicationId    = applicationId,
          attachmentNumber = attachmentNumber,
          fileName         = uploadDetails.fileName
        )
        .futureValue shouldBe true

      repository
        .find(addedToCande.uploadId)
        .futureValue shouldBe None
    }

    "keep the applications other uploads" in {
      val addedToCande =
        readyUpload().copy(
          fileContent      = None,
          attachmentNumber = Some(attachmentNumber)
        )

      val otherAttachment =
        addedToCande.copy(
          uploadId         = "upload-other",
          reference        = "reference-other",
          attachmentNumber = Some(attachmentNumber + 1)
        )

      insert(addedToCande)
      insert(otherAttachment)

      repository
        .deleteByAttachmentNumber(
          applicationId    = applicationId,
          attachmentNumber = attachmentNumber,
          fileName         = uploadDetails.fileName
        )
        .futureValue shouldBe true

      repository
        .find(otherAttachment.uploadId)
        .futureValue shouldBe Some(otherAttachment)
    }

    "return false and keep the upload when the file name does not match" in {
      val addedToCande =
        readyUpload().copy(
          fileContent      = None,
          attachmentNumber = Some(attachmentNumber)
        )

      insert(addedToCande)

      repository
        .deleteByAttachmentNumber(
          applicationId    = applicationId,
          attachmentNumber = attachmentNumber,
          fileName         = "different.pdf"
        )
        .futureValue shouldBe false

      repository
        .find(addedToCande.uploadId)
        .futureValue shouldBe Some(addedToCande)
    }

    "return false and keep the upload when it belongs to another application" in {
      val addedToCande =
        readyUpload().copy(
          fileContent      = None,
          attachmentNumber = Some(attachmentNumber)
        )

      insert(addedToCande)

      repository
        .deleteByAttachmentNumber(
          applicationId    = anotherApplicationId,
          attachmentNumber = attachmentNumber,
          fileName         = uploadDetails.fileName
        )
        .futureValue shouldBe false

      repository
        .find(addedToCande.uploadId)
        .futureValue shouldBe Some(addedToCande)
    }

    "return false when no upload has the attachmentNumber" in {
      repository
        .deleteByAttachmentNumber(
          applicationId    = applicationId,
          attachmentNumber = attachmentNumber,
          fileName         = uploadDetails.fileName
        )
        .futureValue shouldBe false
    }
  }

  "indexes" should {

    "define the TTL index on updatedAt" in {
      val indexes =
        UploadRepository.indexes(
          ttlInSeconds = 86400L
        )

      val ttlIndex =
        indexes.find(
          _.getOptions.getName == "updatedAt-ttl-index"
        )

      ttlIndex should not be empty

      ttlIndex.value.getOptions
        .getExpireAfter(
          TimeUnit.SECONDS
        ) shouldBe 86400L
    }

    "define a non-unique applicationId index" in {
      val indexes =
        UploadRepository.indexes(
          ttlInSeconds = 86400L
        )

      val applicationIndex =
        indexes.find(
          _.getOptions.getName == "applicationId-index"
        )

      applicationIndex should not be empty

      applicationIndex.value.getOptions.isUnique shouldBe false
    }

    "define a unique reference index" in {
      val indexes =
        UploadRepository.indexes(
          ttlInSeconds = 86400L
        )

      val referenceIndex =
        indexes.find(
          _.getOptions.getName == "reference-index"
        )

      referenceIndex should not be empty

      referenceIndex.value.getOptions.isUnique shouldBe true
    }

    "define a partial unique index for awaiting uploads" in {
      val indexes =
        UploadRepository.indexes(
          ttlInSeconds = 86400L
        )

      val awaitingUploadIndex =
        indexes.find(
          _.getOptions.getName ==
            "applicationId-awaiting-upload-index"
        )

      awaitingUploadIndex should not be empty

      val index =
        awaitingUploadIndex.value

      index.getOptions.isUnique shouldBe true

      val partialFilter =
        index.getOptions.getPartialFilterExpression
          .toBsonDocument(
            classOf[org.bson.BsonDocument],
            DEFAULT_CODEC_REGISTRY
          )

      partialFilter
        .getString("fileStatus")
        .getValue shouldBe
        FileStatus.AwaitingUpload.jsonValue
    }

    "use the existing collection name" in {
      UploadRepository.collectionName shouldBe
        "euvat-validation-status"
    }
  }
