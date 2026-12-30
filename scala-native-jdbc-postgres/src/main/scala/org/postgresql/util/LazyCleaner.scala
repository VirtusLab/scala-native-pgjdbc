/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

trait LazyCleaner {

  /** Registers an object for cleanup when it becomes phantom reachable.
    *
    * @param obj
    *   the object to monitor for cleanup (should not be the same as action)
    * @param action
    *   the action to perform when the object becomes unreachable
    * @tparam T
    *   the type of exception that can be thrown during cleanup
    * @return
    *   a Cleanable that can be used to manually trigger cleanup
    */
  def register[T <: Throwable](
      obj: AnyRef,
      action: LazyCleaner.CleaningAction[T]
  ): LazyCleaner.Cleanable[T]
}

object LazyCleaner {

  /** Cleanable interface for objects that can be manually cleaned.
    *
    * @tparam T
    *   the type of exception that can be thrown during cleanup
    */
  trait Cleanable[T <: Throwable] {
    @throws[T]
    def clean(): Unit
  }

  /** CleaningAction interface for cleanup actions that are notified whether
    * cleanup occurred due to a leak (automatic) or manual cleanup.
    *
    * @tparam T
    *   the type of exception that can be thrown during cleanup
    */
  trait CleaningAction[T <: Throwable] {
    @throws[T]
    def onClean(leak: Boolean): Unit
  }
}
