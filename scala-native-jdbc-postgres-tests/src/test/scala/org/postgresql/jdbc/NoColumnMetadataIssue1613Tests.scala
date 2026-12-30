/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import tests.TestUtil

import java.sql.Connection

/**
 * Ported from pgjdbc's jdbc/NoColumnMetadataIssue1613Test.java.
 *
 * If the SQL query has no column metadata, the driver shouldn't break by a null pointer exception.
 * It should return the result correctly.
 *
 * @author Ivy (ivyyiyideng@gmail.com)
 */
class NoColumnMetadataIssue1613Tests extends munit.FunSuite:

  private val conn = FunFixture[Connection](
    setup = _ =>
      val con = TestUtil.openDB()
      TestUtil.createTempTable(con, "test_no_column_metadata", "id int")
      con
    ,
    teardown = con => TestUtil.closeDB(con)
  )

  conn.test("shouldBeNoNPE") { con =>
    val statement = con.createStatement()
    statement.execute("INSERT INTO test_no_column_metadata values (1)")
    val rs = statement.executeQuery("SELECT x FROM test_no_column_metadata x")
    assert(rs.next())
  }
