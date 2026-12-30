/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.util.PGobject

import java.sql.{Connection, PreparedStatement}

import tests.TestUtil

/** Ported from pgjdbc's org/postgresql/jdbc/BitFieldTest.java.
  *
  * pgjdbc's test extends BaseTest4 (no parameters, so the default binary mode) and its setUp opens a
  * second connection over the one BaseTest4 opened; one connection per test is enough here.
  */
class BitFieldTests extends munit.FunSuite:
  import BitFieldTests.*

  val conn: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val con = TestUtil.openDB()
      val stmt = con.createStatement()
      for testData <- testBitValues do
        TestUtil.createTempTable(con, testData.tableName, testData.tableFields)
        stmt.execute(String.format("INSERT INTO %s values(b'%s')", testData.tableName, testData.bitValue))
      stmt.close()
      con
    ,
    teardown = con =>
      val stmt = con.createStatement()
      for testData <- testBitValues do stmt.execute(String.format("DROP TABLE %s", testData.tableName))
      stmt.close()
      TestUtil.closeDB(con)
  )

  conn.test("TestGetObjectForBitFields") { con =>
    // Start from 1 to skip the first testBit value
    for testData <- testBitValues do
      val pstmt =
        con.prepareStatement(String.format("SELECT field_bit FROM %s " + "limit 1", testData.tableName))
      checkBitFieldValue(pstmt, testData.bitValue, testData.isVarBit)
      pstmt.close()
  }

  conn.test("TestSetBitParameter") { con =>
    for testData <- testBitValues do
      val pstmt = con.prepareStatement(
        String.format("SELECT field_bit FROM %s where ", testData.tableName) + "field_bit = ?"
      )
      val param = new PGobject()
      param.setValue(testData.bitValue)
      param.setType(if testData.isVarBit then "varbit" else "bit")
      pstmt.setObject(1, param)
      checkBitFieldValue(pstmt, testData.bitValue, testData.isVarBit)
      pstmt.close()
  }

  private def checkBitFieldValue(pstmt: PreparedStatement, bitValue: String, isVarBit: Boolean): Unit =
    val rs = pstmt.executeQuery()
    assert(rs.next())
    val o = rs.getObject(1)
    if bitValue.length() == 1 && !isVarBit then
      assert(o.isInstanceOf[java.lang.Boolean], "Failed for " + bitValue)
      val b = o.asInstanceOf[java.lang.Boolean]
      assertEquals(b, java.lang.Boolean.valueOf(bitValue.charAt(0) == '1'), "Failed for " + bitValue)
    else
      assert(o.isInstanceOf[PGobject], "Failed for " + bitValue)
      val pGobject = o.asInstanceOf[PGobject]
      assertEquals(pGobject.getValue(), bitValue, "Failed for " + bitValue)
    val s = rs.getString(1)
    assertEquals(s, bitValue)

object BitFieldTests:
  private final class TestData(
      val bitValue: String,
      val tableName: String,
      val tableFields: String,
      val isVarBit: Boolean
  )

  private val fieldName = "field_bit"
  val testBitValue = "0101010100101010101010100101"
  private val testBitValues: Array[TestData] = Array(
    new TestData("0", "test_bit_field_0a", fieldName + " bit", false),
    new TestData("0", "test_bit_field_0b", fieldName + " bit(1)", false),
    new TestData("1", "test_bit_field_1a", fieldName + " bit", false),
    new TestData("1", "test_bit_field_1b", fieldName + " bit(1)", false),
    new TestData(
      testBitValue,
      "test_bit_field_gt1_1",
      String.format("%s bit(%d)", fieldName, Integer.valueOf(testBitValue.length())),
      false
    ),
    new TestData(
      testBitValue,
      "test_varbit_field_gt1_1",
      String.format("%s varbit(%d)", fieldName, Integer.valueOf(testBitValue.length())),
      true
    ),
    new TestData("1", "test_varbit_field_1", String.format("%s varbit(1)", fieldName), true),
    new TestData("0", "test_varbit_field_0", String.format("%s varbit(1)", fieldName), true)
  )
