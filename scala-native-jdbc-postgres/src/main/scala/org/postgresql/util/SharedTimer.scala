/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.postgresql.jdbc.ResourceLock

import java.util.Timer
import java.util.concurrent.atomic.AtomicInteger
import java.util.logging.{Level, Logger}

class SharedTimer {
  private val lock = new ResourceLock()
  private val refCount = new AtomicInteger(0)
  @volatile private var timer: Timer | Null = null
  private var timerCleanup: LazyCleaner.Cleanable[RuntimeException] | Null =
    null

  def getRefCount(): Int = refCount.get()

  def getTimer(): Timer = {
    val ignore = lock.obtain()
    try {
      var t = timer
      if (t == null) {
        val index = SharedTimer.timerCount.incrementAndGet()
        // Scala Native: there is a single class loader and Thread.setContextClassLoader does nothing, so
        // pgjdbc's save / set(null) / restore around the timer creation (which keeps the timer thread from
        // leaking the caller's class loader) is omitted.
        t = new Timer("PostgreSQL-JDBC-SharedTimer-" + index, true)
        timer = t
        timerCleanup = LazyCleanerImpl
          .getInstance()
          .register(
            refCount,
            new SharedTimer.TimerCleanup(t)
          )
      }
      refCount.incrementAndGet()
      t
    } finally {
      ignore.close()
    }
  }

  def releaseTimer(): Unit = {
    val ignore = lock.obtain()
    try {
      val count = refCount.decrementAndGet()
      if (count > 0) {
        SharedTimer.LOGGER.log(
          Level.FINEST,
          "Outstanding references still exist so not closing shared Timer"
        )
      } else if (count == 0) {
        SharedTimer.LOGGER.log(
          Level.FINEST,
          "No outstanding references to shared Timer, will cancel and close it"
        )
        val tc = timerCleanup
        if (tc != null) {
          tc.clean()
          timer = null
          timerCleanup = null
        }
      } else {
        SharedTimer.LOGGER.log(
          Level.WARNING,
          "releaseTimer() called too many times; there is probably a bug in the calling code"
        )
        refCount.set(0)
      }
    } finally {
      ignore.close()
    }
  }
}

object SharedTimer {
  private val timerCount = new AtomicInteger(0)
  private val LOGGER = Logger.getLogger(classOf[SharedTimer].getName)

  private class TimerCleanup(timer: Timer)
      extends LazyCleaner.CleaningAction[RuntimeException] {
    override def onClean(leak: Boolean): Unit = timer.cancel()
  }
}
