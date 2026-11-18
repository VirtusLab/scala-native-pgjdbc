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
