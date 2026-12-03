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

package uk.gov.hmrc.euvatrefunds.services.chrisUtils

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.{Environment, Mode}

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import javax.xml.validation.Schema
import org.xml.sax.SAXException

class SchemaLoaderSpec extends AnyWordSpec with Matchers {

  private val environment =
    new Environment(new File("."), getClass.getClassLoader, Mode.Test)

  "SchemaLoader" should {
    "load the Fiscalis schema" in {
      val schema: Schema = SchemaLoader.load(environment, Seq("conf/xsds/vatrefund_v1.xsd"))

      schema should not be null
    }

    "load the ChRIS envelope and payload schemas together" in {
      val schema = SchemaLoader.load(
        environment,
        Seq("conf/xsds/ChRISEnvelope-v2-1.xsd", "conf/xsds/VATRefundRequest.xsd")
      )

      schema should not be null
    }

    "fail with the missing configured path when a schema file does not exist" in {
      val exception = intercept[IllegalStateException] {
        SchemaLoader.load(environment, Seq("conf/xsds/missing.xsd"))
      }

      exception.getMessage shouldBe "ChRIS schema file not found: conf/xsds/missing.xsd"
    }

    "wrap schema parsing errors" in {
      val directory = Files.createTempDirectory("invalid-chris-schema")
      val schemaFile = directory.resolve("invalid.xsd")
      Files.write(schemaFile, "not an XML schema".getBytes(StandardCharsets.UTF_8))
      val tempEnvironment = new Environment(directory.toFile, getClass.getClassLoader, Mode.Test)

      try {
        val exception = intercept[IllegalStateException] {
          SchemaLoader.load(tempEnvironment, Seq("invalid.xsd"))
        }

        exception.getMessage shouldBe "Unable to load ChRIS submission schemas"
        exception.getCause   shouldBe a[SAXException]
      } finally {
        Files.deleteIfExists(schemaFile)
        Files.deleteIfExists(directory)
      }
    }
  }
}
