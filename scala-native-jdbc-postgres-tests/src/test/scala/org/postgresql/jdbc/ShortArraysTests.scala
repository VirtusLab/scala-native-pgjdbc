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

/** Ported from pgjdbc's org/postgresql/jdbc/ShortArraysTest.java. */
class ShortArraysTests extends AbstractArraysTest[Array[Short]](ShortArraysTests.data, true, Oid.INT2_ARRAY)

object ShortArraysTests:
  private val data: Array[Array[Array[Short]]] = Array(
    Array(Array[Short](1, 2, 3, 4), Array[Short](5, 6, 7, 8), Array[Short](9, 10, 11, 12)),
    Array(Array[Short](13, 14, 15, 16), Array[Short](17, 18, 19, 20), Array[Short](21, 22, 23, 24))
  )
