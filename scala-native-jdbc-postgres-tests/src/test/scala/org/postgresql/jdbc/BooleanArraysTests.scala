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

/** Ported from pgjdbc's org/postgresql/jdbc/BooleanArraysTest.java. */
class BooleanArraysTests extends AbstractArraysTest[Array[Boolean]](BooleanArraysTests.data, true, Oid.BOOL_ARRAY)

object BooleanArraysTests:
  private val data: Array[Array[Array[Boolean]]] = Array(
    Array(Array(true, false, false, true), Array(false, false, true, true), Array(true, true, false, false)),
    Array(Array(false, true, true, false), Array(true, false, true, false), Array(false, true, false, true))
  )
