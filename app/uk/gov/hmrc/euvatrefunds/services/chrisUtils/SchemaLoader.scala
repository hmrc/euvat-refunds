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

import org.xml.sax.SAXException
import play.api.Environment

import javax.xml.transform.Source
import javax.xml.XMLConstants
import javax.xml.transform.stream.StreamSource
import javax.xml.validation.{Schema, SchemaFactory}

object SchemaLoader {

  def load(environment: Environment, paths: Seq[String]): Schema = {
    val sources = paths.map { path =>
      val file = environment.getFile(path)
      if (!file.isFile) {
        throw new IllegalStateException(s"ChRIS schema file not found: $path")
      }
      val source = new StreamSource(file)
      source.setSystemId(file.toURI.toString)
      source
    }

    try {
      SchemaFactory
        .newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
        .newSchema(sources.toArray[Source])
    } catch {
      case ex: SAXException =>
        throw new IllegalStateException("Unable to load ChRIS submission schemas", ex)
    }
  }
}
