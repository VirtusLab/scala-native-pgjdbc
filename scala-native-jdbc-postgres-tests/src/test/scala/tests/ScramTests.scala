/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, DriverManager, SQLException}
import java.util.Properties

import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion
import org.postgresql.util.PSQLState

/** Ported from pgjdbc's org.postgresql.jdbc.ScramTest.java.
  *
  * Needs a privileged (superuser) connection to create the role, and a pg_hba.conf rule for the test
  * database whose method lets a SCRAM-stored password authenticate (`md5` or `scram-sha-256`).
  */
class ScramTests extends munit.FunSuite:
  // pgjdbc: no timeout. Every test re-creates the role and runs a SCRAM handshake (PBKDF2, 4096
  // iterations), so the bound is raised above munit's 30s default rather than dropped.
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  private var con: Connection = null
  private val ROLE_NAME = "testscram"

  override def beforeAll(): Unit =
    con = TestUtil.openPrivilegedDB()
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v10), "SCRAM requires PostgreSQL 10+")

  override def afterAll(): Unit =
    // pgjdbc has no null guard: when openPrivilegedDB fails in beforeAll, its tearDown NPEs on top of
    // that failure. The guard only avoids the secondary error.
    if con != null then
      val stmt = con.createStatement()
      try stmt.execute("DROP ROLE IF EXISTS " + ROLE_NAME)
      finally stmt.close()
      TestUtil.closeDB(con)

  /** Test creating a role with passwords WITH spaces and opening a connection using the same
    * password, should work because is the "same" password.
    *
    * https://github.com/pgjdbc/pgjdbc/issues/1970
    */
  // The last value holds the same characters as pgjdbc's "q\u00A0w\u2000e\u2003r\u2009t\u3000y", written
  // literally (both lists below).
  for passwd <- List(
      "My Space",
      "$ec ret",
      " rover june spelling ",
      "!zj5hs*k5 STj@DaRUy",
      "q w e r t　y"
    )
  do
    test(s"passwordWithSpace($passwd)") {
      createRole(passwd) // Create role password with spaces.

      val props = new Properties()
      PGProperty.USER.set(props, ROLE_NAME)
      PGProperty.PASSWORD.set(props, passwd)

      // assertDoesNotThrow: an exception fails the test
      val c = TestUtil.openDB(props)
      try
        val stmt = c.createStatement()
        try
          val rs = stmt.executeQuery("SELECT current_user")
          try
            assert(rs.next())
            assertEquals(rs.getString(1), ROLE_NAME)
          finally rs.close()
        finally stmt.close()
      finally c.close()
    }

  /** Test creating a role with passwords WITHOUT spaces and opening a connection using password with
    * spaces should fail since the spaces should not be stripped out.
    *
    * https://github.com/pgjdbc/pgjdbc/issues/2000
    */
  for passwd <- List(
      "My Space",
      "$ec ret",
      "rover june spelling",
      "!zj5hs*k5 STj@DaRUy",
      "q w e r t　y"
    )
  do
    test(s"passwordWithoutSpace($passwd)") {
      // passwd.codePoints().filter(i -> !Character.isSpaceChar(i)) collected into a StringBuilder
      val sb = new java.lang.StringBuilder()
      var i = 0
      while i < passwd.length do
        val cp = passwd.codePointAt(i)
        if !Character.isSpaceChar(cp) then sb.appendCodePoint(cp)
        i += Character.charCount(cp)
      val passwdNoSpaces = sb.toString

      createRole(passwdNoSpaces) // Create role password without spaces.

      val props = new Properties()
      PGProperty.USER.set(props, ROLE_NAME)
      PGProperty.PASSWORD.set(props, passwd) // Open connection with spaces

      val ex = intercept[SQLException] { TestUtil.openDB(props) }
      assertEquals(ex.getSQLState(), PSQLState.INVALID_PASSWORD.getState())
    }

  private def provideArgsForTestInvalid: List[(String | Null, String)] = List(
    (null, "The server requested SCRAM-based authentication, but no password was provided."),
    ("", "The server requested SCRAM-based authentication, but the password is an empty string.")
  )

  for (password, expectedMessage) <- provideArgsForTestInvalid do
    test(s"invalidPasswords(${if password == null then "null" else "\"" + password + "\""})") {
      // We are testing invalid passwords so that correct one does not matter
      createRole("anything_goes_here")
      val e = intercept[SQLException] {
        DriverManager.getConnection(TestUtil.getURL(), ROLE_NAME, password.asInstanceOf[String])
      } // pgjdbc's clue "SCRAM connection attempt with invalid password should fail"; munit's intercept takes none.

      assertEquals(e.getMessage(), expectedMessage)
    }

  private def createRole(passwd: String): Unit =
    val stmt = con.createStatement()
    try
      stmt.execute("SET password_encryption='scram-sha-256'")
      stmt.execute("DROP ROLE IF EXISTS " + ROLE_NAME)
      stmt.execute("CREATE ROLE " + ROLE_NAME + " WITH LOGIN PASSWORD '" + passwd + "'")
    finally stmt.close()

end ScramTests
