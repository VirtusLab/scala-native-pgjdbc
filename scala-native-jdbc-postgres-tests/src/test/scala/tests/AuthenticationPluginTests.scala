/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.Connection
import java.util.Properties
import java.util.function.Consumer

import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion
import org.postgresql.plugin.{AuthenticationPlugin, AuthenticationRequestType}
import org.postgresql.util.PSQLException

/** Ported from pgjdbc's org.postgresql.test.plugin.AuthenticationPluginTest.java.
  *
  * Needs a privileged (superuser) connection to create the users, and a pg_hba.conf rule for the test
  * database with method `md5`: an md5-stored password then authenticates with MD5 and a SCRAM-stored
  * one with SASL (a `scram-sha-256` rule would refuse the md5 user).
  */
class AuthenticationPluginTests extends munit.FunSuite:
  import AuthenticationPluginTests.*

  // pgjdbc: no @Timeout. 30s is munit's default anyway; stated explicitly so a stuck authentication
  // exchange fails the test instead of hanging the run.
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  override def beforeAll(): Unit =
    TestUtil.assumeHaveMinimumServerVersion(ServerVersion.v10)

  private def testAuthPlugin(username: String, passwordEncryption: String, expectedType: AuthenticationRequestType): Unit =
    createRole(username, passwordEncryption, "DUMMY-" + expectedType.toString)
    try
      val props = new Properties()
      props.setProperty(PGProperty.AUTHENTICATION_PLUGIN_CLASS_NAME.getName(), classOf[DummyAuthenticationPlugin].getName)
      PGProperty.USER.set(props, username)

      val wasCalled = Array(false)
      DummyAuthenticationPlugin.onGetPassword = (tpe => {
        wasCalled(0) = true
        assertEquals(tpe, expectedType, "The authentication type should match")
      }): Consumer[AuthenticationRequestType]
      val conn = TestUtil.openDB(props)
      try assert(wasCalled(0), "The custom authentication plugin should be invoked")
      finally conn.close()
    finally dropRole(username)

  test("authPluginMD5") {
    testAuthPlugin("auth_plugin_test_md5", "md5", AuthenticationRequestType.MD5_PASSWORD)
  }

  test("authPluginSASL") {
    testAuthPlugin("auth_plugin_test_sasl", "scram-sha-256", AuthenticationRequestType.SASL)
  }

  private def createRole(username: String, passwordEncryption: String, password: String): Unit =
    val conn = TestUtil.openPrivilegedDB()
    try
      TestUtil.execute(conn, "SET password_encryption='" + passwordEncryption + "'")
      TestUtil.execute(conn, "DROP ROLE IF EXISTS " + username)
      TestUtil.execute(conn, "CREATE USER " + username + " WITH PASSWORD '" + password + "'")
    finally conn.close()

  private def dropRole(username: String): Unit =
    val conn = TestUtil.openPrivilegedDB()
    try TestUtil.execute(conn, "DROP ROLE IF EXISTS " + username)
    finally conn.close()

end AuthenticationPluginTests

object AuthenticationPluginTests:

  /** pgjdbc's nested `public static class DummyAuthenticationPlugin`, instantiated by the driver from
    * its class name (on Scala Native through the reflective-instantiation registry, which
    * AuthenticationPlugin's @EnableReflectiveInstantiation covers).
    */
  class DummyAuthenticationPlugin extends AuthenticationPlugin:
    @throws[PSQLException]
    override def getPassword(`type`: AuthenticationRequestType): Array[Char] | Null =
      DummyAuthenticationPlugin.onGetPassword.accept(`type`)

      // Ex: "MD5" => "DUMMY-MD5"
      ("DUMMY-" + `type`.toString).toCharArray

  object DummyAuthenticationPlugin:
    // pgjdbc: a plain private static field; @volatile is defensive (the driver calls the plugin on the
    // thread that opens the connection, so it is not needed for correctness).
    @volatile var onGetPassword: Consumer[AuthenticationRequestType] = null

end AuthenticationPluginTests
