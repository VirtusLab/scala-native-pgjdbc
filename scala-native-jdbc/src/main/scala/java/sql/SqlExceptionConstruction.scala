/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

/** How an `SQLException` (or subclass) constructor behaves, as observed on JDK 21:
  *
  *   - whether it fixes the cause (`WithCause`: the JDK passes it to `Throwable`, even when null, so a later
  *     `initCause` throws `IllegalStateException`) or leaves it unset (`initCause` still works);
  *   - which trace it writes to `DriverManager.getLogWriter()`, when one is set. Each constructor shape writes its
  *     own: `(reason, SQLState)` prints the stack trace then `SQLException: SQLState(..)`, the vendor-code shapes
  *     print `SQLState(..) vendor code(..)` first, `(reason, SQLState, cause)` prints `SQLState(..)` after the trace,
  *     the others only the stack trace. Warnings write one line instead (`SQLWarning.trace`).
  *
  * Kept out of the `SQLException` companion so that no extra static members appear on the JDK class.
  */
private[sql] object SqlExceptionConstruction {
  final val Plain = 0
  final val StateAfter = 1
  final val VendorBefore = 2
  final val CauseStateAfter = 3
  final val TraceMask = 7

  /** The constructor fixes the cause (before the trace is written). */
  final val WithCause = 8

  /** `SQLClientInfoException`: the cause is set after the trace, with `initCause`. */
  final val LateCause = 16

  // SQLWarning constructor shapes (bits above the SQLException ones)
  final val WarningNone = 1 << 5
  final val WarningReason = 2 << 5
  final val WarningState = 3 << 5
  final val WarningVendor = 4 << 5
  final val WarningCause = 5 << 5
  final val WarningReasonCause = 6 << 5
  final val WarningMask = 7 << 5

  def messageOf(cause: Throwable): String = if (cause == null) null else cause.toString()

  // The trace uses the constructor's arguments, as the JDK does, and is built only when a log writer is set: the
  // constructor runs before the subclass is initialized, so virtual calls (getMessage of PSQLWarning) are not safe.
  def trace(e: SQLException, reason: String, sqlState: String, vendorCode: Int, construction: Int): Unit = {
    val log = DriverManager.getLogWriter()
    if (log != null) {
      val state = "SQLState(" + sqlState + ")"
      (construction & TraceMask) match {
        case VendorBefore =>
          DriverManager.println(state + " vendor code(" + vendorCode + ")")
          e.printStackTrace(log)
        case StateAfter =>
          e.printStackTrace(log)
          DriverManager.println("SQLException: " + state)
        case CauseStateAfter =>
          e.printStackTrace(log)
          DriverManager.println(state)
        case _ =>
          e.printStackTrace(log)
      }
    }
  }

  def traceWarning(reason: String, sqlState: String, vendorCode: Int, construction: Int): Unit = {
    if (DriverManager.getLogWriter() != null) {
      val r = "reason(" + reason + ")"
      val state = " SQLState(" + sqlState + ")"
      val vendor = " vendor code(" + vendorCode + ")"
      (construction & WarningMask) match {
        case WarningNone        => DriverManager.println("SQLWarning: ")
        case WarningReason      => DriverManager.println("SQLWarning: " + r)
        case WarningState       => DriverManager.println("SQLWarning: " + r + state)
        case WarningVendor      => DriverManager.println("SQLWarning: " + r + state + vendor)
        case WarningCause       => DriverManager.println("SQLWarning")
        case WarningReasonCause => DriverManager.println("SQLWarning : " + r)
        case _                  => ()
      }
    }
  }
}
