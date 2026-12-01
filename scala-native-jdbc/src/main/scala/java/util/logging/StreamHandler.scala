/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

import java.io.{OutputStream, OutputStreamWriter, UnsupportedEncodingException, Writer}

/** Scala Native port of `java.util.logging.StreamHandler`.
  *
  * Stream based logging Handler. By default it uses level INFO, no Filter, a
  * SimpleFormatter and the default encoding, unless overridden by the
  * LogManager properties `<handler-class-name>.level`, `.filter`, `.formatter`
  * and `.encoding`.
  */
class StreamHandler private[logging] (
    defaultLevel: Level,
    defaultFormatter: Formatter,
    specifiedFormatter: Formatter
) extends Handler(defaultLevel, defaultFormatter, specifiedFormatter) {

  private var output: OutputStream = null
  private var doneHeader: Boolean = false
  @volatile private var writer: Writer = null

  /** Create a StreamHandler, with no current output stream. */
  def this() = this(Level.INFO, new SimpleFormatter(), null)

  /** Create a StreamHandler with a given Formatter and output stream. */
  def this(out: OutputStream, formatter: Formatter) = {
    this(Level.INFO, new SimpleFormatter(), formatter)
    setOutputStreamPrivileged(out)
  }

  /** Change the output stream.
    *
    * If there is a current output stream then the Formatter's tail string is
    * written and the stream is flushed and closed. Then the output stream is
    * replaced with the new output stream.
    *
    * @throws NullPointerException
    *   if out is null
    */
  protected def setOutputStream(out: OutputStream): Unit = synchronized {
    if (out == null) {
      throw new NullPointerException()
    }
    flushAndClose()
    output = out
    doneHeader = false
    val encoding = getEncoding()
    if (encoding == null) {
      writer = new OutputStreamWriter(output)
    } else {
      try {
        writer = new OutputStreamWriter(output, encoding)
      } catch {
        case ex: UnsupportedEncodingException =>
          // This shouldn't happen.  The setEncoding method
          // should have validated that the encoding is OK.
          throw new Error("Unexpected exception " + ex)
      }
    }
  }

  /** Set (or change) the character encoding used by this Handler. The
    * encoding should be set before any LogRecords are written to the Handler.
    */
  @throws[UnsupportedEncodingException]
  override def setEncoding(encoding: String): Unit = synchronized {
    super.setEncoding(encoding)
    if (output != null) {
      // Replace the current writer with a writer for the new encoding.
      flush()
      if (encoding == null) {
        writer = new OutputStreamWriter(output)
      } else {
        writer = new OutputStreamWriter(output, encoding)
      }
    }
  }

  /** Format and publish a LogRecord.
    *
    * The StreamHandler first checks if there is an OutputStream and if the
    * given LogRecord has at least the required log level. If not it silently
    * returns. If so, it calls any associated Filter to check if the record
    * should be published. If so, it calls its Formatter to format the record
    * and then writes the result to the current output stream.
    *
    * If this is the first LogRecord to be written to a given OutputStream, the
    * Formatter's "head" string is written to the stream before the LogRecord
    * is written.
    */
  override def publish(record: LogRecord): Unit = synchronized {
    if (!isLoggable(record)) {
      return
    }
    var msg: String = null
    try {
      msg = getFormatter().format(record)
    } catch {
      case ex: Exception =>
        // We don't want to throw an exception here, but we
        // report the exception to any registered ErrorManager.
        reportError(null, ex, ErrorManager.FORMAT_FAILURE)
        return
    }

    try {
      if (!doneHeader) {
        writer.write(getFormatter().getHead(this))
        doneHeader = true
      }
      writer.write(msg)
    } catch {
      case ex: Exception =>
        // We don't want to throw an exception here, but we
        // report the exception to any registered ErrorManager.
        reportError(null, ex, ErrorManager.WRITE_FAILURE)
    }
  }

  /** Check if this Handler would actually log a given LogRecord.
    *
    * This method checks if the LogRecord has an appropriate level and whether
    * it satisfies any Filter. It will also return false if no output stream
    * has been assigned yet or the LogRecord is null.
    */
  override def isLoggable(record: LogRecord): Boolean = {
    if (writer == null || record == null) {
      return false
    }
    super.isLoggable(record)
  }

  /** Flush any buffered messages. */
  override def flush(): Unit = synchronized {
    if (writer != null) {
      try {
        writer.flush()
      } catch {
        case ex: Exception =>
          // We don't want to throw an exception here, but we
          // report the exception to any registered ErrorManager.
          reportError(null, ex, ErrorManager.FLUSH_FAILURE)
      }
    }
  }

  private def flushAndClose(): Unit = synchronized {
    if (writer != null) {
      try {
        if (!doneHeader) {
          writer.write(getFormatter().getHead(this))
          doneHeader = true
        }
        writer.write(getFormatter().getTail(this))
        writer.flush()
        writer.close()
      } catch {
        case ex: Exception =>
          // We don't want to throw an exception here, but we
          // report the exception to any registered ErrorManager.
          reportError(null, ex, ErrorManager.CLOSE_FAILURE)
      }
      writer = null
      output = null
    }
  }

  /** Close the current output stream.
    *
    * The Formatter's "tail" string is written to the stream before it is
    * closed. In addition, if the Formatter's "head" string has not yet been
    * written to the stream, it will be written before the "tail" string.
    */
  override def close(): Unit = synchronized {
    flushAndClose()
  }

  // Package-private support for setting OutputStream (JDK: privileged
  // action; there is no SecurityManager on Scala Native).
  private[logging] final def setOutputStreamPrivileged(
      out: OutputStream
  ): Unit = {
    setOutputStream(out)
  }
}
