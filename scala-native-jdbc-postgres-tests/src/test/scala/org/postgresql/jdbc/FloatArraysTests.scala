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

/** Ported from pgjdbc's org/postgresql/jdbc/FloatArraysTest.java. */
class FloatArraysTests extends AbstractArraysTest[Array[Float]](FloatArraysTests.data, true, Oid.FLOAT4_ARRAY)

object FloatArraysTests:
  private val data: Array[Array[Array[Float]]] = Array(
    Array(Array[Float](1.2f, 2.3f, 3.7f, 4.9f), Array[Float](5, 6, 7, 8), Array[Float](9, 10, 11, 12)),
    Array(Array[Float](13, 14, 15, 16), Array[Float](17, 18, 19, 20), Array[Float](21, 22, 23, 24))
  )
