/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, ResultSet, Statement}
import java.util.Properties

import org.postgresql.PGProperty

/**
 * Ported from pgjdbc's OptionsPropertyTest.java.
 */
class OptionsPropertyTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val schemaName = "options_property_test"
  private val optionsValue = s"-c search_path=$schemaName"

  override def beforeAll(): Unit =
    val con = TestUtil.openDB()
    val stmt = con.createStatement()
    try
      stmt.execute(s"DROP SCHEMA IF EXISTS $schemaName;")
      stmt.execute(s"CREATE SCHEMA $schemaName;")
    finally
      stmt.close()
      TestUtil.closeDB(con)

  override def afterAll(): Unit =
    val con = TestUtil.openDB()
    val stmt = con.createStatement()
    try
      stmt.execute(s"DROP SCHEMA $schemaName;")
    finally
      stmt.close()
      TestUtil.closeDB(con)

  test("optionsInProperties") {
    val props = new Properties()
    props.setProperty(PGProperty.OPTIONS.getName(), optionsValue)

    val con = TestUtil.openDB(props)
    try
      val stmt = con.createStatement()
      try
        stmt.execute("SHOW search_path")
        val rs = stmt.getResultSet()
        assert(rs.next(),
          "'options' connection initialization parameter should be passed to the database.")
        assertEquals(rs.getString(1), schemaName,
          "'options' connection initialization parameter should be passed to the database.")
      finally
        stmt.close()
    finally
      TestUtil.closeDB(con)
  }

end OptionsPropertyTests
