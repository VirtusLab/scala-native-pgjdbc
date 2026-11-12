/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import LazyCleaner.*

trait LazyCleaner {
  def register[T <: Throwable](
      obj: AnyRef,
      action: CleaningAction[T]
  ): Cleanable[T]
}

object LazyCleaner {

  trait Cleanable[T <: Throwable] {
    @throws[T]
    def clean(): Unit
  }

  trait CleaningAction[T <: Throwable] {
    @throws[T]
    def onClean(leak: Boolean): Unit
  }
}
