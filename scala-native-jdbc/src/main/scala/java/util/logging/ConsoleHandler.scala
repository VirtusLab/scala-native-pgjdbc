/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

/** Scala Native port of `java.util.logging.ConsoleHandler`.
  *
  * This Handler publishes log records to System.err. By default the
  * SimpleFormatter is used to generate brief summaries and the level is INFO,
  * unless overridden by the LogManager properties
  * `java.util.logging.ConsoleHandler.level` / `.filter` / `.formatter` /
  * `.encoding`.
  */
class ConsoleHandler
    extends StreamHandler(Level.INFO, new SimpleFormatter(), null) {
  // configure with specific defaults for ConsoleHandler
  setOutputStreamPrivileged(System.err)

  /** Publish a LogRecord, then flush. */
  override def publish(record: LogRecord): Unit = {
    super.publish(record)
    flush()
  }

  /** Override StreamHandler.close to do a flush but not to close the output
    * stream. That is, we do not close System.err.
    */
  override def close(): Unit = {
    flush()
  }
}
