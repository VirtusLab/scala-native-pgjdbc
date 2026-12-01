/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.Oid

/** Ported from pgjdbc's org/postgresql/jdbc/StringArraysTest.java. */
class StringArraysTests extends AbstractArraysTest[Array[String]](StringArraysTests.data, true, Oid.VARCHAR_ARRAY)

object StringArraysTests:
  private val data: Array[Array[Array[String]]] = Array(
    Array(
      Array("some", "String", "haVE some π", "another"), // unicode escape for pi character
      Array(null, "6L", "7L", "8L"),
      Array("asdf", " asdf ", "11L", null)
    ),
    Array(Array("13L", null, "asasde4wtq", "16L"), Array("17L", "", "19L", "20L"), Array("21L", "22L", "23L", "24L"))
  )
