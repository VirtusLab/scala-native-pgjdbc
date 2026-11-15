package java.util.logging

/** Scala Native port of `java.util.logging.Filter`.
  *
  * A Filter can be used to provide fine grain control over what is logged,
  * beyond the control provided by log levels.
  */
@FunctionalInterface
trait Filter {

  /** Check if a given log record should be published. */
  def isLoggable(record: LogRecord): Boolean
}
