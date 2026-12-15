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

import org.xml.sax.SAXException
import play.api.Configuration
import play.api.Logging
import uk.gov.hmrc.euvatrefunds.connectors.{ClientExchangeProxyConnector, EuVatStubsConnector}
import uk.gov.hmrc.euvatrefunds.models.responses.ProcessWaitTimes
import uk.gov.hmrc.http.HeaderCarrier

import javax.inject.Inject
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory
import scala.concurrent.{ExecutionContext, Future}
import scala.xml.{Elem, XML}

class ClientDownloadService @Inject() (
  connector: ClientExchangeProxyConnector,
  euVatStubsConnector: EuVatStubsConnector,
  configuration: Configuration
)(implicit ec: ExecutionContext)
    extends Logging:

  private val clientExchangeStubbed: Boolean = configuration.get[Boolean]("feature-switch.client-exchange-stubbed")

  def initiate(credentialId: String, agentId: String)(implicit hc: HeaderCarrier): Future[ProcessWaitTimes] =
    clientList(credentialId, agentId).map { xml =>
      parse(xml).getOrElse {
        logger.warn("Client download returned missing or invalid process wait times; using defaults")
        ProcessWaitTimes.default
      }
    }

  private def clientList(credentialId: String, agentId: String)(implicit hc: HeaderCarrier): Future[String] =
    if clientExchangeStubbed then euVatStubsConnector.getClientList(credentialId, agentId)
    else connector.initiate(credentialId, agentId)

  private def parse(xml: String): Option[ProcessWaitTimes] =
    val factory = SAXParserFactory.newInstance()
    factory.setNamespaceAware(true)
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    val parser = factory.newSAXParser()
    parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
    parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")

    try
      val root = XML.withSAXParser(parser).loadString(xml)
      val intervals = root.child.collect {
        case child: Elem if child.label == "BusinessServiceInterval" => child.text.trim
      }.toList
      def positiveInt(value: String): Option[Int] = value.toIntOption.filter(_ > 0)
      for
        _       <- Option.when(root.label == "AsynchronousProcessWaitTime")(())
        browser <- positiveInt(root.attribute("browserInterval").map(_.text.trim).getOrElse(""))
        parsed = intervals.flatMap(positiveInt)
        _ <- Option.when(intervals.nonEmpty && parsed.size == intervals.size)(())
      yield ProcessWaitTimes(browser, parsed)
    catch case _: SAXException => None
