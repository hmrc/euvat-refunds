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

package uk.gov.hmrc.euvatrefunds.config

import play.api.Configuration

import javax.inject.{Inject, Singleton}
import scala.concurrent.duration.FiniteDuration
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Singleton
class AppConfig @Inject() (config: Configuration):

  val appName: String = config.get[String]("appName")

  def baseUrl(service: String): String = {
    val protocol: String = config.get[String](s"microservice.services.$service.protocol")
    val host: String = config.get[String](s"microservice.services.$service.host")
    val port: String = config.get[String](s"microservice.services.$service.port")

    s"$protocol://$host:$port"
  }

  lazy val upscanCallbackBaseUrl: String = config.get[String]("upscan.callbackBaseUrl")
  lazy val upscanSuccessRedirect: String = config.get[String]("upscan.successRedirect")
  lazy val upscanErrorRedirect: String = config.get[String]("upscan.errorRedirect")
  lazy val upscanMinimumFileSize: Long = config.get[Long]("upscan.minimumFileSize")
  lazy val upscanMaximumFileSize: Long = config.get[Long]("upscan.maximumFileSize")
  lazy val validationStatusTtl: FiniteDuration = config.get[FiniteDuration]("mongodb.validationStatus.ttl")
  lazy val replaceIndexes: Boolean = config.get[Boolean]("mongodb.replaceIndexes")
  lazy val chrisSubmissionUrl: String = baseUrl("chris") + config.get[String]("microservice.services.chris.submissionPath")
  lazy val chrisHttpTimeout: FiniteDuration = config.get[FiniteDuration]("microservice.services.chris.httpTimeout")
  lazy val chrisVendorUri: String = config.get[String]("chris.vendor.uri")
  lazy val chrisVendorName: String = config.get[String]("chris.vendor.name")
  lazy val chrisVendorProduct: String = config.get[String]("chris.vendor.product")
  lazy val chrisVendorVersion: String = config.get[String]("chris.vendor.version")
  lazy val chrisFixedLengthIds: Boolean = config.getOptional[Boolean]("microservice.services.chris.fixedLengthIds").getOrElse(true)
  lazy val validateSubmissionXml: Boolean = config.getOptional[Boolean]("microservice.services.chris.validateXml").getOrElse(false)
  lazy val includeXmlNamespaces: Boolean = config.getOptional[Boolean]("microservice.services.chris.includeXmlNamespaces").getOrElse(false)
  lazy val refundCanCreateVrns: Seq[String] = config.getOptional[Seq[String]]("allowlist.refund.create.vrns").getOrElse(Seq.empty)
  lazy val refundCanAmendVrns: Seq[String] = config.getOptional[Seq[String]]("allowlist.refund.amend.vrns").getOrElse(Seq.empty)
  lazy val exemptVatRegistrationNumbers: Set[String] = (refundCanCreateVrns ++ refundCanAmendVrns).toSet
  lazy val helpdeskVrns: Seq[String] = config.getOptional[Seq[String]]("helpdeskVrn.vrns").getOrElse(Seq.empty)
  lazy val lastVatReturnDate: LocalDate = LocalDate.parse(config.get[String]("lastVatReturnDate"), DateTimeFormatter.ofPattern("ddMMyyyy"))
  lazy val serviceName: String = config.get[String]("euvat.serviceName")
  lazy val gracePeriodSeconds: Int = config.get[Int]("euvat.gracePeriodSeconds")
