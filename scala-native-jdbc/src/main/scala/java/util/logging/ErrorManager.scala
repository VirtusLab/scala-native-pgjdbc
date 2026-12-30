/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

/** Scala Native port of `java.util.logging.ErrorManager`.
  *
  * ErrorManager objects can be attached to Handlers to process any error that
  * occurs on a Handler during Logging. The default behavior reports only the
  * first failure, to System.err.
  */
class ErrorManager {
  private var reported = false

  /** The error method is called when a Handler failure occurs.
    *
    * This method may be overridden in subclasses. The default behavior in this
    * base class is that the first call is reported to System.err, and
    * subsequent calls are ignored.
    */
  def error(msg: String, ex: Exception, code: Int): Unit = synchronized {
    if (!reported) {
      reported = true
      var text = "java.util.logging.ErrorManager: " + code
      if (msg != null) {
        text = text + ": " + msg
      }
      System.err.println(text)
      if (ex != null) {
        ex.printStackTrace()
      }
    }
  }
}

object ErrorManager {

  /** GENERIC_FAILURE is used for failure that don't fit into one of the other
    * categories.
    */
  final val GENERIC_FAILURE = 0

  /** WRITE_FAILURE is used when a write to an output stream fails. */
  final val WRITE_FAILURE = 1

  /** FLUSH_FAILURE is used when a flush to an output stream fails. */
  final val FLUSH_FAILURE = 2

  /** CLOSE_FAILURE is used when a close of an output stream fails. */
  final val CLOSE_FAILURE = 3

  /** OPEN_FAILURE is used when an open of an output stream fails. */
  final val OPEN_FAILURE = 4

  /** FORMAT_FAILURE is used when formatting fails for any reason. */
  final val FORMAT_FAILURE = 5
}
