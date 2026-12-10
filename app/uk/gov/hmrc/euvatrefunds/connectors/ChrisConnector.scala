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

package uk.gov.hmrc.euvatrefunds.connectors

import com.google.inject.Inject
import play.api.Logging
import play.api.libs.ws.DefaultBodyWritables.writeableOf_String
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.http.client.HttpClientV2
import uk.gov.hmrc.http.{HeaderCarrier, HttpResponse, StringContextOps}
import uk.gov.hmrc.http.HttpReads.Implicits.*

import scala.concurrent.{ExecutionContext, Future}

class ChrisConnector @Inject() (
  httpClient: HttpClientV2,
  appConfig: AppConfig
)(implicit ec: ExecutionContext)
    extends Logging {

  def submitEnvelope(xml: String, correlationId: String)(implicit hc: HeaderCarrier): Future[HttpResponse] =
    httpClient
      .post(url"${appConfig.chrisSubmissionUrl}")
      .transform(_.withRequestTimeout(appConfig.chrisHttpTimeout))
      .setHeader(
        "Content-Type"  -> "application/xml",
        "Accept"        -> "application/xml",
        "CorrelationId" -> correlationId
      )
      .withBody(xml)
      .execute[HttpResponse]
      .map { response =>
        logger.info(s"ChRIS submission response status=${response.status} correlationId=$correlationId")
        response
      }
}
