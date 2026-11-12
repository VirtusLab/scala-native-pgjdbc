package java.util.logging

class Logger private (private val name: String) {
  private var level: Level = null
  private var parent: Logger = null

  def getName(): String = name

  def getLevel(): Level = level
  def setLevel(newLevel: Level): Unit = level = newLevel

  def getParent(): Logger = parent
  def setParent(p: Logger): Unit = parent = p

  def isLoggable(level: Level): Boolean = {
    val effectiveLevel = if (this.level != null) this.level else Level.INFO
    level.intValue() >= effectiveLevel.intValue()
  }

  def log(level: Level, msg: String): Unit = ()
  def log(level: Level, msg: String, param1: AnyRef): Unit = ()
  def log(level: Level, msg: String, params: scala.Array[AnyRef]): Unit = ()
  def log(level: Level, msg: String, thrown: Throwable): Unit = ()
  def log(record: LogRecord): Unit = ()

  def severe(msg: String): Unit = ()
  def warning(msg: String): Unit = ()
  def info(msg: String): Unit = ()
  def config(msg: String): Unit = ()
  def fine(msg: String): Unit = ()
  def finer(msg: String): Unit = ()
  def finest(msg: String): Unit = ()
}

object Logger {
  private val loggers =
    new java.util.concurrent.ConcurrentHashMap[String, Logger]()

  def getLogger(name: String): Logger = {
    loggers.computeIfAbsent(name, n => new Logger(n))
  }

  def getLogger(name: String, resourceBundleName: String): Logger = getLogger(
    name
  )
}
