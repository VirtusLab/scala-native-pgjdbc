/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, DatabaseMetaData, ResultSet, SQLException, Statement}
import java.util.Properties
import scala.collection.mutable.ListBuffer
import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion
import org.postgresql.jdbc.PgConnection

class DatabaseMetaDataHideUnprivilegedObjectsTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val COLUMNS = "digit int4, name text"

  var hidingCon: Connection = null
  var nonHidingCon: Connection = null
  var privilegedCon: Connection = null
  var pgConnection: PgConnection = null
  var hidingDatabaseMetaData: DatabaseMetaData = null
  var nonHidingDatabaseMetaData: DatabaseMetaData = null

  override def beforeAll(): Unit =
    val props = new Properties()
    privilegedCon = TestUtil.openPrivilegedDB()
    pgConnection = privilegedCon.unwrap(classOf[PgConnection])
    val stmt = privilegedCon.createStatement()

    createTestDataObjectsWithRangeOfPrivilegesInSchema("high_privileges_schema")
    stmt.executeUpdate("GRANT ALL ON SCHEMA high_privileges_schema TO " + TestUtil.getUser())
    stmt.executeUpdate("REVOKE ALL ON SCHEMA high_privileges_schema FROM public")

    createTestDataObjectsWithRangeOfPrivilegesInSchema("low_privileges_schema")
    stmt.executeUpdate("GRANT USAGE ON SCHEMA low_privileges_schema TO " + TestUtil.getUser())
    stmt.executeUpdate("REVOKE ALL ON SCHEMA low_privileges_schema FROM public")

    createTestDataObjectsWithRangeOfPrivilegesInSchema("no_privileges_schema")
    stmt.executeUpdate("REVOKE ALL ON SCHEMA no_privileges_schema FROM " + TestUtil.getUser())
    stmt.executeUpdate("REVOKE ALL ON SCHEMA no_privileges_schema FROM public")

    stmt.close()

    nonHidingDatabaseMetaData = getNonHidingDatabaseMetaData(props)
    hidingDatabaseMetaData = getHidingDatabaseMetaData(props)

  override def afterAll(): Unit =
    TestUtil.closeDB(hidingCon)
    TestUtil.closeDB(nonHidingCon)
    TestUtil.dropSchema(privilegedCon, "high_privileges_schema")
    TestUtil.dropSchema(privilegedCon, "low_privileges_schema")
    TestUtil.dropSchema(privilegedCon, "no_privileges_schema")
    TestUtil.closeDB(privilegedCon)

  private def getHidingDatabaseMetaData(props: Properties): DatabaseMetaData =
    PGProperty.HIDE_UNPRIVILEGED_OBJECTS.set(props, true)
    hidingCon = TestUtil.openDB(props)
    if isSuperUser(hidingCon) then
      fail("Test for hiding database objects will not work while:" + TestUtil.getUser() + " has a SUPERUSER role.")
    hidingCon.getMetaData()

  private def getNonHidingDatabaseMetaData(props: Properties): DatabaseMetaData =
    nonHidingCon = TestUtil.openDB(props)
    nonHidingCon.getMetaData()

  private def createTestDataObjectsWithRangeOfPrivilegesInSchema(schema: String): Unit =
    TestUtil.createSchema(privilegedCon, schema)
    createSimpleTablesInSchema(schema, Array("owned_table", "all_grants_table", "insert_granted_table", "select_granted_table", "no_grants_table"))

    val stmt = privilegedCon.createStatement()
    stmt.executeUpdate(
      "CREATE FUNCTION " + schema + ".execute_granted_add_function(integer, integer) RETURNS integer AS 'select $1 + $2;' LANGUAGE SQL IMMUTABLE RETURNS NULL ON NULL INPUT")
    stmt.executeUpdate(
      "CREATE FUNCTION " + schema + ".no_grants_add_function(integer, integer) RETURNS integer AS 'select $1 + $2;' LANGUAGE SQL IMMUTABLE RETURNS NULL ON NULL INPUT")

    if pgConnection.haveMinimumServerVersion(ServerVersion.v11) then
      stmt.executeUpdate(
        "CREATE PROCEDURE " + schema + ".execute_granted_insert_procedure( a integer, b integer) LANGUAGE SQL AS 'select $1 + $2;'")
      stmt.executeUpdate(
        "CREATE PROCEDURE " + schema + ".no_grants_insert_procedure( a integer, b integer) LANGUAGE SQL AS 'select $1 + $2;'")

    stmt.executeUpdate(
      "CREATE OR REPLACE VIEW " + schema + ".select_granted_view AS SELECT name FROM " + schema + ".select_granted_table")
    stmt.executeUpdate(
      "CREATE OR REPLACE VIEW " + schema + ".no_grants_view AS SELECT name FROM " + schema + ".owned_table")
    stmt.executeUpdate(
      "CREATE TYPE " + schema + ".usage_granted_composite_type AS (f1 int, f2 text)")
    stmt.executeUpdate(
      "CREATE TYPE " + schema + ".no_grants_composite_type AS (f1 int, f2 text)")
    stmt.executeUpdate(
      "CREATE DOMAIN " + schema + ".usage_granted_us_postal_code_domain CHAR(5) NOT NULL")
    stmt.executeUpdate(
      "CREATE DOMAIN " + schema + ".no_grants_us_postal_code_domain AS CHAR(5) NOT NULL")

    if pgConnection.haveMinimumServerVersion(ServerVersion.v9_2) then
      stmt.executeUpdate("REVOKE ALL ON TYPE " + schema + ".usage_granted_composite_type FROM public RESTRICT")
      stmt.executeUpdate("REVOKE ALL ON TYPE " + schema + ".no_grants_composite_type FROM public RESTRICT")
      stmt.executeUpdate("GRANT USAGE on TYPE " + schema + ".usage_granted_composite_type TO " + TestUtil.getUser())
      stmt.executeUpdate("REVOKE ALL ON TYPE " + schema + ".usage_granted_us_postal_code_domain FROM public RESTRICT")
      stmt.executeUpdate("REVOKE ALL ON TYPE " + schema + ".no_grants_us_postal_code_domain FROM public RESTRICT")
      stmt.executeUpdate("GRANT USAGE on TYPE " + schema + ".usage_granted_us_postal_code_domain TO " + TestUtil.getUser())

    revokeAllOnFunctions(schema, Array("execute_granted_add_function(integer, integer)", "no_grants_add_function(integer, integer)"))
    revokeAllOnTables(schema, Array("owned_table", "all_grants_table", "insert_granted_table", "select_granted_table", "no_grants_table", "select_granted_view", "no_grants_view"))

    stmt.executeUpdate(
      "GRANT ALL ON FUNCTION " + schema + ".execute_granted_add_function(integer, integer) TO " + TestUtil.getUser())

    if pgConnection.haveMinimumServerVersion(ServerVersion.v11) then
      revokeAllOnProcedures(schema, Array("execute_granted_insert_procedure(integer, integer)", "no_grants_insert_procedure(integer, integer)"))
      stmt.executeUpdate(
        "GRANT ALL ON PROCEDURE " + schema + ".execute_granted_insert_procedure(integer, integer) TO " + TestUtil.getUser())

    stmt.executeUpdate("ALTER TABLE " + schema + ".owned_table OWNER TO " + TestUtil.getUser())
    stmt.executeUpdate("GRANT ALL ON TABLE " + schema + ".all_grants_table TO " + TestUtil.getUser())
    stmt.executeUpdate("GRANT INSERT ON TABLE " + schema + ".insert_granted_table TO " + TestUtil.getUser())
    stmt.executeUpdate("GRANT SELECT ON TABLE " + schema + ".select_granted_table TO " + TestUtil.getUser())
    stmt.executeUpdate("GRANT SELECT ON TABLE " + schema + ".select_granted_view TO " + TestUtil.getUser())
    stmt.close()

  private def revokeAllOnProcedures(schema: String, procedures: Array[String]): Unit =
    val stmt = privilegedCon.createStatement()
    for procedure <- procedures do
      stmt.executeUpdate("REVOKE ALL ON PROCEDURE " + schema + "." + procedure + " FROM public RESTRICT")
      stmt.executeUpdate("REVOKE ALL ON PROCEDURE  " + schema + "." + procedure + " FROM " + TestUtil.getUser() + " RESTRICT")
    stmt.close()

  private def revokeAllOnFunctions(schema: String, functions: Array[String]): Unit =
    val stmt = privilegedCon.createStatement()
    for function <- functions do
      stmt.executeUpdate("REVOKE ALL ON FUNCTION " + schema + "." + function + " FROM public RESTRICT")
      stmt.executeUpdate("REVOKE ALL ON FUNCTION  " + schema + "." + function + " FROM " + TestUtil.getUser() + " RESTRICT")
    stmt.close()

  private def revokeAllOnTables(schema: String, tables: Array[String]): Unit =
    val stmt = privilegedCon.createStatement()
    for table <- tables do
      stmt.executeUpdate("REVOKE ALL ON TABLE " + schema + "." + table + " FROM public RESTRICT")
      stmt.executeUpdate("REVOKE ALL ON TABLE  " + schema + "." + table + " FROM " + TestUtil.getUser() + " RESTRICT")
    stmt.close()

  private def createSimpleTablesInSchema(schema: String, tables: Array[String]): Unit =
    for tableName <- tables do
      TestUtil.createTable(privilegedCon, schema + "." + tableName, COLUMNS)

  private def isSuperUser(connection: Connection): Boolean =
    val st = connection.createStatement()
    st.executeQuery("SHOW is_superuser;")
    val rs = st.getResultSet()
    rs.next()
    val connIsSuper = "on".equalsIgnoreCase(rs.getString(1))
    st.close()
    connIsSuper

  private def getSchemaNames(databaseMetaData: DatabaseMetaData): List[String] =
    val schemaNames = ListBuffer[String]()
    val rs = databaseMetaData.getSchemas()
    while rs.next() do
      schemaNames += rs.getString("TABLE_SCHEM")
    schemaNames.toList

  private def getTableNames(databaseMetaData: DatabaseMetaData, schemaPattern: String): List[String] =
    val tableNames = ListBuffer[String]()
    val rs = databaseMetaData.getTables(null, schemaPattern, null, Array("TABLE"))
    while rs.next() do
      tableNames += rs.getString("TABLE_NAME")
    tableNames.toList

  private def getViewNames(databaseMetaData: DatabaseMetaData, schemaPattern: String): List[String] =
    val viewNames = ListBuffer[String]()
    val rs = databaseMetaData.getTables(null, schemaPattern, null, Array("VIEW"))
    while rs.next() do
      viewNames += rs.getString("TABLE_NAME")
    viewNames.toList

  private def getFunctionNames(databaseMetaData: DatabaseMetaData, schemaPattern: String): List[String] =
    val functionNames = ListBuffer[String]()
    val rs = databaseMetaData.getFunctions(null, schemaPattern, null)
    while rs.next() do
      functionNames += rs.getString("FUNCTION_NAME")
    functionNames.toList

  private def getProcedureNames(databaseMetaData: DatabaseMetaData, schemaPattern: String): List[String] =
    val procedureNames = ListBuffer[String]()
    val rs = databaseMetaData.getProcedures(null, schemaPattern, null)
    while rs.next() do
      procedureNames += rs.getString("PROCEDURE_NAME")
    procedureNames.toList

  private def getTypeNames(databaseMetaData: DatabaseMetaData, schemaPattern: String): List[String] =
    val typeNames = ListBuffer[String]()
    val rs = databaseMetaData.getUDTs(null, schemaPattern, null, null)
    while rs.next() do
      typeNames += rs.getString("TYPE_NAME")
    typeNames.toList

  test("getSchemas") {
    val schemasWithHiding = getSchemaNames(hidingDatabaseMetaData)
    assert(schemasWithHiding.contains("pg_catalog"))
    assert(schemasWithHiding.contains("information_schema"))
    assert(schemasWithHiding.contains("high_privileges_schema"))
    assert(schemasWithHiding.contains("low_privileges_schema"))
    assert(!schemasWithHiding.contains("no_privileges_schema"))

    val schemasWithNoHiding = getSchemaNames(nonHidingDatabaseMetaData)
    assert(schemasWithNoHiding.contains("pg_catalog"))
    assert(schemasWithNoHiding.contains("information_schema"))
    assert(schemasWithNoHiding.contains("high_privileges_schema"))
    assert(schemasWithNoHiding.contains("low_privileges_schema"))
    assert(schemasWithNoHiding.contains("no_privileges_schema"))
  }

  test("getTables") {
    var tablesWithHiding = getTableNames(hidingDatabaseMetaData, "high_privileges_schema")
    assert(tablesWithHiding.contains("owned_table"))
    assert(tablesWithHiding.contains("all_grants_table"))
    assert(tablesWithHiding.contains("insert_granted_table"))
    assert(tablesWithHiding.contains("select_granted_table"))
    assert(!tablesWithHiding.contains("no_grants_table"))

    var tablesWithNoHiding = getTableNames(nonHidingDatabaseMetaData, "high_privileges_schema")
    assert(tablesWithNoHiding.contains("owned_table"))
    assert(tablesWithNoHiding.contains("all_grants_table"))
    assert(tablesWithNoHiding.contains("insert_granted_table"))
    assert(tablesWithNoHiding.contains("select_granted_table"))
    assert(tablesWithNoHiding.contains("no_grants_table"))

    tablesWithHiding = getTableNames(hidingDatabaseMetaData, "low_privileges_schema")
    assert(tablesWithHiding.contains("owned_table"))
    assert(tablesWithHiding.contains("all_grants_table"))
    assert(tablesWithHiding.contains("insert_granted_table"))
    assert(tablesWithHiding.contains("select_granted_table"))
    assert(!tablesWithHiding.contains("no_grants_table"))

    tablesWithNoHiding = getTableNames(nonHidingDatabaseMetaData, "low_privileges_schema")
    assert(tablesWithNoHiding.contains("owned_table"))
    assert(tablesWithNoHiding.contains("all_grants_table"))
    assert(tablesWithNoHiding.contains("insert_granted_table"))
    assert(tablesWithNoHiding.contains("select_granted_table"))
    assert(tablesWithNoHiding.contains("no_grants_table"))

    // Or should the tables names not be returned because the schema is not visible?
    tablesWithHiding = getTableNames(hidingDatabaseMetaData, "no_privileges_schema")
    assert(tablesWithHiding.contains("owned_table"))
    assert(tablesWithHiding.contains("all_grants_table"))
    assert(tablesWithHiding.contains("insert_granted_table"))
    assert(tablesWithHiding.contains("select_granted_table"))
    assert(!tablesWithHiding.contains("no_grants_table"))

    tablesWithNoHiding = getTableNames(nonHidingDatabaseMetaData, "no_privileges_schema")
    assert(tablesWithNoHiding.contains("owned_table"))
    assert(tablesWithNoHiding.contains("all_grants_table"))
    assert(tablesWithNoHiding.contains("insert_granted_table"))
    assert(tablesWithNoHiding.contains("select_granted_table"))
    assert(tablesWithNoHiding.contains("no_grants_table"))
  }

  test("getViews") {
    var viewsWithHiding = getViewNames(hidingDatabaseMetaData, "high_privileges_schema")
    assert(viewsWithHiding.contains("select_granted_view"))
    assert(!viewsWithHiding.contains("no_grants_view"))

    var viewsWithNoHiding = getViewNames(nonHidingDatabaseMetaData, "high_privileges_schema")
    assert(viewsWithNoHiding.contains("select_granted_view"))
    assert(viewsWithNoHiding.contains("no_grants_view"))

    viewsWithHiding = getViewNames(hidingDatabaseMetaData, "low_privileges_schema")
    assert(viewsWithHiding.contains("select_granted_view"))
    assert(!viewsWithHiding.contains("no_grants_view"))

    viewsWithNoHiding = getViewNames(nonHidingDatabaseMetaData, "low_privileges_schema")
    assert(viewsWithNoHiding.contains("select_granted_view"))
    assert(viewsWithNoHiding.contains("no_grants_view"))

    // Or should the view names not be returned because the schema is not visible?
    viewsWithHiding = getViewNames(hidingDatabaseMetaData, "no_privileges_schema")
    assert(viewsWithHiding.contains("select_granted_view"))
    assert(!viewsWithHiding.contains("no_grants_view"))

    viewsWithNoHiding = getViewNames(nonHidingDatabaseMetaData, "no_privileges_schema")
    assert(viewsWithNoHiding.contains("select_granted_view"))
    assert(viewsWithNoHiding.contains("no_grants_view"))
  }

  test("getFunctions") {
    var functionsWithHiding = getFunctionNames(hidingDatabaseMetaData, "high_privileges_schema")
    assert(functionsWithHiding.contains("execute_granted_add_function"))
    assert(!functionsWithHiding.contains("no_grants_add_function"))

    var functionsWithNoHiding = getFunctionNames(nonHidingDatabaseMetaData, "high_privileges_schema")
    assert(functionsWithNoHiding.contains("execute_granted_add_function"))
    assert(functionsWithNoHiding.contains("no_grants_add_function"))

    functionsWithHiding = getFunctionNames(hidingDatabaseMetaData, "low_privileges_schema")
    assert(functionsWithHiding.contains("execute_granted_add_function"))
    assert(!functionsWithHiding.contains("no_grants_add_function"))

    functionsWithNoHiding = getFunctionNames(nonHidingDatabaseMetaData, "low_privileges_schema")
    assert(functionsWithNoHiding.contains("execute_granted_add_function"))
    assert(functionsWithNoHiding.contains("no_grants_add_function"))

    // Or should the function names not be returned because the schema is not visible?
    functionsWithHiding = getFunctionNames(hidingDatabaseMetaData, "no_privileges_schema")
    assert(functionsWithHiding.contains("execute_granted_add_function"))
    assert(!functionsWithHiding.contains("no_grants_add_function"))

    functionsWithNoHiding = getFunctionNames(nonHidingDatabaseMetaData, "no_privileges_schema")
    assert(functionsWithNoHiding.contains("execute_granted_add_function"))
    assert(functionsWithNoHiding.contains("no_grants_add_function"))
  }

  test("getProcedures") {
    val executeGranted =
      if TestUtil.haveMinimumServerVersion(hidingCon, ServerVersion.v11) then "execute_granted_insert_procedure"
      else "execute_granted_add_function"
    val noGrants =
      if TestUtil.haveMinimumServerVersion(hidingCon, ServerVersion.v11) then "no_grants_insert_procedure"
      else "no_grants_add_function"

    var proceduresWithHiding = getProcedureNames(hidingDatabaseMetaData, "high_privileges_schema")
    assert(proceduresWithHiding.contains(executeGranted))
    assert(!proceduresWithHiding.contains(noGrants))

    var proceduresWithNoHiding = getProcedureNames(nonHidingDatabaseMetaData, "high_privileges_schema")
    assert(proceduresWithNoHiding.contains(executeGranted))
    assert(proceduresWithNoHiding.contains(noGrants))

    proceduresWithHiding = getProcedureNames(hidingDatabaseMetaData, "low_privileges_schema")
    assert(proceduresWithHiding.contains(executeGranted))
    assert(!proceduresWithHiding.contains(noGrants))

    proceduresWithNoHiding = getProcedureNames(nonHidingDatabaseMetaData, "low_privileges_schema")
    assert(proceduresWithNoHiding.contains(executeGranted))
    assert(proceduresWithNoHiding.contains(noGrants))

    // Or should the function names not be returned because the schema is not visible?
    proceduresWithHiding = getProcedureNames(hidingDatabaseMetaData, "no_privileges_schema")
    assert(proceduresWithHiding.contains(executeGranted))
    assert(!proceduresWithHiding.contains(noGrants))

    proceduresWithNoHiding = getProcedureNames(nonHidingDatabaseMetaData, "no_privileges_schema")
    assert(proceduresWithNoHiding.contains(executeGranted))
    assert(proceduresWithNoHiding.contains(noGrants))
  }

  // According to the JDBC JavaDoc, the applicable UDTs are: JAVA_OBJECT, STRUCT, or DISTINCT.
  test("getUDTs") {
    if pgConnection.haveMinimumServerVersion(ServerVersion.v9_2) then
      var typesWithHiding = getTypeNames(hidingDatabaseMetaData, "high_privileges_schema")
      assert(typesWithHiding.contains("usage_granted_composite_type"))
      assert(typesWithHiding.contains("usage_granted_us_postal_code_domain"))
      assert(!typesWithHiding.contains("no_grants_composite_type"))
      assert(!typesWithHiding.contains("no_grants_us_postal_code_domain"))

      typesWithHiding = getTypeNames(hidingDatabaseMetaData, "low_privileges_schema")
      assert(typesWithHiding.contains("usage_granted_composite_type"))
      assert(typesWithHiding.contains("usage_granted_us_postal_code_domain"))
      assert(!typesWithHiding.contains("no_grants_composite_type"))
      assert(!typesWithHiding.contains("no_grants_us_postal_code_domain"))

      // Or should the types names not be returned because the schema is not visible?
      typesWithHiding = getTypeNames(hidingDatabaseMetaData, "no_privileges_schema")
      assert(typesWithHiding.contains("usage_granted_composite_type"))
      assert(typesWithHiding.contains("usage_granted_us_postal_code_domain"))
      assert(!typesWithHiding.contains("no_grants_composite_type"))
      assert(!typesWithHiding.contains("no_grants_us_postal_code_domain"))

    var typesWithNoHiding = getTypeNames(nonHidingDatabaseMetaData, "high_privileges_schema")
    assert(typesWithNoHiding.contains("usage_granted_composite_type"))
    assert(typesWithNoHiding.contains("no_grants_composite_type"))
    assert(typesWithNoHiding.contains("usage_granted_us_postal_code_domain"))
    assert(typesWithNoHiding.contains("no_grants_us_postal_code_domain"))

    typesWithNoHiding = getTypeNames(nonHidingDatabaseMetaData, "low_privileges_schema")
    assert(typesWithNoHiding.contains("usage_granted_composite_type"))
    assert(typesWithNoHiding.contains("no_grants_composite_type"))
    assert(typesWithNoHiding.contains("usage_granted_us_postal_code_domain"))
    assert(typesWithNoHiding.contains("no_grants_us_postal_code_domain"))

    typesWithNoHiding = getTypeNames(nonHidingDatabaseMetaData, "no_privileges_schema")
    assert(typesWithNoHiding.contains("usage_granted_composite_type"))
    assert(typesWithNoHiding.contains("no_grants_composite_type"))
    assert(typesWithNoHiding.contains("usage_granted_us_postal_code_domain"))
    assert(typesWithNoHiding.contains("no_grants_us_postal_code_domain"))
  }
