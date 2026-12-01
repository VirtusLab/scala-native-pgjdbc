/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.IOException
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import javax.security.auth.callback.{Callback, CallbackHandler, PasswordCallback, UnsupportedCallbackException}
import javax.security.auth.x500.X500Principal

import org.postgresql.ssl.PKCS12KeyManager

/** Ported from pgjdbc's PKCS12KeyManagerTest.java. */
class PKCS12KeyManagerTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  test("chooseClientAlias") {
    val pkcs12KeyManager = new PKCS12KeyManager(
      TestUtil.getSslTestCertPath("goodclient.p12"),
      new PKCS12KeyManagerTestCallbackHandler("sslpwd")
    )
    val testPrincipal = new X500Principal("CN=root certificate, O=PgJdbc test, ST=CA, C=US")
    val issuers: Array[Principal] = Array(testPrincipal)

    val validKeyType = pkcs12KeyManager.chooseClientAlias(Array("RSA"), issuers, null)
    assertNotEquals(validKeyType, null, "Valid RSA key type should return non-null alias")

    val ignoresCase = pkcs12KeyManager.chooseClientAlias(Array("rsa"), issuers, null)
    assertNotEquals(ignoresCase, null, "Key type lookup should be case-insensitive")

    val invalidKeyType = pkcs12KeyManager.chooseClientAlias(Array("EC"), issuers, null)
    assertEquals(invalidKeyType, null, "Invalid key type EC should return null")

    val containsValidKeyType = pkcs12KeyManager.chooseClientAlias(Array("EC", "RSA"), issuers, null)
    assertNotEquals(containsValidKeyType, null, "Should find alias when valid key type is in array")

    val ignoresBlank = pkcs12KeyManager.chooseClientAlias(Array.empty[String], issuers, null)
    assertNotEquals(ignoresBlank, null, "Empty key types array should still return alias")

    val pk = pkcs12KeyManager.getPrivateKey("user")
    assertNotEquals(pk, null, "Private key should not be null")

    val chain = pkcs12KeyManager.getCertificateChain("user")
    assertNotEquals(chain, null, "Certificate chain should not be null")
  }

class PKCS12KeyManagerTestCallbackHandler(password: String) extends CallbackHandler:
  private val passwordChars: Array[Char] =
    if password != null then password.toCharArray else null

  override def handle(callbacks: Array[Callback]): Unit =
    for callback <- callbacks do
      callback match
        case pwdCallback: PasswordCallback =>
          if passwordChars != null then
            pwdCallback.setPassword(passwordChars)
        case _ =>
          throw new UnsupportedCallbackException(callback)
