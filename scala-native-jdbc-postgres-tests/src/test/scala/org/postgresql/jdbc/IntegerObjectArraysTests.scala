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

/** Ported from pgjdbc's org/postgresql/jdbc/IntegerObjectArraysTest.java. */
class IntegerObjectArraysTests extends AbstractArraysTest[Array[Integer]](IntegerObjectArraysTests.data, true, Oid.INT4_ARRAY)

object IntegerObjectArraysTests:
  private val data: Array[Array[Array[Integer]]] = Array(
    Array(Array[Integer](1, 2, 3, 4), Array[Integer](5, null, 7, 8), Array[Integer](9, 10, 11, 12)),
    Array(Array[Integer](13, 14, 15, 16), Array[Integer](17, 18, 19, 20), Array[Integer](21, 22, 23, 24))
  )
