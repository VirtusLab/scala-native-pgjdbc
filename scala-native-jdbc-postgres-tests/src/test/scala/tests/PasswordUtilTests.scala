/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.security.SecureRandom
import java.sql.{Connection, SQLException}
import java.util.{Arrays, Properties}

import org.postgresql.PGConnection
import org.postgresql.core.{ServerVersion, Utils}
import org.postgresql.util.PasswordUtil

/** Ported from pgjdbc's org.postgresql.test.util.PasswordUtilTest.java.
  *
  * Needs a privileged (superuser) connection (CREATE USER, reading pg_shadow) and a pg_hba.conf rule
  * for the test database with method `md5`, so that both md5- and SCRAM-stored passwords authenticate.
  */
class PasswordUtilTests extends munit.FunSuite:
  import PasswordUtilTests.*

  // pgjdbc: no timeout. Each test creates 7 users and opens ~5 connections per user (SCRAM key derivation
  // included), which can exceed munit's 30s default, so the bound is raised rather than dropped.
  override val munitTimeout = scala.concurrent.duration.Duration(120, "s")

  /** pgjdbc's @DisabledIfServerVersionBelow("10.0"). */
  private def disabledIfServerVersionBelow10(): Unit =
    TestUtil.assumeHaveMinimumServerVersion(ServerVersion.v10)

  test("encodePasswordWithServersPasswordEncryption") {
    disabledIfServerVersionBelow10()
    val conn = TestUtil.openPrivilegedDB()
    val encryptionType =
      try TestUtil.queryForString(conn, "SHOW password_encryption")
      finally conn.close()
    testUserPassword(encryptionType)
  }

  test("alterUserPasswordSupportsNullEncoding") {
    disabledIfServerVersionBelow10()
    testUserPassword(null)
  }

  test("mD5") {
    testUserPassword("md5")
  }

  test("encryptionTypeValueOfOn") {
    disabledIfServerVersionBelow10()
    testUserPassword("on")
  }

  test("encryptionTypeValueOfOff") {
    disabledIfServerVersionBelow10()
    testUserPassword("off")
  }

  test("scramSha256") {
    disabledIfServerVersionBelow10()
    testUserPassword("scram-sha-256")
  }

  test("customScramParams") {
    disabledIfServerVersionBelow10()
    val username = "test_password_" + randomSuffix()
    val password = "t0pSecret" + randomSuffix()
    val salt = new Array[Byte](32)
    rng.nextBytes(salt)
    val iterations = 12345
    val encodedPassword = PasswordUtil.encodeScramSha256(password.toCharArray, iterations, salt)
    assert(
      encodedPassword.startsWith("SCRAM-SHA-256$" + iterations + ":"),
      "encoded password should have custom iteration count"
    )
    testUserPassword("scram-sha-256", username, password, encodedPassword)
  }

  test("unknownEncryptionType") {
    val username = "test_password_" + randomSuffix()
    val password = "t0pSecret" + randomSuffix()
    val passwordChars = password.toCharArray
    intercept[SQLException] {
      PasswordUtil.encodePassword(username, passwordChars, "not-a-real-encryption-type")
    }
    assertWiped(passwordChars)
  }

end PasswordUtilTests

object PasswordUtilTests:
  private val rng = new SecureRandom()

  private def randomSuffix(): String =
    java.lang.Long.toHexString(rng.nextLong())

  private def assertValidUsernamePassword(user: String, password: String): Unit =
    val props = new Properties()
    props.setProperty("user", user)
    props.setProperty("password", password)
    try
      val conn = TestUtil.openDB(props)
      try
        val actualUser = TestUtil.queryForString(conn, "SELECT USER")
        munit.Assertions.assertEquals(actualUser, user, "User should match")
      finally conn.close()
    catch
      case e: SQLException =>
        throw new RuntimeException("Failed to authenticate using supplied user and password", e)

  private def assertInvalidUsernamePassword(user: String, password: String): Unit =
    val props = new Properties()
    props.setProperty("user", user)
    props.setProperty("password", password)
    // pgjdbc passes the clue "User should not be able to authenticate"; munit's intercept takes no clue.
    munit.Assertions.intercept[SQLException] {
      val conn = TestUtil.openDB(props)
      try conn.getSchema() // Do something with conn to appease checkstyle
      finally conn.close()
    }

  private def assertWiped(passwordChars: Array[Char]): Unit =
    val expected = Arrays.copyOf(passwordChars, passwordChars.length)
    Arrays.fill(passwordChars, 0.toChar)
    munit.Assertions.assert(
      Arrays.equals(passwordChars, expected),
      "password array should be all zeros after use"
    )

  private def testUserPassword(
      encryptionType: String | Null,
      username: String,
      password: String,
      encodedPassword: String
  ): Unit =
    val escapedUsername = Utils.escapeIdentifier(null, username).toString

    try
      val superConn = TestUtil.openPrivilegedDB()
      try
        TestUtil.execute(
          superConn,
          "CREATE USER " //
            + escapedUsername //
            + " WITH PASSWORD '" + encodedPassword + "'"
        )

        val shadowPass = TestUtil.queryForString(
          superConn, //
          "SELECT passwd FROM pg_shadow WHERE usename = ?",
          username
        )
        munit.Assertions.assertEquals(encodedPassword, shadowPass, "pg_shadow value of password must match encoded")

        // We should be able to log in using our new user:
        assertValidUsernamePassword(username, password)
        // We also check that we cannot log in with the wrong password to ensure that
        // the server is not simply trusting everything
        assertInvalidUsernamePassword(username, "Bad Password:" + password)

        val newPassword = "mySecretNewPassword" + randomSuffix()
        val pgConn = superConn.unwrap(classOf[PGConnection])
        val newPasswordChars = newPassword.toCharArray
        pgConn.alterUserPassword(username, newPasswordChars, encryptionType)
        munit.Assertions.assertNotEquals(
          String.valueOf(newPasswordChars),
          newPassword,
          "newPassword char[] array should be wiped and not match original after encoding"
        )
        assertWiped(newPasswordChars)

        // We should be able to log in using our new password
        assertValidUsernamePassword(username, newPassword)
        // We also check that we cannot log in with the wrong password to ensure that
        // the server is not simply trusting everything
        assertInvalidUsernamePassword(username, "Bad Password:" + newPassword)
      finally superConn.close()
    finally
      try
        val superConn = TestUtil.openPrivilegedDB()
        try TestUtil.execute(superConn, "DROP USER " + escapedUsername)
        finally superConn.close()
      catch case _: Exception => ()

  private def testUserPassword(encryptionType: String | Null, username: String, password: String): Unit =
    val passwordChars = password.toCharArray
    val encodedPassword = PasswordUtil.encodePassword(
      username,
      passwordChars,
      if encryptionType == null then "scram-sha-256" else encryptionType
    )
    munit.Assertions.assertNotEquals(
      String.valueOf(passwordChars),
      password,
      "password char[] array should be wiped and not match original password after encoding"
    )
    assertWiped(passwordChars)
    testUserPassword(encryptionType, username, password, encodedPassword)

  private def testUserPassword(encryptionTypeArg: String | Null): Unit =
    var encryptionType = encryptionTypeArg
    var username = "test_password_"
    val password = "t0pSecret" + randomSuffix()
    if encryptionType == null then encryptionType = "scram-sha-256"
    if encryptionType == "md5" then username += "md5" + randomSuffix()
    else username += "scram" + randomSuffix()

    testUserPassword(encryptionType, username, password)
    testUserPassword(encryptionType, username, "password with spaces")
    testUserPassword(encryptionType, username, "password with single ' quote'")
    testUserPassword(encryptionType, username, "password with double \" quote'")
    testUserPassword(encryptionType, username + " with spaces", password)
    testUserPassword(encryptionType, username + " with single ' quote", password)
    testUserPassword(encryptionType, username + " with single \" quote", password)

end PasswordUtilTests
