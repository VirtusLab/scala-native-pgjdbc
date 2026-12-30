/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.ssl.PGjdbcHostnameVerifier

/** Ported from pgjdbc's CommonNameVerifierTest.java. */
class CommonNameVerifierTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val data: List[(String, String, Int)] = List(
    ("com", "host.com", -1),
    ("*.com", "host.com", -1),
    ("*.com", "*.*.com", -1),
    ("**.com", "*.com", -1),
    ("a.com", "*.host.com", -1),
    ("host.com", "subhost.host.com", -1),
    ("host.com", "host.com", 0),
  )

  for (a, b, expected) <- data do
    test(s"comparePatterns: $a vs $b => $expected"):
      val comparator = PGjdbcHostnameVerifier.HOSTNAME_PATTERN_COMPARATOR
      assertEquals(
        comparator.compare(a, b),
        expected,
        s"$a vs $b",
      )
      assertEquals(
        comparator.compare(b, a),
        -expected,
        s"$b vs $a",
      )
