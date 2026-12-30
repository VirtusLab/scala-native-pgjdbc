/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.Connection
import java.sql.Types
import org.postgresql.core.ServerVersion
import org.postgresql.jdbc.PgConnection
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState
import scala.util.Using

/** Ported from pgjdbc's test/jdbc42/DatabaseMetaDataTest.java. */
class Jdbc42DatabaseMetaDataTests extends munit.FunSuite {

  private var conn: Connection = null

  override def beforeEach(context: BeforeEach): Unit = {
    conn = TestUtil.openDB()
    TestUtil.createSchema(conn, "test_schema")
    TestUtil.createEnumType(conn, "test_schema.test_enum", "'val'")
    TestUtil.createTable(conn, "test_schema.off_path_table", "var test_schema.test_enum[]")
    TestUtil.createEnumType(conn, "_test_enum", "'evil'")
    TestUtil.createEnumType(conn, "test_enum", "'other'")
    TestUtil.createTable(conn, "on_path_table", "a test_schema.test_enum[], b _test_enum, c test_enum[]")
    TestUtil.createTable(conn, "decimaltest", "a decimal, b decimal(10, 5)")
  }

  override def afterEach(context: AfterEach): Unit = {
    TestUtil.dropTable(conn, "decimaltest")
    TestUtil.dropTable(conn, "on_path_table")
    TestUtil.dropType(conn, "test_enum")
    TestUtil.dropType(conn, "_test_enum")
    TestUtil.dropSchema(conn, "test_schema")
    TestUtil.closeDB(conn)
  }

  test("getColumnsForNullScale_whenCatalogArgPercentSign_expectNoResults") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getColumns("%", "%", "decimaltest", "%")
    assert(!rs.next())
  }

  test("getColumnsForNullScale") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getColumns(null, "%", "decimaltest", "%")
    assert(rs.next())
    assertEquals(rs.getString("COLUMN_NAME"), "a")
    assertEquals(rs.getInt("DECIMAL_DIGITS"), 0)
    assert(rs.wasNull())

    assert(rs.next())
    assertEquals(rs.getString("COLUMN_NAME"), "b")
    assertEquals(rs.getInt("DECIMAL_DIGITS"), 5)
    assert(!rs.wasNull())

    assert(!rs.next())
  }

  test("getColumnsForSchema") {
    val dbmd = conn.getMetaData()
    val catalog = conn.getCatalog()

    val rs = dbmd.getColumns(null, "%", "decimaltest", "%")
    assert(rs.next())
    assertEquals(rs.getString("TABLE_CAT"), catalog)
    assertEquals(rs.getString("COLUMN_NAME"), "a")
    assertEquals(rs.getInt("DECIMAL_DIGITS"), 0)
  }

  test("getCorrectSQLTypeForOffPathTypes_whenCatalogArgPercentSign_expectNoResults") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getColumns("%", "%", "off_path_table", "%")
    assert(!rs.next())
  }

  test("getCorrectSQLTypeForOffPathTypes") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getColumns(null, "%", "off_path_table", "%")
    assert(rs.next())
    assertEquals(rs.getString("COLUMN_NAME"), "var")
    assertEquals(rs.getString("TYPE_NAME"), "\"test_schema\".\"_test_enum\"", "Detects correct off-path type name")
    assertEquals(rs.getInt("DATA_TYPE"), Types.ARRAY, "Detects correct SQL type for off-path types")

    assert(!rs.next())
  }

  test("getCorrectSQLTypeForShadowedTypes_whenCatalogArgPercentSign_expectNoResults") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getColumns("%", "%", "on_path_table", "%")

    assert(!rs.next())
  }

  test("getCorrectSQLTypeForShadowedTypes") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getColumns(null, "%", "on_path_table", "%")

    assert(rs.next())
    assertEquals(rs.getString("COLUMN_NAME"), "a")
    assertEquals(rs.getString("TYPE_NAME"), "\"test_schema\".\"_test_enum\"", "Correctly maps types from other schemas")
    assertEquals(rs.getInt("DATA_TYPE"), Types.ARRAY)

    assert(rs.next())
    assertEquals(rs.getString("COLUMN_NAME"), "b")
    // = TYPE _test_enum AS ENUM ('evil')
    assertEquals(rs.getString("TYPE_NAME"), "_test_enum")
    assertEquals(rs.getInt("DATA_TYPE"), Types.VARCHAR)

    assert(rs.next())
    assertEquals(rs.getString("COLUMN_NAME"), "c")
    // = array of TYPE test_enum AS ENUM ('value')
    if (TestUtil.haveMinimumServerVersion(conn, ServerVersion.v16)) {
      assertEquals(rs.getString("TYPE_NAME"), "_test_enum_1", "Correctly detects shadowed array type name")
    } else {
      assertEquals(rs.getString("TYPE_NAME"), "___test_enum", "Correctly detects shadowed array type name")
    }
    assertEquals(rs.getInt("DATA_TYPE"), Types.ARRAY, "Correctly detects type of shadowed name")

    assert(!rs.next())
  }

  test("largeOidIsHandledCorrectly") {
    val ti = conn.unwrap(classOf[PgConnection]).getTypeInfo()

    try {
      ti.getSQLType(4294967295L.toInt) // (presumably) unused OID 4294967295, which is 2**32 - 1
    } catch {
      case ex: PSQLException =>
        assertEquals(PSQLState.NO_DATA.getState(), ex.getSQLState())
    }
  }

  test("oidConversion") {
    val ti = conn.unwrap(classOf[PgConnection]).getTypeInfo()
    var oid: Int = 0
    var loid: Long = 0
    assertEquals(ti.longOidToInt(loid), oid)
    assertEquals(ti.intOidToLong(oid), loid)

    oid = java.lang.Integer.MAX_VALUE
    loid = java.lang.Integer.MAX_VALUE
    assertEquals(ti.longOidToInt(loid), oid)
    assertEquals(ti.intOidToLong(oid), loid)

    oid = java.lang.Integer.MIN_VALUE
    loid = 1L << 31
    assertEquals(ti.longOidToInt(loid), oid)
    assertEquals(ti.intOidToLong(oid), loid)

    oid = -1
    loid = 0xFFFFFFFFL
    assertEquals(ti.longOidToInt(loid), oid)
    assertEquals(ti.intOidToLong(oid), loid)
  }

  test("oidConversionThrowsForNegativeLongValues") {
    intercept[PSQLException] {
      val ti = conn.unwrap(classOf[PgConnection]).getTypeInfo()
      ti.longOidToInt(-1)
    }
  }

  test("oidConversionThrowsForTooLargeLongValues") {
    intercept[PSQLException] {
      val ti = conn.unwrap(classOf[PgConnection]).getTypeInfo()
      ti.longOidToInt(1L << 32)
    }
  }

  test("getSchemasWithInvalidCatalog") {
    val dbmd = conn.getMetaData()
    Using.resource(dbmd.getSchemas("nonsenseschema", null)) { rs =>
      assert(!rs.next())
    }
  }
}
