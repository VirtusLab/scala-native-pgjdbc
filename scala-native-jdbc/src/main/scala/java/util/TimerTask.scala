/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util

/** A task that can be scheduled for one-time or repeated execution by a
  * [[Timer]].
  *
  * Scala Native's javalib does not provide `java.util.Timer`/`TimerTask`
  * (checked up to 0.5.12). This shadow follows the JDK class: the same state
  * machine (virgin, scheduled, executed, cancelled) guarded by a per-task lock,
  * and the same `cancel` and `scheduledExecutionTime` results.
  */
abstract class TimerTask protected () extends Runnable {

  /** Guards the fields below, as in the JDK. */
  private[util] final val lock: AnyRef = new Object()

  /** The state of this task, one of the constants in the companion. */
  private[util] var state: Int = TimerTask.VIRGIN

  /** Next execution time for this task, in `System.currentTimeMillis` format.
    * For repeating tasks it is updated prior to each execution.
    */
  private[util] var nextExecutionTime: Long = 0L

  /** Period in milliseconds for repeating tasks. Positive for fixed-rate,
    * negative for fixed-delay, 0 for a non-repeating task.
    */
  private[util] var period: Long = 0L

  /** The action to be performed by this timer task. */
  def run(): Unit

  /** Cancels this timer task. Returns true if this prevented one or more
    * scheduled executions from taking place.
    */
  def cancel(): Boolean = lock.synchronized {
    val result = state == TimerTask.SCHEDULED
    state = TimerTask.CANCELLED
    result
  }

  /** Returns the scheduled execution time of the most recent actual execution
    * of this task.
    */
  def scheduledExecutionTime(): Long = lock.synchronized {
    if (period < 0) nextExecutionTime + period
    else nextExecutionTime - period
  }
}

private[util] object TimerTask {

  /** This task has not yet been scheduled. */
  final val VIRGIN = 0

  /** This task is scheduled for execution. If it is a non-repeating task, it
    * has not yet been executed.
    */
  final val SCHEDULED = 1

  /** This non-repeating task has already executed (or is currently executing)
    * and has not been cancelled.
    */
  final val EXECUTED = 2

  /** This task has been cancelled (with a call to TimerTask.cancel). */
  final val CANCELLED = 3
}
