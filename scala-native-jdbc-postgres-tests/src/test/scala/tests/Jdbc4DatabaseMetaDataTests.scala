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
import java.sql.DatabaseMetaData
import java.sql.ResultSet
import java.sql.Statement
import java.util.ArrayList
import java.util.Collections
import java.util.List
import java.util.UUID
import org.postgresql.core.ServerVersion
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** Ported from pgjdbc's test/jdbc4/DatabaseMetaDataTest.java. */
class Jdbc4DatabaseMetaDataTests extends munit.FunSuite {

  private var conn: Connection = null

  override def beforeEach(context: BeforeEach): Unit = {
    conn = TestUtil.openDB()
    TestUtil.dropSequence(conn, "sercoltest_a_seq")
    TestUtil.createTable(conn, "sercoltest", "a serial, b int")
    TestUtil.createSchema(conn, "hasfunctions")
    TestUtil.createSchema(conn, "nofunctions")
    TestUtil.createSchema(conn, "hasprocedures")
    TestUtil.createSchema(conn, "noprocedures")
    TestUtil.execute(conn, "create function hasfunctions.addfunction (integer, integer) "
        + "RETURNS integer AS 'select $1 + $2;' LANGUAGE SQL IMMUTABLE")
    if (TestUtil.haveMinimumServerVersion(conn, ServerVersion.v11)) {
      TestUtil.execute(conn, "create procedure hasprocedures.addprocedure() "
          + "LANGUAGE plpgsql AS $$ BEGIN SELECT 1; END; $$")
    }
  }

  override def afterEach(context: AfterEach): Unit = {
    TestUtil.dropSequence(conn, "sercoltest_a_seq")
    TestUtil.dropTable(conn, "sercoltest")
    TestUtil.dropSchema(conn, "hasfunctions")
    TestUtil.dropSchema(conn, "nofunctions")
    TestUtil.dropSchema(conn, "hasprocedures")
    TestUtil.dropSchema(conn, "noprocedures")
    TestUtil.closeDB(conn)
  }

  test("getClientInfoProperties") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getClientInfoProperties()
    if (!TestUtil.haveMinimumServerVersion(conn, ServerVersion.v9_0)) {
      assert(!rs.next())
    } else {
      assert(rs.next())
      assertEquals(rs.getString("NAME"), "ApplicationName")
    }
  }

  test("getColumnsForAutoIncrement_whenCatalogArgPercentSign_expectNoResults") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getColumns("%", "%", "sercoltest", "%")
    assert(!rs.next())
  }

  test("getColumnsForAutoIncrement") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getColumns(null, "%", "sercoltest", "%")
    assert(rs.next())
    assertEquals(rs.getString("COLUMN_NAME"), "a")
    assertEquals(rs.getString("IS_AUTOINCREMENT"), "YES")

    assert(rs.next())
    assertEquals(rs.getString("COLUMN_NAME"), "b")
    assertEquals(rs.getString("IS_AUTOINCREMENT"), "NO")

    assert(!rs.next())
  }

  test("getSchemas_whenCatalogArgPercentSign_expectNoResults") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getSchemas("%", "publ%")

    assert(!rs.next())
  }

  test("getSchemas") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getSchemas(null, "publ%")

    assert(rs.next())
    assertEquals(rs.getString("TABLE_SCHEM"), "public")
    assert(rs.getString("TABLE_CATALOG") != null)
    assert(!rs.next())
  }

  test("getSchemas_whenNullCatalogAndSchemaPattern_expectRows") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getSchemas(null, null)

    assert(rs.next())
  }

  test("getSchemas_whenEmptySchemaPattern_expectNoRows") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getSchemas(null, "")

    assert(!rs.next())
  }

  test("getSchemas_whenEmptyCatalog_expectNoRows") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getSchemas("", null)

    assert(!rs.next())
  }

  test("getSchemas_whenRandomCatalog_expectNoRows") {
    val dbmd = conn.getMetaData()

    val rs = dbmd.getSchemas(UUID.randomUUID().toString(), null)

    assert(!rs.next())
  }

  test("getFunctionsInSchemaForFunctions_whenCatalogArgEmpty_expectNoResults") {
    val dbmd = conn.getMetaData()

    Using.resource(dbmd.getFunctions("", "hasfunctions", null)) { rs =>
      assert(!rs.next())
    }

    Using.resource(dbmd.getFunctions("", "hasfunctions", "addfunction")) { rs =>
      assert(!rs.next())
    }

    Using.resource(dbmd.getFunctions("", "nofunctions", null)) { rs =>
      val hasFunctions = rs.next()
      assert(!hasFunctions, "There should be no functions in the nofunctions schema")
    }
  }

  test("getFunctionsInSchemaForFunctions") {
    val dbmd = conn.getMetaData()

    Using.resource(dbmd.getFunctions(null, "hasfunctions", null)) { rs =>
      var list: List[CatalogObject] = assertFunctionRSAndReturnList(rs)
      assertEquals(list.size(), 1, "There should be one function in the hasfunctions schema")
      assertListContains("getFunctions('', 'hasfunctions', '') must contain addfunction", list, "hasfunctions", "addfunction")
    }

    Using.resource(dbmd.getFunctions(null, "hasfunctions", "addfunction")) { rs =>
      var list: List[CatalogObject] = assertFunctionRSAndReturnList(rs)
      assertEquals(list.size(), 1, "There should be one function in the hasfunctions schema with name addfunction")
      assertListContains("getFunctions('', 'hasfunctions', 'addfunction') must contain addfunction", list, "hasfunctions", "addfunction")
    }

    Using.resource(dbmd.getFunctions(null, "nofunctions", null)) { rs =>
      val hasFunctions = rs.next()
      assert(!hasFunctions, "There should be no functions in the nofunctions schema")
    }
  }

  test("getFunctionsInSchemaForProcedures_whenCatalogArgEmpty_expectNoResults") {
    // Due to the introduction of actual stored procedures in PostgreSQL 11, getFunctions should not return procedures for PostgreSQL versions 11+
    // On older installation we do not create the procedures so the below schemas should all be empty
    val dbmd = conn.getMetaData()

    // Search for functions in schema "hasprocedures"
    Using.resource(dbmd.getFunctions("", "hasprocedures", null)) { rs =>
      assert(!rs.next(), "The hasprocedures schema not return procedures from getFunctions")
    }
    // Search for functions in schema "noprocedures" (which should never expect records)
    Using.resource(dbmd.getFunctions("", "noprocedures", null)) { rs =>
      assert(!rs.next(), "The noprocedures schema should not have functions")
    }
    // Search for functions by procedure name "addprocedure"
    Using.resource(dbmd.getFunctions("", "hasprocedures", "addprocedure")) { rs =>
      assert(!rs.next(), "Should not return procedures from getFunctions by schema + name")
    }
  }

  test("getFunctionsInSchemaForProcedures") {
    // Due to the introduction of actual stored procedures in PostgreSQL 11, getFunctions should not return procedures for PostgreSQL versions 11+
    // On older installation we do not create the procedures so the below schemas should all be empty
    val dbmd = conn.getMetaData()

    // Search for functions in schema "hasprocedures"
    Using.resource(dbmd.getFunctions(null, "hasprocedures", null)) { rs =>
      assert(!rs.next(), "The hasprocedures schema not return procedures from getFunctions")
    }
    // Search for functions in schema "noprocedures" (which should never expect records)
    Using.resource(dbmd.getFunctions(null, "noprocedures", null)) { rs =>
      assert(!rs.next(), "The noprocedures schema should not have functions")
    }
    // Search for functions by procedure name "addprocedure"
    Using.resource(dbmd.getFunctions(null, "hasprocedures", "addprocedure")) { rs =>
      assert(!rs.next(), "Should not return procedures from getFunctions by schema + name")
    }
  }

  test("getProceduresInSchemaForFunctions_whenCatalogArgEmpty_expectNoResults") {
    // Due to the introduction of actual stored procedures in PostgreSQL 11, getProcedures should not return functions for PostgreSQL versions 11+
    val dbmd = conn.getMetaData()

    // Search for procedures in schema "hasfunctions" (which should expect a record only for PostgreSQL < 11)
    Using.resource(dbmd.getProcedures("", "hasfunctions", null)) { rs =>
      assert(!rs.next())
    }

    // Search for procedures in schema "nofunctions" (which should never expect records)
    Using.resource(dbmd.getProcedures("", "nofunctions", null)) { rs =>
      assert(!rs.next(), "getProcedures(...) should not return procedures for schema nofunctions")
    }

    // Search for procedures by function name "addfunction" within schema "hasfunctions" (which should expect a record for PostgreSQL < 11)
    Using.resource(dbmd.getProcedures("", "hasfunctions", "addfunction")) { rs =>
      assert(!rs.next())
    }

    // Search for procedures by function name "addfunction" within schema "nofunctions"  (which should never expect records)
    Using.resource(dbmd.getProcedures("", "nofunctions", "addfunction")) { rs =>
      assert(!rs.next(), "getProcedures(...) should not return procedures for schema nofunctions + addfunction")
    }
  }

  test("getProceduresInSchemaForFunctions") {
    // Due to the introduction of actual stored procedures in PostgreSQL 11, getProcedures should not return functions for PostgreSQL versions 11+
    val dbmd = conn.getMetaData()

    // Search for procedures in schema "hasfunctions" (which should expect a record only for PostgreSQL < 11)
    Using.resource(dbmd.getProcedures(null, "hasfunctions", null)) { rs =>
      if (TestUtil.haveMinimumServerVersion(conn, ServerVersion.v11)) {
        assert(!rs.next(), "PostgreSQL11+ should not return functions from getProcedures")
      } else {
        // PostgreSQL prior to 11 should return functions from getProcedures
        assertProcedureRS(rs)
      }
    }

    // Search for procedures in schema "nofunctions" (which should never expect records)
    Using.resource(dbmd.getProcedures(null, "nofunctions", null)) { rs =>
      assert(!rs.next(), "getProcedures(...) should not return procedures for schema nofunctions")
    }

    // Search for procedures by function name "addfunction" within schema "hasfunctions" (which should expect a record for PostgreSQL < 11)
    Using.resource(dbmd.getProcedures(null, "hasfunctions", "addfunction")) { rs =>
      if (TestUtil.haveMinimumServerVersion(conn, ServerVersion.v11)) {
        assert(!rs.next(), "PostgreSQL11+ should not return functions from getProcedures")
      } else {
        // PostgreSQL prior to 11 should return functions from getProcedures
        assertProcedureRS(rs)
      }
    }

    // Search for procedures by function name "addfunction" within schema "nofunctions"  (which should never expect records)
    Using.resource(dbmd.getProcedures(null, "nofunctions", "addfunction")) { rs =>
      assert(!rs.next(), "getProcedures(...) should not return procedures for schema nofunctions + addfunction")
    }
  }

  test("getProceduresInSchemaForProcedures_whenCatalogArgEmpty_expectNoResults") {
    // Only run this test for PostgreSQL version 11+; assertions for versions prior would be vacuously true as we don't create a procedure in the setup for older versions
    assume(TestUtil.haveMinimumServerVersion(conn, ServerVersion.v11))

    val dbmd = conn.getMetaData()

    Using.resource(dbmd.getProcedures("", "hasprocedures", null)) { rs =>
      assert(!rs.next())
    }

    Using.resource(dbmd.getProcedures("", "noprocedures", null)) { rs =>
      assert(!rs.next(), "getProcedures() should be empty for the noprocedures schema")
    }

    Using.resource(dbmd.getProcedures("", "hasfunctions", null)) { rs =>
      assert(!rs.next(), "getProcedures() should be empty for the hasfunctions schema")
    }

    Using.resource(dbmd.getProcedures("", "nofunctions", null)) { rs =>
      assert(!rs.next(), "getProcedures() should be empty for the nofunctions schema")
    }
  }

  test("getProceduresWithCorrectCatalogAndWithout") {
    // Only run this test for PostgreSQL version 11+; assertions for versions prior would be vacuously true as we don't create a procedure in the setup for older versions
    assume(TestUtil.haveMinimumServerVersion(conn, ServerVersion.v11))

    val dbmd = conn.getMetaData()
    Using.resource(dbmd.getProcedures(null, "hasprocedures", null)) { rs =>
      var count: Int = assertProcedureRS(rs)
      assertEquals(count, 1, "getProcedures() should be non-empty for the hasprocedures schema")
    }
    Using.resource(dbmd.getProcedures("nonsensecatalog", "hasprocedures", null)) { rs =>
      assert(!rs.next(), "This should not return results as the catalog is not the same as the database")
    }
    Using.resource(dbmd.getProcedureColumns(null, "hasprocedures", null, null)) { rs =>
      var count: Int = assertProcedureColumnsRS(rs)
      assertEquals(count, 1, "getProcedureColumnss() should be non-empty for the hasprocedures schema")
    }
    Using.resource(dbmd.getProcedureColumns("nonsensecatalog", "hasprocedures", null,null)) { rs =>
      assert(!rs.next(), "This should not return results as the catalog is not the same as the database")
    }
  }

  test("getProceduresInSchemaForProcedures") {
    // Only run this test for PostgreSQL version 11+; assertions for versions prior would be vacuously true as we don't create a procedure in the setup for older versions
    assume(TestUtil.haveMinimumServerVersion(conn, ServerVersion.v11))

    val dbmd = conn.getMetaData()

    Using.resource(dbmd.getProcedures(null, "hasprocedures", null)) { rs =>
      val count = assertProcedureRS(rs)
      assertEquals(count, 1, "getProcedures() should be non-empty for the hasprocedures schema")
    }

    Using.resource(dbmd.getProcedures(null, "noprocedures", null)) { rs =>
      assert(!rs.next(), "getProcedures() should be empty for the noprocedures schema")
    }

    Using.resource(dbmd.getProcedures(null, "hasfunctions", null)) { rs =>
      assert(!rs.next(), "getProcedures() should be empty for the hasfunctions schema")
    }

    Using.resource(dbmd.getProcedures(null, "nofunctions", null)) { rs =>
      assert(!rs.next(), "getProcedures() should be empty for the nofunctions schema")
    }
  }

  test("getFunctionsWithEmptyPatterns") {
    val dbmd = conn.getMetaData()
    Using.resource(dbmd.getFunctions("", "", "")) { rs =>
      assert(!rs.next())
    }

    Using.resource(dbmd.getFunctions("", null, null)) { rs =>
      assert(!rs.next())
    }

    Using.resource(dbmd.getFunctions(null, "", null)) { rs =>
      assert(!rs.next())
    }

    Using.resource(dbmd.getFunctions(null, null, "")) { rs =>
      assert(!rs.next())
    }
  }

  test("getFunctionsWithBadCatalog") {
    val dbmd = conn.getMetaData()

    Using.resource(dbmd.getFunctions("nonsensecatalog", "", "")) { rs =>
      assert(!rs.next())
    }
  }

  test("getFunctionsWithBlankPatterns") {
    val minFuncCount = 1000
    val dbmd = conn.getMetaData()

    var totalCount: Int = 0
    Using.resource(dbmd.getFunctions("", "", "")) { rs =>
      assert(!rs.next())
    }

    // Should not be same as blank pattern
    Using.resource(dbmd.getFunctions(null, null, null)) { rs =>
      val list = assertFunctionRSAndReturnList(rs)
      totalCount = list.size() // Rest of this test will validate against this value
      assert((totalCount > minFuncCount))
      assertListContains("getFunctions('', '', '') must contain addfunction", list, "hasfunctions", "addfunction")
    }

    // Catalog parameter has effect on our getFunctions filtering
    Using.resource(dbmd.getFunctions("ANYTHING_WILL_WORK", null, null)) { rs =>
      assert(!rs.next())
    }

    // Filter by schema
    Using.resource(dbmd.getFunctions("", "pg_catalog", null)) { rs =>
      assert(!rs.next())
    }

    // Filter by schema and function name
    Using.resource(dbmd.getFunctions("", "pg_catalog", "abs")) { rs =>
      assert(!rs.next())
    }

    // Filter by function name only
    Using.resource(dbmd.getFunctions("", "", "abs")) { rs =>
      assert(!rs.next())
    }
  }

  test("getFunctionsWithNullPatterns") {
    val minFuncCount = 1000
    val dbmd = conn.getMetaData()

    var totalCount: Int = 0

    Using.resource(dbmd.getFunctions(null, null, null)) { rs =>
      val list = assertFunctionRSAndReturnList(rs)
      totalCount = list.size() // Rest of this test will validate against this value
      assert((totalCount > minFuncCount))
      assertListContains("getFunctions('', '', '') must contain addfunction", list, "hasfunctions", "addfunction")
    }

    // Catalog parameter has effect on our getFunctions filtering
    Using.resource(dbmd.getFunctions(UUID.randomUUID().toString(), null, null)) { rs =>
      assert(!rs.next())
    }

    // Filter by schema
    Using.resource(dbmd.getFunctions(null, "pg_catalog", null)) { rs =>
      var count: Int = assertGetFunctionRS(rs)
      assert((count > minFuncCount))
    }

    // Filter by schema and function name
    Using.resource(dbmd.getFunctions(null, "pg_catalog", "abs")) { rs =>
      var count: Int = assertGetFunctionRS(rs)
      assert((count >= 1))
    }

    // Filter by function name only
    Using.resource(dbmd.getFunctions(null, null, "abs")) { rs =>
      var count: Int = assertGetFunctionRS(rs)
      assert((count >= 1))
    }
  }

  // pgjdbc: a Comparable class with hashCode, equals and compareTo written out
  private case class CatalogObject(catalog: String, schema: String, name: String, specificName: String)
      extends Comparable[CatalogObject] {
    override def compareTo(other: CatalogObject): Int = {
      var comp = catalog.compareTo(other.catalog)
      if (comp == 0) comp = schema.compareTo(other.schema)
      if (comp == 0) comp = name.compareTo(other.name)
      if (comp == 0) comp = specificName.compareTo(other.specificName)
      comp
    }
  }

  /** Assert some basic result from ResultSet of a GetFunctions method. Return the total row count. */
  private def assertGetFunctionRS(rs: ResultSet): Int = {
    assertFunctionRSAndReturnList(rs).size()
  }

  private def assertFunctionRSAndReturnList(rs: ResultSet): List[CatalogObject] = {
    // There should be at least one row
    assert(rs.next())
    assertEquals(rs.getString("FUNCTION_CAT"), TestUtil.getDatabase())
    assert(rs.getString("FUNCTION_SCHEM") != null)
    assert(rs.getString("FUNCTION_NAME") != null)
    assert(rs.getShort("FUNCTION_TYPE") >= 0)
    assert(rs.getString("SPECIFIC_NAME") != null)

    // Ensure there is enough column and column value retrieve by index should be same as column name (ordered)
    assertEquals(rs.getMetaData().getColumnCount(), 6)
    assertEquals(rs.getString(1), rs.getString("FUNCTION_CAT"))
    assertEquals(rs.getString(2), rs.getString("FUNCTION_SCHEM"))
    assertEquals(rs.getString(3), rs.getString("FUNCTION_NAME"))
    assertEquals(rs.getString(4), rs.getString("REMARKS"))
    assertEquals(rs.getShort(5), rs.getShort("FUNCTION_TYPE"))
    assertEquals(rs.getString(6), rs.getString("SPECIFIC_NAME"))

    // Get all result and assert they are ordered per javadoc spec:
    //   FUNCTION_CAT, FUNCTION_SCHEM, FUNCTION_NAME and SPECIFIC_NAME
    val result = new ArrayList[CatalogObject]()
    while ({
      val obj = new CatalogObject(
          rs.getString("FUNCTION_CAT"),
          rs.getString("FUNCTION_SCHEM"),
          rs.getString("FUNCTION_NAME"),
          rs.getString("SPECIFIC_NAME"))
      result.add(obj)
      rs.next()
    }) ()

    val orderedResult = new ArrayList[CatalogObject](result)
    Collections.sort(orderedResult)
    assertEquals(result, orderedResult)

    result
  }

  private def assertProcedureRS(rs: ResultSet): Int = {
    assertProcedureRSAndReturnList(rs).size()
  }

  private def assertProcedureRSAndReturnList(rs: ResultSet): List[CatalogObject] = {
    // There should be at least one row
    assert(rs.next())
    assertEquals(rs.getString("PROCEDURE_CAT"), TestUtil.getDatabase())
    assert(rs.getString("PROCEDURE_SCHEM") != null)
    assert(rs.getString("PROCEDURE_NAME") != null)
    assert(rs.getShort("PROCEDURE_TYPE") >= 0)
    assert(rs.getString("SPECIFIC_NAME") != null)

    // Ensure there is enough column and column value retrieve by index should be same as column name (ordered)
    assertEquals(rs.getMetaData().getColumnCount(), 9)
    assertEquals(rs.getString(1), rs.getString("PROCEDURE_CAT"))
    assertEquals(rs.getString(2), rs.getString("PROCEDURE_SCHEM"))
    assertEquals(rs.getString(3), rs.getString("PROCEDURE_NAME"))
    // Per JDBC spec, indexes 4, 5, and 6 are reserved for future use
    assertEquals(rs.getString(7), rs.getString("REMARKS"))
    assertEquals(rs.getShort(8), rs.getShort("PROCEDURE_TYPE"))
    assertEquals(rs.getString(9), rs.getString("SPECIFIC_NAME"))

    // Get all result and assert they are ordered per javadoc spec:
    //   FUNCTION_CAT, FUNCTION_SCHEM, FUNCTION_NAME and SPECIFIC_NAME
    val result = new ArrayList[CatalogObject]()
    while ({
      val obj = new CatalogObject(
          rs.getString("PROCEDURE_CAT"),
          rs.getString("PROCEDURE_SCHEM"),
          rs.getString("PROCEDURE_NAME"),
          rs.getString("SPECIFIC_NAME"))
      result.add(obj)
      rs.next()
    }) ()

    val orderedResult = new ArrayList[CatalogObject](result)
    Collections.sort(orderedResult)
    assertEquals(result, orderedResult)

    result
  }

  private def assertProcedureColumnsRS(rs: ResultSet): Int = {
    assertProcedureColumnsRSAndReturnList(rs).size()
  }

  private def assertProcedureColumnsRSAndReturnList(rs: ResultSet): List[CatalogObject] = {
    // There should be at least one row
    assert(rs.next())
    assertEquals(rs.getString("PROCEDURE_CAT"), TestUtil.getDatabase())
    assert(rs.getString("PROCEDURE_SCHEM") != null)
    assert(rs.getString("PROCEDURE_NAME") != null)
    assert(rs.getString("COLUMN_NAME") != null)
    assert(rs.getString("SPECIFIC_NAME") != null)

    // Ensure there is enough column and column value retrieve by index should be same as column name (ordered)
    assertEquals(rs.getMetaData().getColumnCount(), 20)
    assertEquals(rs.getString(1), rs.getString("PROCEDURE_CAT"))
    assertEquals(rs.getString(2), rs.getString("PROCEDURE_SCHEM"))
    assertEquals(rs.getString(3), rs.getString("PROCEDURE_NAME"))
    // Per JDBC spec, indexes 4, 5, and 6 are reserved for future use
    assertEquals(rs.getString(13), rs.getString("REMARKS"))
    assertEquals(rs.getString(4), rs.getString("COLUMN_NAME"))
    assertEquals(rs.getString(20), rs.getString("SPECIFIC_NAME"))

    // Get all result and assert they are ordered per javadoc spec:
    //   FUNCTION_CAT, FUNCTION_SCHEM, FUNCTION_NAME and SPECIFIC_NAME
    val result = new ArrayList[CatalogObject]()
    while ({
      val obj = new CatalogObject(
          rs.getString("PROCEDURE_CAT"),
          rs.getString("PROCEDURE_SCHEM"),
          rs.getString("PROCEDURE_NAME"),
          rs.getString("SPECIFIC_NAME"))
      result.add(obj)
      rs.next()
    }) ()

    val orderedResult = new ArrayList[CatalogObject](result)
    Collections.sort(orderedResult)
    assertEquals(result, orderedResult)

    result
  }

  private def assertListContains(message: String, list: List[CatalogObject], schema: String, name: String): Unit = {
    val found = list.asScala.exists(item => item.schema.equals(schema) && item.name.equals(name))
    assert(found, message + "; schema=" + schema + " name=" + name)
  }

  test("getFunctionsWithSpecificTypes_whenCatalogAndSchemaArgsEmpty_expectNoResults") {
    // These function creation are borrow from jdbc2/DatabaseMetaDataTest
    // We modify to ensure new function created are returned by getFunctions()

    val dbmd = conn.getMetaData()
    if (TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_4)) {
      var stmt: Statement = conn.createStatement()
      stmt.execute(
          "CREATE OR REPLACE FUNCTION getfunc_f1(int, varchar) RETURNS int AS 'SELECT 1;' LANGUAGE SQL")
      var rs: ResultSet = dbmd.getFunctions("", "", "getfunc_f1")
      assert(!rs.next())
      rs.close()
      stmt.execute("DROP FUNCTION getfunc_f1(int, varchar)")

      stmt.execute(
          "CREATE OR REPLACE FUNCTION getfunc_f3(IN a int, INOUT b varchar, OUT c timestamptz) AS $f$ BEGIN b := 'a'; c := now(); return; END; $f$ LANGUAGE plpgsql")
      rs = dbmd.getFunctions("", "", "getfunc_f3")
      assert(!rs.next())
      rs.close()
      stmt.execute("DROP FUNCTION getfunc_f3(int, varchar)")

      // RETURNS TABLE requires PostgreSQL 8.4+
      stmt.execute(
          "CREATE OR REPLACE FUNCTION getfunc_f5() RETURNS TABLE (i int) LANGUAGE sql AS 'SELECT 1'")

      rs = dbmd.getFunctions("", "", "getfunc_f5")
      assert(!rs.next())
      rs.close()
      stmt.execute("DROP FUNCTION getfunc_f5()")
    } else {
      // For PG 8.3 or 8.2 it will resulted in unknown function type
      var stmt: Statement = conn.createStatement()
      stmt.execute(
          "CREATE OR REPLACE FUNCTION getfunc_f1(int, varchar) RETURNS int AS 'SELECT 1;' LANGUAGE SQL")
      var rs: ResultSet = dbmd.getFunctions("", "", "getfunc_f1")
      assert(!rs.next())
      rs.close()
      stmt.execute("DROP FUNCTION getfunc_f1(int, varchar)")

      stmt.execute(
          "CREATE OR REPLACE FUNCTION getfunc_f3(IN a int, INOUT b varchar, OUT c timestamptz) AS $f$ BEGIN b := 'a'; c := now(); return; END; $f$ LANGUAGE plpgsql")
      rs = dbmd.getFunctions("", "", "getfunc_f3")
      assert(!rs.next())
      rs.close()
      stmt.execute("DROP FUNCTION getfunc_f3(int, varchar)")
    }
  }

  test("getFunctionsWithSpecificTypes") {
    // These function creation are borrow from jdbc2/DatabaseMetaDataTest
    // We modify to ensure new function created are returned by getFunctions()

    val dbmd = conn.getMetaData()
    if (TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_4)) {
      var stmt: Statement = conn.createStatement()
      stmt.execute(
              "CREATE OR REPLACE FUNCTION getfunc_f1(int, varchar) RETURNS int AS 'SELECT 1;' LANGUAGE SQL")
      var rs: ResultSet = dbmd.getFunctions(null, null, "getfunc_f1")
      assert(rs.next())
      assertEquals(rs.getString("FUNCTION_NAME"), "getfunc_f1")
      assertEquals(rs.getShort("FUNCTION_TYPE"), DatabaseMetaData.functionNoTable.toShort)
      assert(!rs.next())
      rs.close()
      stmt.execute("DROP FUNCTION getfunc_f1(int, varchar)")

      stmt.execute(
              "CREATE OR REPLACE FUNCTION getfunc_f3(IN a int, INOUT b varchar, OUT c timestamptz) AS $f$ BEGIN b := 'a'; c := now(); return; END; $f$ LANGUAGE plpgsql")
      rs = dbmd.getFunctions(null, null, "getfunc_f3")
      assert(rs.next())
      assertEquals(rs.getString("FUNCTION_NAME"), "getfunc_f3")
      assertEquals(rs.getShort("FUNCTION_TYPE"), DatabaseMetaData.functionNoTable.toShort)
      assert(!rs.next())
      rs.close()
      stmt.execute("DROP FUNCTION getfunc_f3(int, varchar)")

      // RETURNS TABLE requires PostgreSQL 8.4+
      stmt.execute(
              "CREATE OR REPLACE FUNCTION getfunc_f5() RETURNS TABLE (i int) LANGUAGE sql AS 'SELECT 1'")

      rs = dbmd.getFunctions(null, null, "getfunc_f5")
      assert(rs.next())
      assertEquals(rs.getString("FUNCTION_NAME"), "getfunc_f5")
      assertEquals(rs.getShort("FUNCTION_TYPE"), DatabaseMetaData.functionReturnsTable.toShort)
      assert(!rs.next())
      rs.close()
      stmt.execute("DROP FUNCTION getfunc_f5()")
    } else {
      // For PG 8.3 or 8.2 it will resulted in unknown function type
      var stmt: Statement = conn.createStatement()
      stmt.execute(
              "CREATE OR REPLACE FUNCTION getfunc_f1(int, varchar) RETURNS int AS 'SELECT 1;' LANGUAGE SQL")
      var rs: ResultSet = dbmd.getFunctions(null, null, "getfunc_f1")
      assert(rs.next())
      assertEquals(rs.getString("FUNCTION_NAME"), "getfunc_f1")
      assertEquals(rs.getShort("FUNCTION_TYPE"), DatabaseMetaData.functionResultUnknown.toShort)
      assert(!rs.next())
      rs.close()
      stmt.execute("DROP FUNCTION getfunc_f1(int, varchar)")

      stmt.execute(
              "CREATE OR REPLACE FUNCTION getfunc_f3(IN a int, INOUT b varchar, OUT c timestamptz) AS $f$ BEGIN b := 'a'; c := now(); return; END; $f$ LANGUAGE plpgsql")
      rs = dbmd.getFunctions(null, null, "getfunc_f3")
      assert(rs.next())
      assertEquals(rs.getString("FUNCTION_NAME"), "getfunc_f3")
      assertEquals(rs.getShort("FUNCTION_TYPE"), DatabaseMetaData.functionResultUnknown.toShort)
      assert(!rs.next())
      rs.close()
      stmt.execute("DROP FUNCTION getfunc_f3(int, varchar)")
    }
  }

  test("sortedDataTypes") {
    // https://github.com/pgjdbc/pgjdbc/issues/716
    val dbmd = conn.getMetaData()
    val rs = dbmd.getTypeInfo()
    var lastType: Int = java.lang.Integer.MIN_VALUE
    while (rs.next()) {
      val dataType = rs.getInt("DATA_TYPE")
      assert(lastType <= dataType)
      lastType = dataType
    }
  }

  test("getSqlTypes") {
    if (TestUtil.haveMinimumServerVersion(conn, ServerVersion.v10)) {
      Using.resource(TestUtil.openPrivilegedDB()) { privileged =>
        Using.resource(privileged.createStatement()) { stmt =>
          // create a function called array_in
          stmt.execute("CREATE OR REPLACE FUNCTION public.array_in(anyarray, oid, integer)\n"
              + " RETURNS anyarray\n"
              + " LANGUAGE internal\n"
              + " STABLE PARALLEL SAFE STRICT\n"
              + "AS $function$array_in$function$")
        }
        val dbmd = privileged.getMetaData()
        val rs = dbmd.getTypeInfo()
        Using.resource(privileged.createStatement()) { stmt =>
          stmt.execute("drop function public.array_in(anyarray, oid, integer)")
        }
      }
    }
  }
}
