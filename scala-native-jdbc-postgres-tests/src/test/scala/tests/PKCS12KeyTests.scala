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
import java.sql.Connection
import java.util.Properties
import javax.security.auth.callback.{Callback, CallbackHandler, PasswordCallback, UnsupportedCallbackException}
import javax.security.auth.x500.X500Principal

import org.postgresql.PGProperty
import org.postgresql.ssl.PKCS12KeyManager

/** Ported from pgjdbc's PKCS12KeyTest.java. */
class PKCS12KeyTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  test("TestGoodClientP12") {
    TestUtil.assumeSslTestsEnabled()

    val props = new Properties()
    TestUtil.setTestUrlProperty(props, PGProperty.PG_DBNAME, "hostssldb")
    PGProperty.SSL_MODE.set(props, "prefer")
    PGProperty.SSL_KEY.set(props, TestUtil.getSslTestCertPath("goodclient.p12"))

    val conn = TestUtil.openDB(props)
    try
      val sslUsed = TestUtil.queryForBoolean(conn, "SELECT ssl_is_used()")
      assert(sslUsed, "SSL should be in use")
    finally
      TestUtil.closeDB(conn)
  }

  test("TestChooseClientAlias") {
    val pkcs12KeyManager = new PKCS12KeyManager(
      TestUtil.getSslTestCertPath("goodclient.p12"),
      new TestCallbackHandler("sslpwd")
    )
    val testPrincipal = new X500Principal("CN=root certificate, O=PgJdbc test, ST=CA, C=US")
    val issuers: Array[java.security.Principal] = Array(testPrincipal)

    val validKeyType = pkcs12KeyManager.chooseClientAlias(Array("RSA"), issuers, null)
    assertNotEquals(validKeyType, null)

    val ignoresCase = pkcs12KeyManager.chooseClientAlias(Array("rsa"), issuers, null)
    assertNotEquals(ignoresCase, null)

    val invalidKeyType = pkcs12KeyManager.chooseClientAlias(Array("EC"), issuers, null)
    assertEquals(invalidKeyType, null)

    val containsValidKeyType = pkcs12KeyManager.chooseClientAlias(Array("EC", "RSA"), issuers, null)
    assertNotEquals(containsValidKeyType, null)

    val ignoresBlank = pkcs12KeyManager.chooseClientAlias(Array.empty[String], issuers, null)
    assertNotEquals(ignoresBlank, null)
  }

class TestCallbackHandler(password: String) extends CallbackHandler:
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
