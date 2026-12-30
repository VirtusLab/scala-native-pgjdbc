/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

import java.time.Instant
import java.util.ResourceBundle
import java.util.concurrent.atomic.AtomicLong

/** Scala Native port of `java.util.logging.LogRecord`.
  *
  * LogRecord objects are used to pass logging requests between the logging
  * framework and individual log Handlers.
  *
  * When a LogRecord is passed into the logging framework it logically belongs
  * to the framework and should no longer be used or updated by the client
  * application.
  *
  * Note that if the client application has not specified an explicit source
  * method name and source class name, then the LogRecord class will infer them
  * automatically when they are first accessed (by walking the current stack).
  */
@SerialVersionUID(5372048053134512534L)
class LogRecord(level0: Level, msg: String) extends java.io.Serializable {

  private var level: Level = java.util.Objects.requireNonNull(level0)
  private var sequenceNumber: Long =
    LogRecord.globalSequenceNumber.getAndIncrement()
  private var sourceClassName: String = null
  private var sourceMethodName: String = null
  private var message: String = msg
  @volatile private var threadID: Int = 0
  private var longThreadID: Long = 0L
  private var parameters: scala.Array[AnyRef] = null
  private var thrown: Throwable = null
  private var loggerName: String = null
  private var resourceBundleName: String = null
  private var instant: Instant = Instant.now()
  @transient private var needToInferCaller: Boolean = true
  @transient private var resourceBundle: ResourceBundle = null

  locally {
    // Assign a thread ID.
    val id = Thread.currentThread().getId()
    longThreadID = id
    threadID = LogRecord.shortThreadID(id)
  }

  /** Get the source Logger's name (may be null). */
  def getLoggerName(): String = loggerName

  /** Set the source Logger's name. */
  def setLoggerName(name: String): Unit = loggerName = name

  /** Get the localization resource bundle (may be null). */
  def getResourceBundle(): ResourceBundle = resourceBundle

  /** Set the localization resource bundle. */
  def setResourceBundle(bundle: ResourceBundle): Unit = resourceBundle = bundle

  /** Get the localization resource bundle name (may be null). */
  def getResourceBundleName(): String = resourceBundleName

  /** Set the localization resource bundle name. */
  def setResourceBundleName(name: String): Unit = resourceBundleName = name

  /** Get the logging message level, for example Level.SEVERE. */
  def getLevel(): Level = level

  /** Set the logging message level, for example Level.SEVERE.
    * @throws NullPointerException
    *   if level is null
    */
  def setLevel(level: Level): Unit = {
    if (level == null) {
      throw new NullPointerException()
    }
    this.level = level
  }

  /** Get the sequence number. */
  def getSequenceNumber(): Long = sequenceNumber

  /** Set the sequence number. */
  def setSequenceNumber(seq: Long): Unit = sequenceNumber = seq

  /** Get the name of the class that (allegedly) issued the logging request.
    * May be null.
    */
  def getSourceClassName(): String = {
    if (needToInferCaller) {
      inferCaller()
    }
    sourceClassName
  }

  /** Set the name of the class that (allegedly) issued the logging request. */
  def setSourceClassName(sourceClassName: String): Unit = {
    this.sourceClassName = sourceClassName
    needToInferCaller = false
  }

  /** Get the name of the method that (allegedly) issued the logging request.
    * May be null.
    */
  def getSourceMethodName(): String = {
    if (needToInferCaller) {
      inferCaller()
    }
    sourceMethodName
  }

  /** Set the name of the method that (allegedly) issued the logging request.
    */
  def setSourceMethodName(sourceMethodName: String): Unit = {
    this.sourceMethodName = sourceMethodName
    needToInferCaller = false
  }

  /** Get the "raw" log message, before localization or formatting. May be
    * null.
    */
  def getMessage(): String = message

  /** Set the "raw" log message, before localization or formatting. */
  def setMessage(message: String): Unit = this.message = message

  /** Get the parameters to the log message. May be null. */
  def getParameters(): scala.Array[AnyRef] = parameters

  /** Set the parameters to the log message. */
  def setParameters(parameters: scala.Array[AnyRef]): Unit =
    this.parameters = parameters

  /** Get an identifier for the thread where the message originated. */
  @deprecated("Use getLongThreadID()", "16")
  def getThreadID(): Int = threadID

  /** Set an identifier for the thread where the message originated. */
  @deprecated("Use setLongThreadID(long)", "16")
  def setThreadID(threadID: Int): Unit = {
    this.threadID = threadID
    this.longThreadID = threadID.toLong
  }

  /** Get a thread identifier for the thread where message originated. */
  def getLongThreadID(): Long = longThreadID

  /** Set an identifier for the thread where the message originated. */
  def setLongThreadID(longThreadID: Long): LogRecord = {
    this.threadID = LogRecord.shortThreadID(longThreadID)
    this.longThreadID = longThreadID
    this
  }

  /** Get truncated event time in milliseconds since 1970. */
  @deprecated("Use getInstant()", "9")
  def getMillis(): Long = instant.toEpochMilli()

  /** Set event time. */
  @deprecated("Use setInstant(Instant)", "9")
  def setMillis(millis: Long): Unit = {
    this.instant = Instant.ofEpochMilli(millis)
  }

  /** Gets the instant that the event occurred. */
  def getInstant(): Instant = instant

  /** Sets the instant that the event occurred.
    * @throws NullPointerException
    *   if instant is null
    * @throws ArithmeticException
    *   if numeric overflow would occur while calling instant.toEpochMilli()
    */
  def setInstant(instant: Instant): Unit = {
    instant.toEpochMilli()
    this.instant = instant
  }

  /** Get any throwable associated with the log record. May be null. */
  def getThrown(): Throwable = thrown

  /** Set a throwable associated with the log event. */
  def setThrown(thrown: Throwable): Unit = this.thrown = thrown

  // Private method to infer the caller's class and method names.
  //
  // JDK: walks the stack with StackWalker, skipping frames until the first
  // logging-framework frame, then returns the first frame after the logging
  // frames that is not a logger or reflection frame. Here the stack is
  // obtained from a Throwable, which Scala Native fills by unwinding.
  private def inferCaller(): Unit = {
    needToInferCaller = false
    try {
      val frames = new Throwable().getStackTrace()
      var lookingForLogger = true
      var i = 0
      var done = false
      while (!done && i < frames.length) {
        val frame = frames(i)
        val cname = frame.getClassName()
        val isLoggerImpl = LogRecord.isLoggerImplFrame(cname)
        if (lookingForLogger) {
          // Skip all frames until we have found the first logger frame.
          if (isLoggerImpl) {
            lookingForLogger = false
          }
        } else {
          if (!isLoggerImpl && !LogRecord.isFilteredFrame(cname)) {
            // We've found the relevant frame.
            setSourceClassName(cname)
            setSourceMethodName(frame.getMethodName())
            done = true
          }
        }
        i += 1
      }
    } catch {
      case _: Throwable =>
      // We haven't found a suitable frame, so just punt. This is
      // OK as we are only committed to making a "best effort" here.
    }
  }
}

object LogRecord {
  private val globalSequenceNumber = new AtomicLong(0)

  // JDK: thread ids that fit in an int are used as is; others are mapped to a
  // negative value so they cannot collide with the non-negative ids.
  private def shortThreadID(tid: Long): Int = {
    if (tid >= 0 && tid <= Int.MaxValue) tid.toInt
    else {
      val h = java.lang.Long.hashCode(tid)
      if (h < 0) h else -(h + 1)
    }
  }

  private def isLoggerImplFrame(cname: String): Boolean =
    cname != null && (
      cname.startsWith("java.util.logging.") ||
        cname.startsWith("sun.util.logging.")
    )

  private def isFilteredFrame(cname: String): Boolean =
    cname == null ||
      cname.startsWith("java.lang.reflect.") ||
      cname.startsWith("jdk.internal.reflect.") ||
      cname.startsWith("sun.reflect.") ||
      cname.startsWith("scala.scalanative.")
}
