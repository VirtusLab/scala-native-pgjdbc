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
import java.lang.Double as JDouble

/** Ported from pgjdbc's org/postgresql/jdbc/DoubleObjectArraysTest.java. */
class DoubleObjectArraysTests extends AbstractArraysTest[Array[JDouble]](DoubleObjectArraysTests.data, true, Oid.FLOAT8_ARRAY)

object DoubleObjectArraysTests:
  private val data: Array[Array[Array[JDouble]]] = Array(
    Array(Array[JDouble](1.3, 2.4, 3.1, 4.2), Array[JDouble](5d, 6d, 7d, 8d), Array[JDouble](9d, 10d, 11d, 12d)),
    Array(Array[JDouble](13d, 14d, 15d, 16d), Array[JDouble](17d, 18d, 19d, null), Array[JDouble](21d, 22d, 23d, 24d))
  )
