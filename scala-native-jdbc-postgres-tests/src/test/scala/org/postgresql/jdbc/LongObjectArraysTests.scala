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
import java.lang.Long as JLong

/** Ported from pgjdbc's org/postgresql/jdbc/LongObjectArraysTest.java. */
class LongObjectArraysTests extends AbstractArraysTest[Array[JLong]](LongObjectArraysTests.data, true, Oid.INT8_ARRAY)

object LongObjectArraysTests:
  private val data: Array[Array[Array[JLong]]] = Array(
    Array(Array[JLong](1L, 2L, null, 4L), Array[JLong](5L, 6L, 7L, 8L), Array[JLong](9L, 10L, 11L, 12L)),
    Array(Array[JLong](13L, 14L, 15L, 16L), Array[JLong](17L, 18L, 19L, 20L), Array[JLong](21L, 22L, 23L, 24L))
  )
