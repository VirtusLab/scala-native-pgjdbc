/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.{Properties, TimeZone}

import org.postgresql.PGConnection
import org.postgresql.core.ServerVersion

/** Ported from pgjdbc's jdbc2/ParameterStatusTest.java. */
class ParameterStatusTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val tzPlus0800 = TimeZone.getTimeZone("GMT+8:00")

  // pgjdbc's TestUtil sets ApplicationName="Driver Tests", but our TestUtil
  // does not, so the default pgjdbc application name is used instead.
  // We detect this dynamically from the connection to keep tests portable.
  private def getDefaultAppName(con: Connection): String =
    con.asInstanceOf[PGConnection].getParameterStatus("application_name")

  override def afterEach(context: AfterEach): Unit =
    TimeZone.setDefault(null)

  // --- expectedInitialParameters ---
  test("expectedInitialParameters - server reports expected GUC params on connect") {
    TimeZone.setDefault(tzPlus0800)
    val con = TestUtil.openDB()
    try
      val params = con.asInstanceOf[PGConnection].getParameterStatuses()

      // PgJDBC forces the following parameters
      assertEquals(params.get("client_encoding"), "UTF8")
      assertNotEquals(params.get("DateStyle"), null)
      assert(
        params.get("DateStyle").startsWith("ISO"),
        s"DateStyle should start with ISO but was: ${params.get("DateStyle")}"
      )

      // PgJDBC sets TimeZone via Java's TimeZone.getDefault()
      // Pg reports POSIX timezones which are negated, so:
      assertEquals(params.get("TimeZone"), "GMT-08:00")

      // Must be reported. All these exist in 8.2 or above.
      assertNotEquals(params.get("integer_datetimes"), null)
      assertNotEquals(params.get("is_superuser"), null)
      assertNotEquals(params.get("server_encoding"), null)
      assertNotEquals(params.get("server_version"), null)
      assertNotEquals(params.get("session_authorization"), null)
      assertNotEquals(params.get("standard_conforming_strings"), null)

      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4) then
        assertNotEquals(params.get("IntervalStyle"), null)
      else
        assertEquals(params.get("IntervalStyle"), null)

      // application_name should be reported (9.0 or newer)
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0) then
        assertEquals(params.get("application_name"), getDefaultAppName(con))
      else
        assertEquals(params.get("application_name"), null)

      // Not reported
      assertEquals(params.get("nonexistent"), null)
      assertEquals(params.get("enable_hashjoin"), null)
    finally
      TestUtil.closeDB(con)
  }

  // --- expectedApplicationNameWithMinVersion ---
  test("expectedApplicationNameWithMinVersion - application_name with assumeMinServerVersion=9.0") {
    val properties = new Properties()
    properties.put("assumeMinServerVersion", "9.0")
    val con = TestUtil.openDB(properties)
    try
      assume(
        TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0),
        "Server version must be >= 9.0"
      )
      val params = con.asInstanceOf[PGConnection].getParameterStatuses()
      assertEquals(params.get("application_name"), getDefaultAppName(con))
    finally
      TestUtil.closeDB(con)
  }

  // --- expectedApplicationNameWithNullMinVersion ---
  test("expectedApplicationNameWithNullMinVersion - application_name without assumeMinServerVersion") {
    val properties = new Properties()
    properties.remove("assumeMinServerVersion")
    val con = TestUtil.openDB(properties)
    try
      assume(
        TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0),
        "Server version must be >= 9.0"
      )
      val params = con.asInstanceOf[PGConnection].getParameterStatuses()
      assertEquals(params.get("application_name"), getDefaultAppName(con))
    finally
      TestUtil.closeDB(con)
  }

  // --- reportUpdatedParameters ---
  test("reportUpdatedParameters - SET updates parameter status immediately") {
    val con = TestUtil.openDB()
    try
      assume(
        TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0),
        "application_name requires server >= 9.0"
      )
      con.setAutoCommit(false)
      val stmt = con.createStatement()
      stmt.executeUpdate("SET application_name = 'pgjdbc_ParameterStatusTest2';")
      stmt.close()

      // Parameter status should be reported before the ReadyForQuery so we will
      // have already processed it
      assertEquals(
        con.asInstanceOf[PGConnection].getParameterStatus("application_name"),
        "pgjdbc_ParameterStatusTest2"
      )
    finally
      TestUtil.closeDB(con)
  }

  // Shared helper for transactional parameter tests
  private def transactionalParametersCommon(con: Connection, defaultAppName: String): Unit =
    val stmt = con.createStatement()

    // Initial value: the default application name
    assertEquals(
      con.asInstanceOf[PGConnection].getParameterStatus("application_name"),
      defaultAppName
    )

    // PgJDBC begins an explicit txn here due to autocommit=off so the effect
    // should be lost on rollback but retained on commit per the docs.
    stmt.executeUpdate("SET application_name = 'pgjdbc_ParameterStatusTestTxn';")
    assertEquals(
      con.asInstanceOf[PGConnection].getParameterStatus("application_name"),
      "pgjdbc_ParameterStatusTestTxn"
    )

    // SET LOCAL is always txn scoped so the effect here will always be
    // unwound on txn end.
    stmt.executeUpdate("SET LOCAL application_name = 'pgjdbc_ParameterStatusTestLocal';")
    assertEquals(
      con.asInstanceOf[PGConnection].getParameterStatus("application_name"),
      "pgjdbc_ParameterStatusTestLocal"
    )

    stmt.close()

  // --- transactionalParametersRollback ---
  test("transactionalParametersRollback - SET unwinds on ROLLBACK") {
    val con = TestUtil.openDB()
    try
      assume(
        TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0),
        "application_name requires server >= 9.0"
      )
      val defaultAppName = getDefaultAppName(con)
      con.setAutoCommit(false)

      transactionalParametersCommon(con, defaultAppName)

      // SET unwinds on ROLLBACK
      con.rollback()

      assertEquals(
        con.asInstanceOf[PGConnection].getParameterStatus("application_name"),
        defaultAppName
      )
    finally
      TestUtil.closeDB(con)
  }

  // --- transactionalParametersCommit ---
  test("transactionalParametersCommit - SET is retained on COMMIT, SET LOCAL is unwound") {
    val con = TestUtil.openDB()
    try
      assume(
        TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0),
        "application_name requires server >= 9.0"
      )
      val defaultAppName = getDefaultAppName(con)
      con.setAutoCommit(false)

      transactionalParametersCommon(con, defaultAppName)

      // SET is retained on commit but SET LOCAL is unwound
      con.commit()

      assertEquals(
        con.asInstanceOf[PGConnection].getParameterStatus("application_name"),
        "pgjdbc_ParameterStatusTestTxn"
      )
    finally
      TestUtil.closeDB(con)
  }

  // --- transactionalParametersAutocommit ---
  test("transactionalParametersAutocommit - SET LOCAL in autocommit has no visible effect") {
    val con = TestUtil.openDB()
    try
      assume(
        TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0),
        "application_name requires server >= 9.0"
      )
      val defaultAppName = getDefaultAppName(con)
      con.setAutoCommit(true)
      val stmt = con.createStatement()

      // A SET LOCAL in autocommit should have no visible effect as we report the reset value too
      assertEquals(
        con.asInstanceOf[PGConnection].getParameterStatus("application_name"),
        defaultAppName
      )
      stmt.executeUpdate("SET LOCAL application_name = 'pgjdbc_ParameterStatusTestLocal';")
      assertEquals(
        con.asInstanceOf[PGConnection].getParameterStatus("application_name"),
        defaultAppName
      )

      stmt.close()
    finally
      TestUtil.closeDB(con)
  }

  // --- parameterMapReadOnly ---
  test("parameterMapReadOnly - getParameterStatuses returns unmodifiable map") {
    val con = TestUtil.openDB()
    try
      val params = con.asInstanceOf[PGConnection].getParameterStatuses()
      intercept[UnsupportedOperationException] {
        params.put("DateStyle", "invalid")
      }
    finally
      TestUtil.closeDB(con)
  }

  // --- parameterMapIsView ---
  test("parameterMapIsView - getParameterStatuses map reflects live updates") {
    val con = TestUtil.openDB()
    try
      assume(
        TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0),
        "application_name requires server >= 9.0"
      )

      val defaultAppName = getDefaultAppName(con)
      val params = con.asInstanceOf[PGConnection].getParameterStatuses()
      val stmt = con.createStatement()

      assertEquals(params.get("application_name"), defaultAppName)
      stmt.executeUpdate("SET application_name = 'pgjdbc_paramstatus_view';")
      assertEquals(params.get("application_name"), "pgjdbc_paramstatus_view")

      stmt.close()
    finally
      TestUtil.closeDB(con)
  }
