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

package uk.gov.hmrc.euvatrefunds.services.encryption

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.Configuration

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.{IvParameterSpec, SecretKeySpec}
import scala.util.Using

class AesEncryptionSpec extends AnyWordSpec with Matchers {
  private val secretKey = new SecretKeySpec(Array.tabulate[Byte](16)(_.toByte), "AES")

  "AesEncryption.decrypt" should {
    "decrypt values encrypted with the frontend's AES-CBC format" in withAesEncryption { decrypt =>
      decrypt.decrypt(encrypt("GB29NWBK60161331926819", includeIv = true)) shouldBe "GB29NWBK60161331926819"
      decrypt.decrypt(encrypt("TESTBIC", includeIv = true))                shouldBe "TESTBIC"
    }

    "decrypt legacy values stored without the prepended IV" in withAesEncryption { decrypt =>
      decrypt.decrypt(encrypt("knowntext", includeIv = false)) shouldBe "knowntext"
    }
  }

  private def withAesEncryption(test: AesEncryption => Unit): Unit = {
    val password = "test-password".toCharArray
    val keyStoreFile: Path = Files.createTempFile("euvat-test-keystore", ".jceks")

    try {
      val keyStore = KeyStore.getInstance("JCEKS")
      keyStore.load(null, password)
      keyStore.setKeyEntry("test-key", secretKey, password, Array.empty[java.security.cert.Certificate])
      Using.resource(Files.newOutputStream(keyStoreFile))(keyStore.store(_, password))

      val configuration = Configuration(
        "encryption.keystore.keyStoreLocation" -> keyStoreFile.getParent.toString,
        "encryption.keystore.keyStore"         -> keyStoreFile.getFileName.toString,
        "encryption.keystore.type"             -> "JCEKS",
        "encryption.keystore.alias"            -> "test-key",
        "encryption.keystore.keyEntryPwd"      -> "test-password",
        "encryption.keystore.keyStorePwd"      -> "test-password"
      )

      test(new AesEncryption(new EncryptionKeyStore(configuration)))
    } finally {
      Files.deleteIfExists(keyStoreFile)
    }
  }

  private def encrypt(value: String, includeIv: Boolean): String = {
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    val iv = new Array[Byte](cipher.getBlockSize)
    cipher.init(Cipher.ENCRYPT_MODE, secretKey, new IvParameterSpec(iv))
    val ciphertext = cipher.doFinal(value.getBytes(UTF_8))
    val bytes = if (includeIv) iv ++ ciphertext else ciphertext
    Base64.getEncoder.encodeToString(bytes)
  }
}
