/*
 * Copyright 2025 HM Revenue & Customs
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

import com.google.inject.Inject
import play.api.Configuration
import uk.gov.hmrc.euvatrefunds.connectors.{EuVatStubsConnector, RdsCacheProxyConnector}
import uk.gov.hmrc.euvatrefunds.models.requests.ClientSearch
import uk.gov.hmrc.euvatrefunds.models.responses.{ClientListDownloadStatusResponse, ClientSearchResponse, TraderKnownFactsResponse}
import uk.gov.hmrc.http.HeaderCarrier

import scala.concurrent.{ExecutionContext, Future}

class EuVatCacheService @Inject() (
  rdsDatacacheProxyConnector: RdsCacheProxyConnector,
  euVatStubsConnector: EuVatStubsConnector,
  configuration: Configuration
)(implicit ec: ExecutionContext) {

  private val cacheStubbed: Boolean = configuration.get[Boolean]("feature-switch.rds-datacache-stubbed")

  def searchClients(search: ClientSearch)(implicit hc: HeaderCarrier): Future[ClientSearchResponse] =
    if (cacheStubbed) euVatStubsConnector.searchClients(search)
    else rdsDatacacheProxyConnector.searchClients(search)

  def retrieveTraderKnownFacts(vrn: String)(implicit hc: HeaderCarrier): Future[Option[TraderKnownFactsResponse]] = {
    if (cacheStubbed) {
      euVatStubsConnector.getTraderKnownFacts(vrn).map(Option(_))
    } else {
      rdsDatacacheProxyConnector.getTraderKnownFacts().map(Option(_))
    }
  }

  def getClientListDownloadStatus(
    credentialId: String,
    serviceName: String,
    gracePeriod: Int
  )(implicit hc: HeaderCarrier): Future[ClientListDownloadStatusResponse] = {
    if (cacheStubbed) {
      euVatStubsConnector.getClientListDownloadStatus(
        credentialId,
        serviceName,
        gracePeriod
      )
    } else {
      rdsDatacacheProxyConnector.getClientListDownloadStatus(
        credentialId,
        serviceName,
        gracePeriod
      )
    }
  }

}
