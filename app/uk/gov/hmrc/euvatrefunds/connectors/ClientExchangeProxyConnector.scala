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

import play.api.http.Status.OK
import uk.gov.hmrc.euvatrefunds.config.AppConfig
import uk.gov.hmrc.http.HttpReads.Implicits.*
import uk.gov.hmrc.http.client.HttpClientV2
import uk.gov.hmrc.http.{HeaderCarrier, HttpResponse, StringContextOps, UpstreamErrorResponse}

import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

@Singleton
class ClientExchangeProxyConnector @Inject() (appConfig: AppConfig, http: HttpClientV2)(implicit ec: ExecutionContext):

  private val baseUrl = appConfig.baseUrl("client-exchange-proxy") + "/client-exchange-proxy"

  def initiate(credentialId: String, agentId: String)(implicit hc: HeaderCarrier): Future[String] =
    http
      .get(url"$baseUrl/EUVAT/$credentialId/$agentId/clientlist")
      .execute[HttpResponse]
      .map { response =>
        if response.status == OK then response.body
        else throw UpstreamErrorResponse("Client download initiation failed", response.status)
      }
