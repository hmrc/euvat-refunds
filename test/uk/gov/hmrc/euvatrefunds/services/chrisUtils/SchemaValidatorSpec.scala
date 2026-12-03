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

import com.typesafe.config.ConfigFactory
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.{Configuration, Environment, Mode}

import java.io.File
import org.xml.sax.SAXException

class SchemaValidatorSpec extends AnyWordSpec with Matchers {

  private val configuration = Configuration(
    ConfigFactory.parseString(
      """
        |euvat.submission.schemas.fiscalis = "conf/xsds/vatrefund_v1.xsd"
        |euvat.submission.schemas.envelope = "conf/xsds/ChRISEnvelope-v2-1.xsd"
        |euvat.submission.schemas.envelopePayload = "conf/xsds/VATRefundRequest.xsd"
        |""".stripMargin
    )
  )

  private val validator =
    new SchemaValidator(configuration, new Environment(new File("."), getClass.getClassLoader, Mode.Test))

  "SchemaValidator" should {
    "propagate Fiscalis XSD validation errors" in {
      intercept[SAXException] {
        validator.validateFiscalis("<invalid/>")
      }
    }

    "propagate ChRIS envelope XSD validation errors" in {
      intercept[SAXException] {
        validator.validateEnvelope("<invalid/>")
      }
    }
  }
}
