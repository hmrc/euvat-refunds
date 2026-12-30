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

import com.google.inject.Inject
import play.api.{Configuration, Environment, Logging}
import org.xml.sax.SAXException

import java.io.{IOException, StringReader}
import javax.inject.Singleton
import javax.xml.transform.stream.StreamSource
import javax.xml.validation.Schema

@Singleton
class SchemaValidator @Inject() (
  configuration: Configuration,
  environment: Environment
) extends Logging {

  private lazy val fiscalisSchema =
    SchemaLoader.load(environment, Seq(configuration.get[String]("euvat.submission.schemas.fiscalis")))

  private lazy val envelopeSchema =
    SchemaLoader.load(
      environment,
      Seq(
        configuration.get[String]("euvat.submission.schemas.envelope"),
        configuration.get[String]("euvat.submission.schemas.envelopePayload")
      )
    )

  def validateFiscalis(xml: String): Unit = validate(xml, fiscalisSchema)

  def validateEnvelope(xml: String): Unit = validate(xml, envelopeSchema)

  private def validate(xml: String, schema: Schema): Unit = {
    val validator = schema.newValidator()
    try {
      validator.validate(new StreamSource(new StringReader(xml)))
    } catch {
      case ex: SAXException =>
        logger.error("Generated ChRIS submission failed XSD validation", ex)
        throw ex
      case ex: IOException =>
        logger.error("Unable to read generated ChRIS submission for XSD validation", ex)
        throw ex
    }
  }
}
