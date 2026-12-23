/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

private[core] class CallableQueryKey(sql: String) extends BaseQueryKey(sql, true, true) {

  override def toString: String =
    s"CallableQueryKey{sql='${this.sql}', isParameterized=${this.isParameterized}, escapeProcessing=${this.escapeProcessing}}"

  override def hashCode(): Int = super.hashCode() * 31

  override def equals(o: Any): Boolean = super.equals(o)
}
