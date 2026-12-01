/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.util.ByteConverter

import java.math.{BigDecimal, BigInteger}

/** Ported from pgjdbc's util/BigDecimalByteConverterTest.java.
  *
  * @author Brett Okken
  */
class BigDecimalByteConverterTests extends munit.FunSuite:

  private def data: List[BigDecimal] = List(
    new BigDecimal("0.1"),
    new BigDecimal("0.10"),
    new BigDecimal("0.01"),
    new BigDecimal("0.001"),
    new BigDecimal("0.0001"),
    new BigDecimal("0.00001"),
    new BigDecimal("1.0"),
    new BigDecimal("0.000000000000000000000000000000000000000000000000000"),
    new BigDecimal("0.100000000000000000000000000000000000000000000009900"),
    new BigDecimal("-1.0"),
    new BigDecimal("-1"),
    new BigDecimal("1.2"),
    new BigDecimal("-2.05"),
    new BigDecimal("0.000000000000000000000000000990"),
    new BigDecimal("-0.000000000000000000000000000990"),
    new BigDecimal("10.0000000000099"),
    new BigDecimal(".10000000000000"),
    new BigDecimal("1.10000000000000"),
    new BigDecimal("99999.2"),
    new BigDecimal("99999"),
    new BigDecimal("-99999.2"),
    new BigDecimal("-99999"),
    new BigDecimal("2147483647"),
    new BigDecimal("-2147483648"),
    new BigDecimal("2147483648"),
    new BigDecimal("-2147483649"),
    new BigDecimal("9223372036854775807"),
    new BigDecimal("-9223372036854775808"),
    new BigDecimal("9223372036854775808"),
    new BigDecimal("-9223372036854775809"),
    new BigDecimal("10223372036850000000"),
    new BigDecimal("19223372036854775807"),
    new BigDecimal("19223372036854775807.300"),
    new BigDecimal("-19223372036854775807.300"),
    new BigDecimal(BigInteger.valueOf(1234567890987654321L), -1),
    new BigDecimal(BigInteger.valueOf(1234567890987654321L), -5),
    new BigDecimal(BigInteger.valueOf(-1234567890987654321L), -3),
    new BigDecimal(BigInteger.valueOf(6), -8),
    new BigDecimal("30000"),
    new BigDecimal("40000").setScale(15),
    new BigDecimal("20000.000000000000000000"),
    new BigDecimal("9990000").setScale(8),
    new BigDecimal("1000000").setScale(31),
    new BigDecimal("10000000000000000000000000000000000000").setScale(14),
    new BigDecimal("90000000000000000000000000000000000000"),
  )

  for (number, idx) <- data.zipWithIndex do
    test(s"binary[$idx] number = ${number.toPlainString()}") {
      testBinaryConversion(number)
    }

  test("bigDecimal10_pow_131072_minus_1") {
    testBinaryConversion(
      new BigDecimal(BigInteger.TEN.pow(131072).subtract(BigInteger.ONE))
    )
  }

  private def testBinaryConversion(number: BigDecimal): Unit =
    val bytes = ByteConverter.numeric(number)
    val actual = ByteConverter.numeric(bytes).asInstanceOf[BigDecimal]
    if number.scale() >= 0 then
      assertEquals(actual, number)
    else
      assertEquals(actual.toPlainString(), number.toPlainString())

  test("testSpecialNumericValues") {
    // pgjdbc's assertEquals(Object, Object) compares with equals(); Double.valueOf(NaN).equals(NaN) is
    // true, while Scala's == on boxed numbers compares numerically (NaN != NaN), so equals() is used.
    val nan = ByteConverter.numeric(Array[Byte](0, 0, 0, 0, 0xC0.toByte, 0, 0, 0))
    assert(java.lang.Double.valueOf(Double.NaN).equals(nan), s"expected NaN, got $nan")
    val pinf = ByteConverter.numeric(Array[Byte](0, 0, 0, 0, 0xD0.toByte, 0, 0, 0))
    assert(java.lang.Double.valueOf(Double.PositiveInfinity).equals(pinf), s"expected Infinity, got $pinf")
    val ninf = ByteConverter.numeric(Array[Byte](0, 0, 0, 0, 0xF0.toByte, 0, 0, 0))
    assert(java.lang.Double.valueOf(Double.NegativeInfinity).equals(ninf), s"expected -Infinity, got $ninf")
  }

end BigDecimalByteConverterTests
