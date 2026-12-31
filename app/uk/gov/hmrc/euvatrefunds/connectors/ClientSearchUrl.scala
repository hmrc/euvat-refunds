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

import uk.gov.hmrc.euvatrefunds.models.requests.ClientSearch
import uk.gov.hmrc.http.StringContextOps

import java.net.URL

private[connectors] object ClientSearchUrl:
  def apply(baseUrl: String, search: ClientSearch): URL =
    search match
      case ClientSearch.Name(value, start, count, order) =>
        url"$baseUrl/euvat/agent/client-list/search?name=$value&start=$start&count=$count&sort=0&order=$order"
      case ClientSearch.Vrn(value) =>
        url"$baseUrl/euvat/agent/client-list/search?vrn=$value&sort=1"
      case ClientSearch.AgentReference(value, start, count, order) =>
        url"$baseUrl/euvat/agent/client-list/search?agent_ref=$value&start=$start&count=$count&sort=2&order=$order"
