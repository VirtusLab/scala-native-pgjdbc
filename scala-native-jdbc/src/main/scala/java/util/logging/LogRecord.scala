package java.util.logging

/** Minimal no-op shadow of `java.util.logging.LogRecord` for Scala Native.
  * Real logging is not wired up; this stub exists so code that constructs
  * LogRecords links and runs.
  */
class LogRecord(private var level: Level, private var message: String) {
  private var loggerName: String = null
  private var thrown: Throwable = null
  private var parameters: scala.Array[AnyRef] = null

  def getLevel(): Level = level
  def setLevel(l: Level): Unit = level = l

  def getMessage(): String = message
  def setMessage(msg: String): Unit = message = msg

  def getLoggerName(): String = loggerName
  def setLoggerName(name: String): Unit = loggerName = name

  def getThrown(): Throwable = thrown
  def setThrown(t: Throwable): Unit = thrown = t

  def getParameters(): scala.Array[AnyRef] = parameters
  def setParameters(p: scala.Array[AnyRef]): Unit = parameters = p
}
