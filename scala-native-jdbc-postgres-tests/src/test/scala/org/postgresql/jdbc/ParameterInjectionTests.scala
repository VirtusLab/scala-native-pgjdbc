/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import tests.TestUtil

import java.math.BigDecimal
import java.sql.{PreparedStatement, SQLException}

/**
 * Ported from pgjdbc's jdbc/ParameterInjectionTest.java.
 */
class ParameterInjectionTests extends munit.FunSuite:

  private trait ParameterBinder:
    @throws[SQLException]
    def bind(stmt: PreparedStatement): Unit

  private def testParamInjection(bindPositiveOne: ParameterBinder, bindNegativeOne: ParameterBinder): Unit =
    val conn = TestUtil.openDB()
    try
      {
        val stmt = conn.prepareStatement("SELECT -?")
        bindPositiveOne.bind(stmt)
        val rs1 = stmt.executeQuery()
        try
          assert(rs1.next())
          assertEquals(rs1.getMetaData().getColumnCount(), 1,
            "number of result columns must match")
          val value = rs1.getInt(1)
          assertEquals(value, -1)
        finally rs1.close()
        bindNegativeOne.bind(stmt)
        val rs2 = stmt.executeQuery()
        try
          assert(rs2.next())
          assertEquals(rs2.getMetaData().getColumnCount(), 1,
            "number of result columns must match")
          val value = rs2.getInt(1)
          assertEquals(value, 1)
        finally rs2.close()
      }
      {
        val stmt = conn.prepareStatement("SELECT -?, ?")
        bindPositiveOne.bind(stmt)
        stmt.setString(2, "\nWHERE false --")
        val rs1 = stmt.executeQuery()
        try
          assert(rs1.next(), "ResultSet should contain a row")
          assertEquals(rs1.getMetaData().getColumnCount(), 2,
            "rs.getMetaData().getColumnCount(")
          val value = rs1.getInt(1)
          assertEquals(value, -1)
        finally rs1.close()

        bindNegativeOne.bind(stmt)
        stmt.setString(2, "\nWHERE false --")
        val rs2 = stmt.executeQuery()
        try
          assert(rs2.next(), "ResultSet should contain a row")
          assertEquals(rs2.getMetaData().getColumnCount(), 2, "rs.getMetaData().getColumnCount(")
          val value = rs2.getInt(1)
          assertEquals(value, 1)
        finally rs2.close()
      }
    finally conn.close()

  test("handleInt2") {
    testParamInjection(
      stmt => {
        stmt.setShort(1, 1.toShort)
      },
      stmt => {
        stmt.setShort(1, (-1).toShort)
      }
    )
  }

  test("handleInt4") {
    testParamInjection(
      stmt => {
        stmt.setInt(1, 1)
      },
      stmt => {
        stmt.setInt(1, -1)
      }
    )
  }

  test("handleBigInt") {
    testParamInjection(
      stmt => {
        stmt.setLong(1, 1L)
      },
      stmt => {
        stmt.setLong(1, -1L)
      }
    )
  }

  test("handleNumeric") {
    testParamInjection(
      stmt => {
        stmt.setBigDecimal(1, new BigDecimal("1"))
      },
      stmt => {
        stmt.setBigDecimal(1, new BigDecimal("-1"))
      }
    )
  }

  test("handleFloat") {
    testParamInjection(
      stmt => {
        stmt.setFloat(1, 1)
      },
      stmt => {
        stmt.setFloat(1, -1)
      }
    )
  }

  test("handleDouble") {
    testParamInjection(
      stmt => {
        stmt.setDouble(1, 1)
      },
      stmt => {
        stmt.setDouble(1, -1)
      }
    )
  }
