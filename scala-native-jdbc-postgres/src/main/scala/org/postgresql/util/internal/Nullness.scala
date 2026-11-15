/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
