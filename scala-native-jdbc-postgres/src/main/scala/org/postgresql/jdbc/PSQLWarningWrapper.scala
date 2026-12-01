/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import java.sql.SQLWarning

/** Wrapper class for SQLWarnings that provides an optimisation to add new
  * warnings to the tail of the SQLWarning singly linked list, avoiding Θ(n)
  * insertion time of calling #setNextWarning on the head. By encapsulating this
  * into a single object it allows users (ie PgStatement) to atomically set and
  * clear the warning chain.
  */
private[jdbc] class PSQLWarningWrapper(warning: SQLWarning) {
  private val firstWarning: SQLWarning = warning
  private var lastWarning: SQLWarning = warning

  def addWarning(sqlWarning: SQLWarning): Unit = {
    lastWarning.setNextWarning(sqlWarning)
    lastWarning = sqlWarning
  }

  def getFirstWarning(): SQLWarning = firstWarning
}
