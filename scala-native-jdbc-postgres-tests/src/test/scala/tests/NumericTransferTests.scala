/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.math.BigDecimal as JBigDecimal
import java.sql.{Connection, PreparedStatement, ResultSet, SQLException, Statement}
import java.util.Properties

import org.postgresql.PGProperty
import org.postgresql.core.Oid

/**
 * Ported from pgjdbc's NumericTransferTest.java.
 * Tests numeric binary transfer with 1E+0 through 1E+99.
 * Parameterized across BinaryMode.
 */
class NumericTransferTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  private def fixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val props = binaryMode.connProps
      PGProperty.BINARY_TRANSFER_ENABLE.set(props, Oid.NUMERIC)
      TestUtil.openDB(props),
    teardown = c => TestUtil.closeDB(c)
  )

  for binaryMode <- BinaryMode.values.toList do
    fixture(binaryMode).test(s"receive100000 (binary=$binaryMode)") { con =>
      val statement = con.createStatement()
      try
        for sign <- List("", "-") do
          for i <- 0 until 100 do
            val sql = s"SELECT ${sign}1E+${i}::numeric"
            val rs = statement.executeQuery(sql)
            try
              assert(rs.next())
              val expected =
                if i == 0 then s"${sign}1"
                else s"${sign}1${"0" * i}"
              assertEquals(rs.getString(1), expected, s"getString for $sql")
              assertEquals(rs.getBigDecimal(1).toString, expected, s"getBigDecimal for $sql")
            finally rs.close()
      finally statement.close()
    }

  for binaryMode <- BinaryMode.values.toList do
    fixture(binaryMode).test(s"sendReceive100000 (binary=$binaryMode)") { con =>
      val statement = con.prepareStatement("select ?::numeric")
      try
        for sign <- List("", "-") do
          for i <- 0 until 100 do
            val expected =
              if i == 0 then s"${sign}1"
              else s"${sign}1${"0" * i}"
            statement.setBigDecimal(1, new JBigDecimal(expected))
            val rs = statement.executeQuery()
            try
              assert(rs.next())
              assertEquals(rs.getString(1), expected, s"getString for $expected")
              assertEquals(rs.getBigDecimal(1).toString, expected, s"getBigDecimal for $expected")
            finally rs.close()
      finally statement.close()
    }

end NumericTransferTests
