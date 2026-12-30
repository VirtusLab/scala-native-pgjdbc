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

/** Ported from pgjdbc's org/postgresql/jdbc/IntArraysTest.java. */
class IntArraysTests extends AbstractArraysTest[Array[Int]](IntArraysTests.data, true, Oid.INT4_ARRAY)

object IntArraysTests:
  private val data: Array[Array[Array[Int]]] = Array(
    Array(Array(1, 2, 3, 4), Array(5, 6, 7, 8), Array(9, 10, 11, 12)),
    Array(Array(13, 14, 15, 16), Array(17, 18, 19, 20), Array(21, 22, 23, 24))
  )
