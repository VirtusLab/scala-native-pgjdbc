/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

/** Ported from pgjdbc's SearchPathLookupTest.java. */
package tests

import java.sql.*

import org.postgresql.core.BaseConnection
import org.postgresql.core.TypeInfo

/**
 * Tests the internal functionality of org.postgresql.jdbc2.DatabaseMetaData
 * with respect to search_path lookup of type OIDs.
 */
class SearchPathLookupTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val fixture: FunFixture[BaseConnection] = FunFixture[BaseConnection](
    setup = _ => TestUtil.openDB().asInstanceOf[BaseConnection],
    teardown = c => TestUtil.closeDB(c)
  )

  // This usecase is most common: the object we are searching for is in the
  // current_schema (the first schema in the search_path).
  fixture.test("searchPath - normal lookup in current_schema") { con =>
    val stmt = con.createStatement()
    try
      TestUtil.createSchema(con, "first_schema")
      TestUtil.createTable(con, "first_schema.x", "first_schema_field_n int4")
      TestUtil.createSchema(con, "second_schema")
      TestUtil.createTable(con, "second_schema.x", "second_schema_field_n text")
      TestUtil.createSchema(con, "third_schema")
      TestUtil.createTable(con, "third_schema.x", "third_schema_field_n float")
      TestUtil.createSchema(con, "last_schema")
      TestUtil.createTable(con, "last_schema.x", "last_schema_field_n text")
      stmt.execute("SET search_path TO third_schema;")
      val typeInfo = con.getTypeInfo()
      val oid = typeInfo.getPGType("x")
      val rs = stmt.executeQuery("SELECT 'third_schema.x'::regtype::oid")
      assert(rs.next())
      assertEquals(oid, rs.getInt(1))
      assert(!rs.next())
    finally
      TestUtil.dropSchema(con, "first_schema")
      TestUtil.dropSchema(con, "second_schema")
      TestUtil.dropSchema(con, "third_schema")
      TestUtil.dropSchema(con, "last_schema")
      TestUtil.closeQuietly(stmt)
  }

  // This usecase is for situations when an object is located in a schema that
  // is in the search_path but not in the current_schema, e.g. public or a
  // utility schema.
  fixture.test("searchPath - hidden lookup in non-current schema on search_path") { con =>
    val stmt = con.createStatement()
    try
      TestUtil.createSchema(con, "first_schema")
      TestUtil.createTable(con, "first_schema.x", "first_schema_field_n int4")
      TestUtil.createSchema(con, "second_schema")
      TestUtil.createTable(con, "second_schema.y", "second_schema_field_n text")
      TestUtil.createSchema(con, "third_schema")
      TestUtil.createTable(con, "third_schema.x", "third_schema_field_n float")
      TestUtil.createSchema(con, "last_schema")
      TestUtil.createTable(con, "last_schema.y", "last_schema_field_n text")
      stmt.execute("SET search_path TO first_schema, second_schema, last_schema, public;")
      val typeInfo = con.getTypeInfo()
      val oid = typeInfo.getPGType("y")
      val rs = stmt.executeQuery("SELECT 'second_schema.y'::regtype::oid")
      assert(rs.next())
      assertEquals(oid, rs.getInt(1))
      assert(!rs.next())
    finally
      TestUtil.dropSchema(con, "first_schema")
      TestUtil.dropSchema(con, "second_schema")
      TestUtil.dropSchema(con, "third_schema")
      TestUtil.dropSchema(con, "last_schema")
      TestUtil.closeQuietly(stmt)
  }

  // Backwards-compatible lookup: when search_path is not explicitly set,
  // falls back to pg_type catalog lookup.
  fixture.test("searchPath - backwards compatible lookup without explicit search_path") { con =>
    val stmt = con.createStatement()
    try
      TestUtil.createSchema(con, "first_schema")
      TestUtil.createTable(con, "first_schema.x", "first_schema_field int4")
      TestUtil.createSchema(con, "second_schema")
      TestUtil.createTable(con, "second_schema.x", "second_schema_field text")
      val typeInfo = con.getTypeInfo()
      val oid = typeInfo.getPGType("x")
      val rs = stmt.executeQuery(
        "SELECT oid FROM pg_type WHERE typname = 'x' ORDER BY oid DESC LIMIT 1"
      )
      assert(rs.next())
      assertEquals(oid, rs.getInt(1))
      assert(!rs.next())
    finally
      TestUtil.dropSchema(con, "first_schema")
      TestUtil.dropSchema(con, "second_schema")
      TestUtil.closeQuietly(stmt)
  }
