/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util.internal

object Nullness {
  def castNonNull[T](ref: T): T = {
    // Java assert (disabled by default, no -ea), not executed:
    // assert(ref != null, "Misuse of castNonNull: called with a null argument")
    ref
  }

  def castNonNull[T](ref: T, message: String): T = {
    // Java assert (disabled by default, no -ea), not executed:
    // assert(
    // ref != null,
    // s"Misuse of castNonNull: called with a null argument $message"
    // )
    ref
  }
}
