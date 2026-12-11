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

import javax.inject.{Inject, Singleton}
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import java.nio.charset.StandardCharsets.UTF_8
import java.util.Base64

@Singleton
class AesEncryption @Inject() (keyStore: EncryptionKeyStore) {
  private val transformation = "AES/CBC/PKCS5Padding"

  def decrypt(encryptedValue: String): String = {
    val cipher = Cipher.getInstance(transformation)
    val decoded = Base64.getDecoder.decode(encryptedValue)
    val blockSize = cipher.getBlockSize
    val (iv, encrypted) = decoded.splitAt(blockSize)
    val actualIv = if (decoded.length == blockSize) new Array[Byte](blockSize) else iv
    val ciphertext = if (decoded.length == blockSize) decoded else encrypted

    cipher.init(Cipher.DECRYPT_MODE, keyStore.secretKey, new IvParameterSpec(actualIv))
    new String(cipher.doFinal(ciphertext), UTF_8)
  }
}
