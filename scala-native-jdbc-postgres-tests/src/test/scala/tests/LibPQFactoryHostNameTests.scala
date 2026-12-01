/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.ssl.PGjdbcHostnameVerifier
import org.postgresql.ssl.jdbc4.LibPQFactory

/** Ported from pgjdbc's LibPQFactoryHostNameTest.java. */
class LibPQFactoryHostNameTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val testData: List[(String, String, Boolean)] = List(
    ("host.com", "pattern.com", false),
    ("host.com", ".pattern.com", false),
    ("host.com", "*.pattern.com", false),
    ("host.com", "*.host.com", false),
    ("a.com", "*.host.com", false),
    (".a.com", "*.host.com", false),
    ("longhostname.com", "*.com", true),
    ("longhostname.ru", "*.com", false),
    ("host.com", "host.com", true),
    ("sub.host.com", "host.com", false),
    ("sub.host.com", "sub.host.com", true),
    ("sub.host.com", "*.host.com", true),
    ("Sub.host.com", "sub.host.com", true),
    ("sub.host.com", "Sub.host.com", true),
    ("sub.host.com", "*.hoSt.com", true),
    ("*.host.com", "host.com", false),
    ("sub.sub.host.com", "*.host.com", false), // Wildcard should cover just one level
    ("com", "*", false), // Wildcard should have at least one dot
  )

  for (hostname, pattern, expected) <- testData do
    test(s"checkPattern: hostname=$hostname, pattern=$pattern, expected=$expected") {
      assertEquals(
        LibPQFactory.verifyHostName(hostname, pattern),
        expected,
        s"$hostname, pattern: $pattern"
      )

      assertEquals(
        PGjdbcHostnameVerifier.INSTANCE.verifyHostName(hostname, pattern),
        expected,
        s"$hostname, pattern: $pattern"
      )
    }
