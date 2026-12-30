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
import java.math.BigDecimal
import java.math.BigDecimal.valueOf

/** Ported from pgjdbc's org/postgresql/jdbc/BigDecimalObjectArraysTest.java. */
class BigDecimalObjectArraysTests extends AbstractArraysTest[Array[BigDecimal]](BigDecimalObjectArraysTests.data, false, Oid.NUMERIC_ARRAY)

object BigDecimalObjectArraysTests:
  private val data: Array[Array[Array[BigDecimal]]] = Array(
    Array(
      Array(valueOf(1.3), valueOf(2.4), valueOf(3.1), valueOf(4.2)),
      Array(valueOf(5d), valueOf(6d), valueOf(7d), valueOf(8d)),
      Array(valueOf(9d), valueOf(10d), valueOf(11d), valueOf(12d))
    ),
    Array(
      Array(valueOf(13d), valueOf(14d), valueOf(15d), valueOf(16d)),
      Array(valueOf(17d), valueOf(18d), valueOf(19d), null),
      Array(valueOf(21d), valueOf(22d), valueOf(23d), valueOf(24d))
    )
  )
