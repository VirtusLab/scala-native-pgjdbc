/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import java.util.TimerTask

/** Timer task that sends `statement.cancel()` signal to support
  * [[java.sql.Statement.setQueryTimeout]].
  *
  * We explicitly nullify the reference to the statement to help GC since
  * `java.util.TimerThread` might keep a reference to the latest executed task in
  * its local variable.
  */
private[jdbc] class StatementCancelTimerTask(private var statement: PgStatement | Null)
    extends TimerTask {

  override def cancel(): Boolean = {
    val result = super.cancel()
    statement = null
    result
  }

  override def run(): Unit = {
    val s = this.statement
    if (s != null) {
      try s.nn.cancelIfStillNeeded(this)
      catch {
        case _: Throwable =>
        // java.util.Timer cancels if a task throws an exception — swallow.
      }
    }
    this.statement = null
  }
}
