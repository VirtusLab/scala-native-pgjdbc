/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

import java.io.UnsupportedEncodingException
import java.nio.charset.Charset

/** Scala Native port of `java.util.logging.Handler`.
  *
  * A Handler object takes log messages from a Logger and exports them. A
  * Handler is created with level ALL, no filter, no formatter and a default
  * ErrorManager.
  */
abstract class Handler protected () {
  @volatile private var filter: Filter = null
  @volatile private var formatter: Formatter = null
  @volatile private var logLevel: Level = Level.ALL
  @volatile private var errorManager: ErrorManager = new ErrorManager()
  @volatile private var encoding: String = null

  /** Package-private constructor for chaining from subclass constructors that
    * wish to configure the handler with specific default and/or specified
    * values (JDK: `Handler(Level, Formatter, Formatter)`).
    */
  private[logging] def this(
      defaultLevel: Level,
      defaultFormatter: Formatter,
      specifiedFormatter: Formatter
  ) = {
    this()
    val manager = LogManager.getLogManager()
    val cname = getClass().getName()
    val level = manager.getLevelProperty(cname + ".level", defaultLevel)
    val filter = manager.getFilterProperty(cname + ".filter", null)
    val formatter =
      if (specifiedFormatter != null) specifiedFormatter
      else manager.getFormatterProperty(cname + ".formatter", defaultFormatter)
    val encoding = manager.getStringProperty(cname + ".encoding", null)
    setLevel(level)
    setFilter(filter)
    setFormatter(formatter)
    try {
      setEncoding(encoding)
    } catch {
      case _: Exception =>
        try {
          setEncoding(null)
        } catch {
          case _: Exception =>
          // doing a setEncoding with null should always work.
          // assert false;
        }
    }
  }

  /** Publish a LogRecord. */
  def publish(record: LogRecord): Unit

  /** Flush any buffered output. */
  def flush(): Unit

  /** Close the Handler and free all associated resources. */
  @throws[SecurityException]
  def close(): Unit

  /** Set a Formatter.
    * @throws NullPointerException
    *   if newFormatter is null
    */
  def setFormatter(newFormatter: Formatter): Unit = synchronized {
    formatter = java.util.Objects.requireNonNull(newFormatter)
  }

  /** Return the Formatter for this Handler (may be null). */
  def getFormatter(): Formatter = formatter

  /** Set the character encoding used by this Handler. A null value means the
    * default platform encoding.
    *
    * @throws UnsupportedEncodingException
    *   if the named encoding is not supported
    */
  @throws[UnsupportedEncodingException]
  def setEncoding(encoding: String): Unit = synchronized {
    if (encoding != null) {
      try {
        if (!Charset.isSupported(encoding)) {
          throw new UnsupportedEncodingException(encoding)
        }
      } catch {
        case _: java.nio.charset.IllegalCharsetNameException =>
          throw new UnsupportedEncodingException(encoding)
      }
    }
    this.encoding = encoding
  }

  /** Return the character encoding for this Handler (may be null). */
  def getEncoding(): String = encoding

  /** Set a Filter to control output on this Handler (may be null). */
  def setFilter(newFilter: Filter): Unit = synchronized {
    filter = newFilter
  }

  /** Get the current Filter for this Handler (may be null). */
  def getFilter(): Filter = filter

  /** Define an ErrorManager for this Handler.
    * @throws NullPointerException
    *   if em is null
    */
  def setErrorManager(em: ErrorManager): Unit = synchronized {
    if (em == null) {
      throw new NullPointerException()
    }
    errorManager = em
  }

  /** Retrieves the ErrorManager for this Handler. */
  def getErrorManager(): ErrorManager = errorManager

  /** Protected convenience method to report an error to this Handler's
    * ErrorManager.
    */
  protected def reportError(msg: String, ex: Exception, code: Int): Unit = {
    try {
      errorManager.error(msg, ex, code)
    } catch {
      case ex2: Exception =>
        System.err.println("Handler.reportError caught:")
        ex2.printStackTrace()
    }
  }

  /** Set the log level specifying which message levels will be logged by this
    * Handler.
    * @throws NullPointerException
    *   if newLevel is null
    */
  def setLevel(newLevel: Level): Unit = synchronized {
    if (newLevel == null) {
      throw new NullPointerException()
    }
    logLevel = newLevel
  }

  /** Get the log level specifying which messages will be logged by this
    * Handler.
    */
  def getLevel(): Level = logLevel

  /** Check if this Handler would actually log a given LogRecord: checks the
    * level and the Filter.
    */
  def isLoggable(record: LogRecord): Boolean = {
    val levelValue = getLevel().intValue()
    if (record == null) return false
    if (
      record.getLevel().intValue() < levelValue ||
      levelValue == Handler.offValue
    ) {
      return false
    }
    val filter = getFilter()
    if (filter == null) {
      return true
    }
    filter.isLoggable(record)
  }
}

private object Handler {
  private val offValue = Level.OFF.intValue()
}
