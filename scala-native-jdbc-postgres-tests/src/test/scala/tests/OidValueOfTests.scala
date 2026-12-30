/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.core.Oid

/** Ported from pgjdbc's core/OidValueOfTest.java. */
class OidValueOfTests extends munit.FunSuite:

  private val data: List[(Int, String)] = List(
    (25, "TEXT"),
    (0, "UNSPECIFIED"),
    (199, "JSON_ARRAY"),
    (100, "100"),
  )

  for (expected, value) <- data do
    test(s"run[$expected, $value]") {
      assertEquals(Oid.valueOf(value), expected)
    }

end OidValueOfTests
