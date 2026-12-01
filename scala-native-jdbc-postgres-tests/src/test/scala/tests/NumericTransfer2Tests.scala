/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.math.{BigDecimal as JBigDecimal, BigInteger}
import java.sql.{Connection, PreparedStatement, ResultSet, SQLException, Statement}
import java.util.Properties

import org.postgresql.PGProperty
import org.postgresql.core.Oid

/**
 * Ported from pgjdbc's NumericTransfer2Test.java.
 * Tests numeric binary transfer with various BigDecimal values.
 * Parameterized across BinaryMode and a collection of BigDecimal values.
 */
class NumericTransfer2Tests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  case class Params(binaryMode: BinaryMode, value: JBigDecimal):
    override def toString: String =
      s"binary=$binaryMode, value=${value.toPlainString}"

  private val testValues: List[JBigDecimal] = List(
    new JBigDecimal("1.0"),
    new JBigDecimal("0.000000000000000000000000000000000000000000000000000"),
    new JBigDecimal("0.100000000000000000000000000000000000000000000009900"),
    new JBigDecimal("-1.0"),
    new JBigDecimal("-1"),
    new JBigDecimal("1.2"),
    new JBigDecimal("-2.05"),
    new JBigDecimal("0.000000000000000000000000000990"),
    new JBigDecimal("-0.000000000000000000000000000990"),
    new JBigDecimal("10.0000000000099"),
    new JBigDecimal(".10000000000000"),
    new JBigDecimal("1.10000000000000"),
    new JBigDecimal("99999.2"),
    new JBigDecimal("99999"),
    new JBigDecimal("-99999.2"),
    new JBigDecimal("-99999"),
    new JBigDecimal("2147483647"),
    new JBigDecimal("-2147483648"),
    new JBigDecimal("2147483648"),
    new JBigDecimal("-2147483649"),
    new JBigDecimal("9223372036854775807"),
    new JBigDecimal("-9223372036854775808"),
    new JBigDecimal("9223372036854775808"),
    new JBigDecimal("-9223372036854775809"),
    new JBigDecimal("10223372036850000000"),
    new JBigDecimal("19223372036854775807"),
    new JBigDecimal("19223372036854775807.300"),
    new JBigDecimal("-19223372036854775807.300"),
    new JBigDecimal(BigInteger.valueOf(1234567890987654321L), -1),
    new JBigDecimal(BigInteger.valueOf(1234567890987654321L), -5),
    new JBigDecimal(BigInteger.valueOf(-1234567890987654321L), -3),
    new JBigDecimal(BigInteger.valueOf(6), -8),
    new JBigDecimal("30000"),
    new JBigDecimal("40000").setScale(15),
    new JBigDecimal("20000.00000000000000000000"),
    new JBigDecimal("9990000").setScale(10),
    new JBigDecimal("1000000").setScale(20),
    new JBigDecimal("10000000000000000000000000000000000000").setScale(20),
    new JBigDecimal("90000000000000000000000000000000000000"),
  )

  private val allParams: List[Params] =
    for
      binaryMode <- BinaryMode.values.toList
      value <- testValues
    yield Params(binaryMode, value)

  private def fixture(params: Params) = FunFixture[Connection](
    setup = _ =>
      val props = params.binaryMode.connProps
      PGProperty.BINARY_TRANSFER_ENABLE.set(props, Oid.NUMERIC)
      TestUtil.openDB(props),
    teardown = c => TestUtil.closeDB(c)
  )

  for params <- allParams do
    fixture(params).test(s"receiveValue ($params)") { con =>
      val valString = params.value.toPlainString
      val st = con.createStatement()
      try
        val sql = s"SELECT $valString::numeric"
        val rs = st.executeQuery(sql)
        try
          assert(rs.next())
          assertEquals(rs.getBigDecimal(1).toPlainString, valString,
            s"getBigDecimal for $sql")
        finally rs.close()
      finally st.close()
    }

  for params <- allParams do
    fixture(params).test(s"sendReceiveValue ($params)") { con =>
      val valString = params.value.toPlainString
      val pst = con.prepareStatement("select ?::numeric")
      try
        pst.setBigDecimal(1, params.value)
        val rs = pst.executeQuery()
        try
          assert(rs.next())
          assertEquals(rs.getBigDecimal(1).toPlainString, valString,
            s"getBigDecimal for $valString")
        finally rs.close()
      finally pst.close()
    }

end NumericTransfer2Tests
