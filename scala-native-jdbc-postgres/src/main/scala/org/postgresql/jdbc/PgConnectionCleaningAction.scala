/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.Driver
import org.postgresql.util.{GT, LazyCleaner}

import java.io.{Closeable, IOException}
import java.util.Timer
import java.util.logging.{Level, Logger}

/** This class segregates the minimal resources required for proper cleanup in
  * case the connection has not been closed by the user code.
  *
  * For now, it has two actions:
  *   - Print stacktrace when the connection has been created, so users can
  *     identify the leak
  *   - Release shared timer registration
  */
private[jdbc] class PgConnectionCleaningAction private[jdbc] (
    private val lock: ResourceLock,
    private var openStackTrace: Throwable | Null,
    private val queryExecutorCloseAction: Closeable
) extends LazyCleaner.CleaningAction[IOException] {
  import PgConnectionCleaningAction.LOGGER

  /** Timer for scheduling TimerTasks for the connection. Only instantiated if a
    * task is actually scheduled. Access should be guarded with [[lock]]
    */
  private var cancelTimer: Timer | Null = null

  def getTimer(): Timer = {
    val ignore = lock.obtain()
    try {
      var cancelTimer = this.cancelTimer
      if (cancelTimer == null) {
        cancelTimer = Driver.getSharedTimer().getTimer()
        this.cancelTimer = cancelTimer
      }
      cancelTimer.nn
    } finally {
      ignore.close()
    }
  }

  def releaseTimer(): Unit = {
    val ignore = lock.obtain()
    try {
      if (cancelTimer != null) {
        cancelTimer = null
        Driver.getSharedTimer().releaseTimer()
      }
    } finally {
      ignore.close()
    }
  }

  def purgeTimerTasks(): Unit = {
    val ignore = lock.obtain()
    try {
      val timer = cancelTimer
      if (timer != null) {
        timer.nn.purge()
      }
    } finally {
      ignore.close()
    }
  }

  @throws[IOException]
  override def onClean(leak: Boolean): Unit = {
    if (leak && openStackTrace != null) {
      LOGGER.log(
        Level.WARNING,
        GT.tr("Leak detected: Connection.close() was not called"),
        openStackTrace
      )
    }
    openStackTrace = null
    releaseTimer()
    queryExecutorCloseAction.close()
  }
}

private[jdbc] object PgConnectionCleaningAction {
  private val LOGGER: Logger = Logger.getLogger(classOf[PgConnection].getName)
}
