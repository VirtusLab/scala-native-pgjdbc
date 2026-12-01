/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, SQLException}
import java.util.{Locale, Properties}

import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's LogServerMessagePropertyTest.java.
 */
class LogServerMessagePropertyTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val PRIMARY_KEY_NAME = "lms_test_pk"
  private val CREATE_TABLE_SQL =
    s"CREATE TABLE pg_temp.lms_test (id text, CONSTRAINT $PRIMARY_KEY_NAME PRIMARY KEY (id))"
  private val SECRET_VALUE = "some_secret_value"
  private val INSERT_SQL =
    s"INSERT INTO pg_temp.lms_test (id) VALUES ('$SECRET_VALUE')"

  private def testViolatePrimaryKey(props: Properties, batch: Boolean = false): String =
    val conn = TestUtil.openDB(props)
    assume(TestUtil.haveMinimumServerVersion(conn, ServerVersion.v9_1))
    try
      TestUtil.execute(conn, CREATE_TABLE_SQL)
      if batch then
        val stmt = conn.prepareStatement(INSERT_SQL)
        stmt.addBatch()
        stmt.addBatch()
        stmt.executeBatch()
      else
        TestUtil.execute(conn, INSERT_SQL)
        TestUtil.execute(conn, INSERT_SQL)
    catch
      case e: SQLException =>
        assertEquals(PSQLState.UNIQUE_VIOLATION.getState(), e.getSQLState(),
          "SQL state must be for a unique violation")
        return e.getMessage()
    finally
      conn.close()
    fail("A duplicate key exception should have occurred")
    null

  private def assertMessageContains(message: String, text: String): Unit =
    assert(
      message.toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT)),
      s"Message must contain text '$text': $message"
    )

  private def assertMessageDoesNotContain(message: String, text: String): Unit =
    assert(
      !message.toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT)),
      s"Message must not contain text '$text': $message"
    )

  test("withDefaults") {
    val props = new Properties()
    val message = testViolatePrimaryKey(props)
    assertMessageContains(message, PRIMARY_KEY_NAME)
    assertMessageContains(message, SECRET_VALUE)
  }

  test("withExplicitlyEnabled") {
    val props = new Properties()
    props.setProperty(PGProperty.LOG_SERVER_ERROR_DETAIL.getName(), "true")
    val message = testViolatePrimaryKey(props)
    assertMessageContains(message, PRIMARY_KEY_NAME)
    assertMessageContains(message, SECRET_VALUE)
  }

  test("withLogServerErrorDetailDisabled") {
    val props = new Properties()
    props.setProperty(PGProperty.LOG_SERVER_ERROR_DETAIL.getName(), "false")
    val message = testViolatePrimaryKey(props)
    assertMessageContains(message, PRIMARY_KEY_NAME)
    assertMessageDoesNotContain(message, "Detail:")
    assertMessageDoesNotContain(message, SECRET_VALUE)
  }

  test("batchWithDefaults") {
    val props = new Properties()
    val message = testViolatePrimaryKey(props, batch = true)
    assertMessageContains(message, PRIMARY_KEY_NAME)
    assertMessageContains(message, SECRET_VALUE)
  }

  test("batchExplicitlyEnabled") {
    val props = new Properties()
    props.setProperty(PGProperty.LOG_SERVER_ERROR_DETAIL.getName(), "true")
    val message = testViolatePrimaryKey(props, batch = true)
    assertMessageContains(message, PRIMARY_KEY_NAME)
    assertMessageContains(message, SECRET_VALUE)
  }

  test("batchWithLogServerErrorDetailDisabled") {
    val props = new Properties()
    props.setProperty(PGProperty.LOG_SERVER_ERROR_DETAIL.getName(), "false")
    val message = testViolatePrimaryKey(props, batch = true)
    assertMessageContains(message, PRIMARY_KEY_NAME)
    assertMessageDoesNotContain(message, SECRET_VALUE)
  }

end LogServerMessagePropertyTests
