/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import java.sql.ResultSet

/** Helper class that stores result info. This handles both the ResultSet and
  * no-ResultSet result cases with a single interface for inspecting and
  * stepping through them.
  */
class ResultWrapper private (
    rs: ResultSet | Null,
    updateCount: Long,
    insertOID: Long
) {

  private var next: ResultWrapper | Null = null

  def this(rs: ResultSet | Null) = this(rs, -1L, -1L)

  def this(updateCount: Long, insertOID: Long) =
    this(null, updateCount, insertOID)

  def getResultSet(): ResultSet | Null = rs

  def getUpdateCount(): Long = updateCount

  def getInsertOID(): Long = insertOID

  def getNext(): ResultWrapper | Null = next

  def append(newResult: ResultWrapper): Unit = {
    var tail: ResultWrapper = this
    while (tail.next != null) {
      tail = tail.next.nn
    }
    tail.next = newResult
  }
}
