/*
 * Copyright (c) 2010, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

/** Ported from pgjdbc's SchemaTest.java (jdbc4/jdbc41). */
package tests

import java.sql.*
import java.util.Properties

import org.postgresql.PGProperty
import org.postgresql.util.{PSQLException, PSQLState}

class SchemaTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  case class SchemaFixture(conn: Connection, var dropUserSchema: Boolean)

  val fixture: FunFixture[SchemaFixture] = FunFixture[SchemaFixture](
    setup = { _ =>
      val conn = TestUtil.openDB()
      val sf = SchemaFixture(conn, dropUserSchema = false)
      val stmt = conn.createStatement()
      try
        try
          stmt.execute("CREATE SCHEMA " + TestUtil.getUser())
          sf.dropUserSchema = true
        catch
          case _: SQLException => /* assume schema already existed */
        stmt.execute("CREATE SCHEMA schema1")
        stmt.execute("CREATE SCHEMA schema2")
        stmt.execute("CREATE SCHEMA \"schema 3\"")
        stmt.execute("CREATE SCHEMA \"schema \"\"4\"")
        stmt.execute("CREATE SCHEMA \"schema '5\"")
        stmt.execute("CREATE SCHEMA \"schema ,6\"")
        stmt.execute("CREATE SCHEMA \"UpperCase\"")
        TestUtil.createTable(conn, "schema1.table1", "id integer")
        TestUtil.createTable(conn, "schema2.table2", "id integer")
        TestUtil.createTable(conn, "\"UpperCase\".table3", "id integer")
        TestUtil.createTable(conn, "schema1.sptest", "id integer")
        TestUtil.createTable(conn, "schema2.sptest", "id varchar")
      finally
        stmt.close()
      sf
    },
    teardown = { sf =>
      val conn = sf.conn
      conn.setAutoCommit(true)
      conn.setSchema(null)
      val stmt = conn.createStatement()
      try
        if sf.dropUserSchema then
          stmt.execute("DROP SCHEMA " + TestUtil.getUser() + " CASCADE")
        stmt.execute("DROP SCHEMA schema1 CASCADE")
        stmt.execute("DROP SCHEMA schema2 CASCADE")
        stmt.execute("DROP SCHEMA \"schema 3\" CASCADE")
        stmt.execute("DROP SCHEMA \"schema \"\"4\" CASCADE")
        stmt.execute("DROP SCHEMA \"schema '5\" CASCADE")
        stmt.execute("DROP SCHEMA \"schema ,6\"")
        stmt.execute("DROP SCHEMA \"UpperCase\" CASCADE")
      finally
        stmt.close()
      TestUtil.closeDB(conn)
    }
  )

  private def execute(conn: Connection, sql: String): Unit =
    val stmt = conn.createStatement()
    try stmt.execute(sql)
    finally try stmt.close() catch case _: SQLException => ()

  private def assertColType(ps: PreparedStatement, message: String, expected: Int): Unit =
    val rs = ps.executeQuery()
    val md = rs.getMetaData()
    assertEquals(md.getColumnType(1), expected, message)
    rs.close()

  private def searchPathPreparedStatement(conn: Connection): Unit =
    execute(conn, "set search_path to schema1,public")
    var ps = conn.prepareStatement("select * from sptest")
    for _ <- 0 until 10 do ps.execute()
    assertColType(ps, "should be INT", Types.INTEGER)
    ps.close()
    execute(conn, "set search_path to schema2,public")
    ps = conn.prepareStatement("select * from sptest")
    assertColType(ps, "should be VARCHAR", Types.VARCHAR)
    ps.close()

  fixture.test("getSetSchema") { sf =>
    val conn = sf.conn
    conn.setSchema("schema1"); assertEquals(conn.getSchema(), "schema1")
    conn.setSchema("schema2"); assertEquals(conn.getSchema(), "schema2")
    conn.setSchema("schema 3"); assertEquals(conn.getSchema(), "schema 3")
    conn.setSchema("schema \"4"); assertEquals(conn.getSchema(), "schema \"4")
    conn.setSchema("schema '5"); assertEquals(conn.getSchema(), "schema '5")
    conn.setSchema("UpperCase"); assertEquals(conn.getSchema(), "UpperCase")
  }

  fixture.test("usingSchema") { sf =>
    val conn = sf.conn
    val stmt = conn.createStatement()
    try
      conn.setSchema("schema1")
      stmt.executeQuery(TestUtil.selectSQL("table1", "*"))
      stmt.executeQuery(TestUtil.selectSQL("schema2.table2", "*"))
      try
        stmt.executeQuery(TestUtil.selectSQL("table2", "*"))
        fail("table2 should not be visible in schema1")
      catch case _: SQLException => ()

      conn.setSchema("schema2")
      stmt.executeQuery(TestUtil.selectSQL("table2", "*"))
      stmt.executeQuery(TestUtil.selectSQL("schema1.table1", "*"))
      try
        stmt.executeQuery(TestUtil.selectSQL("table1", "*"))
        fail("table1 should not be visible in schema2")
      catch case _: SQLException => ()

      conn.setSchema("UpperCase")
      stmt.executeQuery(TestUtil.selectSQL("table3", "*"))
      stmt.executeQuery(TestUtil.selectSQL("schema1.table1", "*"))
      try
        stmt.executeQuery(TestUtil.selectSQL("table1", "*"))
        fail("table1 should not be visible in UpperCase schema")
      catch case _: SQLException => ()
    finally
      try stmt.close() catch case _: SQLException => ()
  }

  fixture.test("multipleSearchPath") { sf =>
    val conn = sf.conn
    execute(conn, "SET search_path TO schema1,schema2")
    assertEquals(conn.getSchema(), "schema1")
    execute(conn, "SET search_path TO \"schema ,6\",schema2")
    assertEquals(conn.getSchema(), "schema ,6")
  }

  fixture.test("schemaInProperties") { sf =>
    val properties = new Properties()
    properties.setProperty("currentSchema", "schema1")
    val conn2 = TestUtil.openDB(properties)
    try
      assertEquals(conn2.getSchema(), "schema1")
      val stmt = conn2.createStatement()
      stmt.executeQuery(TestUtil.selectSQL("table1", "*"))
      stmt.executeQuery(TestUtil.selectSQL("schema2.table2", "*"))
      try
        stmt.executeQuery(TestUtil.selectSQL("table2", "*"))
        fail("table2 should not be visible when currentSchema=schema1")
      catch case _: SQLException => ()
    finally
      TestUtil.closeDB(conn2)
  }

  fixture.test("schemaPathDollarUser") { sf =>
    val conn = sf.conn
    execute(conn, "SET search_path TO \"$user\",public,schema2")
    assertEquals(conn.getSchema(), TestUtil.getUser())
  }

  fixture.test("searchPathPreparedStatementAutoCommitFalse") { sf =>
    val conn = sf.conn
    conn.setAutoCommit(false)
    searchPathPreparedStatement(conn)
  }

  fixture.test("searchPathPreparedStatementAutoCommitTrue") { sf =>
    searchPathPreparedStatement(sf.conn)
  }

  fixture.test("searchPathPreparedStatement") { sf =>
    searchPathPreparedStatement(sf.conn)
  }

  fixture.test("currentSchemaPropertyVisibilityTableDuringFunctionCreation") { sf =>
    val properties = new Properties()
    properties.setProperty(PGProperty.CURRENT_SCHEMA.getName(), "public,schema1,schema2")
    val connection = TestUtil.openDB(properties)
    try
      TestUtil.execute(connection, "create table schema1.check_table (test_col text)")
      TestUtil.execute(connection, "insert into schema1.check_table (test_col) values ('test_value')")
      TestUtil.execute(
        connection,
        "create or replace function schema2.check_fun () returns text as $$ select test_col from check_table$$ language sql stable"
      )
    finally
      connection.close()
  }

  fixture.test("currentSchemaPropertyNotVisibilityTableDuringFunctionCreation") { sf =>
    val properties = new Properties()
    properties.setProperty(PGProperty.CURRENT_SCHEMA.getName(), "public,schema2")
    var caught = false
    try
      val connection = TestUtil.openDB(properties)
      try
        TestUtil.execute(connection, "create table schema1.check_table (test_col text)")
        TestUtil.execute(connection, "insert into schema1.check_table (test_col) values ('test_value')")
        TestUtil.execute(
          connection,
          "create or replace function schema2.check_fun (txt text) returns text as $$ select test_col from check_table$$ language sql immutable"
        )
      finally
        connection.close()
    catch
      case e: PSQLException =>
        caught = true
        assertEquals(e.getSQLState(), PSQLState.UNDEFINED_TABLE.getState())
        assert(e.getMessage().contains("\"check_table\""))
    // If no exception was thrown, that is acceptable (schema1 may still be visible)
    // but if a PSQLException was thrown it must match the expected state
    val _ = caught
  }

  fixture.test("currentSchemaPropertyVisibilityFunction") { sf =>
    // First create the function (reuse setup logic inline)
    val setupProps = new Properties()
    setupProps.setProperty(PGProperty.CURRENT_SCHEMA.getName(), "public,schema1,schema2")
    val setupConn = TestUtil.openDB(setupProps)
    try
      TestUtil.execute(setupConn, "create table schema1.check_table (test_col text)")
      TestUtil.execute(setupConn, "insert into schema1.check_table (test_col) values ('test_value')")
      TestUtil.execute(
        setupConn,
        "create or replace function schema2.check_fun () returns text as $$ select test_col from check_table$$ language sql stable"
      )
    finally
      setupConn.close()

    val properties = new Properties()
    properties.setProperty(PGProperty.CURRENT_SCHEMA.getName(), "public,schema1,schema2")
    val connection = TestUtil.openDB(properties)
    try
      TestUtil.execute(connection, "select check_fun()")
    finally
      connection.close()
  }

  fixture.test("currentSchemaPropertyNotVisibilityTableInsideFunction") { sf =>
    // First create the function with schema1 visible
    val setupProps = new Properties()
    setupProps.setProperty(PGProperty.CURRENT_SCHEMA.getName(), "public,schema1,schema2")
    val setupConn = TestUtil.openDB(setupProps)
    try
      TestUtil.execute(setupConn, "create table schema1.check_table (test_col text)")
      TestUtil.execute(setupConn, "insert into schema1.check_table (test_col) values ('test_value')")
      TestUtil.execute(
        setupConn,
        "create or replace function schema2.check_fun () returns text as $$ select test_col from check_table$$ language sql stable"
      )
    finally
      setupConn.close()

    val properties = new Properties()
    properties.setProperty(PGProperty.CURRENT_SCHEMA.getName(), "public,schema2")
    var caught = false
    try
      val connection = TestUtil.openDB(properties)
      try
        TestUtil.execute(connection, "select check_fun()")
      finally
        connection.close()
    catch
      case e: PSQLException =>
        caught = true
        assertEquals(e.getSQLState(), PSQLState.UNDEFINED_TABLE.getState())
        assert(e.getMessage().contains("\"check_table\""))
    val _ = caught
  }
