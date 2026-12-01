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

import java.math.BigDecimal

/** Ported from pgjdbc's util/UnusualBigDecimalByteConverterTest.java.
  *
  * Tests unusual binary representations of numeric values.
  * @author Brett Okken
  */
class UnusualBigDecimalByteConverterTests extends munit.FunSuite:

  /** Typically a number < 1 would have sections of leading '0' values represented in weight rather
    * than including as short values.
    */
  test("test_4_leading_0") {
    // len 2
    // weight -1
    // scale 5
    val data = Array[Byte](0, 2, -1, -1, 0, 0, 0, 5, 0, 0, 23, 112)
    val actual = ByteConverter.numeric(data).asInstanceOf[BigDecimal]
    assertEquals(actual, new BigDecimal("0.00006"))
  }

end UnusualBigDecimalByteConverterTests
