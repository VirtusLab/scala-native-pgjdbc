/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.core.{Oid, ServerVersion}

import java.sql.{ResultSet, Statement}
import java.util.Locale

/** Ported from pgjdbc's core/OidValuesCorrectnessTest.java.
  *
  * Test to check if values in Oid class are correct with Oid values in a database.
  */
class OidValuesCorrectnessTests extends BaseTest:

  /** List to contain names of all variables, which should be ignored by this test. Prevents situation
    * that a new value will be added to Oid class with ignoring the test.
    */
  private val oidsToIgnore: List[String] = List(
    "UNSPECIFIED" // UNSPECIFIED isn't an Oid, it's a value to specify that Oid value is unspecified
  )

  /** Map to contain Oid names with server version of their support. Prevents that some Oid values
    * will be tested with a database not supporting given Oid.
    */
  private val oidsMinimumVersions: Map[String, ServerVersion] = Map(
    "JSON" -> ServerVersion.v9_2,
    "JSON_ARRAY" -> ServerVersion.v9_2,
    "JSONB" -> ServerVersion.v9_4,
    "JSONB_ARRAY" -> ServerVersion.v9_4,
    "MACADDR8" -> ServerVersion.v10,
  )

  /** Map to contain Oid names with their proper names from pg_type table (typname) if they are
    * different. Helps in situation when variable name in Oid class isn't the same as typname in
    * pg_type table.
    */
  private val oidTypeNames: Map[String, String] = Map(
    "BOX_ARRAY" -> "_BOX",
    "INT2_ARRAY" -> "_INT2",
    "INT4_ARRAY" -> "_INT4",
    "INT8_ARRAY" -> "_INT8",
    "TEXT_ARRAY" -> "_TEXT",
    "NUMERIC_ARRAY" -> "_NUMERIC",
    "FLOAT4_ARRAY" -> "_FLOAT4",
    "FLOAT8_ARRAY" -> "_FLOAT8",
    "BOOL_ARRAY" -> "_BOOL",
    "DATE_ARRAY" -> "_DATE",
    "TIME_ARRAY" -> "_TIME",
    "TIMETZ_ARRAY" -> "_TIMETZ",
    "TIMESTAMP_ARRAY" -> "_TIMESTAMP",
    "TIMESTAMPTZ_ARRAY" -> "_TIMESTAMPTZ",
    "BYTEA_ARRAY" -> "_BYTEA",
    "VARCHAR_ARRAY" -> "_VARCHAR",
    "OID_ARRAY" -> "_OID",
    "BPCHAR_ARRAY" -> "_BPCHAR",
    "MONEY_ARRAY" -> "_MONEY",
    "NAME_ARRAY" -> "_NAME",
    "BIT_ARRAY" -> "_BIT",
    "INTERVAL_ARRAY" -> "_INTERVAl",
    "CHAR_ARRAY" -> "_CHAR",
    "VARBIT_ARRAY" -> "_VARBIT",
    "UUID_ARRAY" -> "_UUID",
    "XML_ARRAY" -> "_XML",
    "POINT_ARRAY" -> "_POINT",
    "JSONB_ARRAY" -> "_JSONB",
    "JSON_ARRAY" -> "_JSON",
    "REF_CURSOR" -> "REFCURSOR",
    "REF_CURSOR_ARRAY" -> "_REFCURSOR",
  )

  // Scala Native: pgjdbc builds this list by reflection (Oid.class.getFields() + field.getInt(null)),
  // which Scala Native does not have; a macro enumerates the public Int fields of Oid at compile
  // time instead (on the JVM pgjdbc's Oid, on Native the driver's), see PublicIntConstants.
  private val allOids: List[(String, Int)] = PublicIntConstants.of("org.postgresql.core.Oid")

  private def data: List[(String, Int)] =
    allOids.filterNot((name, _) => oidsToIgnore.contains(name))

  /** The testcase to check if expected value of Oid, read from a database, is the same as value
    * written in the Oid class.
    */
  for (oidName, oidValue) <- data do
    conn.test(s"testValue[$oidName, $oidValue]") { con =>
      // check if Oid can be tested with given database by checking version
      if oidsMinimumVersions.contains(oidName) then
        assume(TestUtil.haveMinimumServerVersion(con, oidsMinimumVersions(oidName)))

      val typeName = oidTypeNames.getOrElse(oidName, oidName)

      val stmt: Statement = con.createStatement()
      stmt.execute("select oid from pg_type where typname = '" + typeName.toLowerCase(Locale.ROOT) + "'")
      val resultSet: ResultSet = stmt.getResultSet()

      // resultSet have to have next row
      assert(resultSet.next(), "Oid value doesn't exist for oid " + oidName + ";with used type: " + typeName)
      // check if expected value from a database is the same as value in Oid class
      assertEquals(oidValue, resultSet.getInt(1), "Wrong value for oid: " + oidName + ";with used type: " + typeName)
    }

end OidValuesCorrectnessTests
