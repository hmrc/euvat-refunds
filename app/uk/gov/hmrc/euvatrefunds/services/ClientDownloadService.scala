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

package uk.gov.hmrc.euvatrefunds.services

import org.xml.sax.{SAXException, SAXParseException}
import org.xml.sax.helpers.DefaultHandler
import play.api.Logging
import uk.gov.hmrc.euvatrefunds.connectors.ClientExchangeProxyConnector
import uk.gov.hmrc.euvatrefunds.models.responses.ProcessWaitTimes
import uk.gov.hmrc.http.HeaderCarrier

import java.io.StringReader
import javax.inject.Inject
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource
import scala.concurrent.{ExecutionContext, Future}

class ClientDownloadService @Inject() (connector: ClientExchangeProxyConnector)(implicit ec: ExecutionContext) extends Logging:

  def initiate(credentialId: String, agentId: String)(implicit hc: HeaderCarrier): Future[ProcessWaitTimes] =
    connector.initiate(credentialId, agentId).map { xml =>
      parse(xml).getOrElse {
        logger.warn("Client download returned missing or invalid process wait times; using defaults")
        ProcessWaitTimes.default
      }
    }

  private def parse(xml: String): Option[ProcessWaitTimes] =
    val factory = DocumentBuilderFactory.newInstance()
    factory.setNamespaceAware(true)
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
    val builder = factory.newDocumentBuilder()
    builder.setErrorHandler(new DefaultHandler {
      override def error(e: SAXParseException): Unit = throw e
      override def fatalError(e: SAXParseException): Unit = throw e
    })

    try
      val root = builder.parse(new InputSource(new StringReader(xml))).getDocumentElement
      val children = root.getChildNodes
      val intervals = (0 until children.getLength).flatMap { index =>
        val child = children.item(index)
        if child.getNodeType == org.w3c.dom.Node.ELEMENT_NODE && child.getLocalName == "BusinessServiceInterval" then
          Some(child.getTextContent.trim)
        else None
      }.toList
      def positiveInt(value: String): Option[Int] = value.toIntOption.filter(_ > 0)
      for
        _ <- Option.when(root.getLocalName == "AsynchronousProcessWaitTime")(())
        browser <- positiveInt(root.getAttribute("browserInterval").trim)
        parsed = intervals.flatMap(positiveInt)
        _ <- Option.when(intervals.nonEmpty && parsed.size == intervals.size)(())
      yield ProcessWaitTimes(browser, parsed)
    catch
      case _: SAXException => None
