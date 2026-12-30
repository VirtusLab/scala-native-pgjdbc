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
import java.lang.Short as JShort

/** Ported from pgjdbc's org/postgresql/jdbc/ShortObjectArraysTest.java. */
class ShortObjectArraysTests extends AbstractArraysTest[Array[JShort]](ShortObjectArraysTests.data, true, Oid.INT2_ARRAY)

object ShortObjectArraysTests:
  private def s(v: Int): JShort = JShort.valueOf(v.toShort)

  private val data: Array[Array[Array[JShort]]] = Array(
    Array(Array(s(1), s(2), s(3), s(4)), Array(s(5), s(6), s(7), s(8)), Array(s(9), s(10), s(11), s(12))),
    Array(Array(s(13), s(14), s(15), s(16)), Array[JShort](s(17), s(18), null, s(20)), Array(s(21), s(22), s(23), s(24)))
  )
