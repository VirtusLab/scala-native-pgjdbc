package java.util

/** Minimal no-op shadow of `java.util.TimerTask` for Scala Native.
  *
  * The real class participates in background scheduling via `java.util.Timer`.
  * Scala Native 0.5.8's javalib does not provide either type, so this shadow
  * exists purely so that code referencing TimerTask links. It never runs.
  */
abstract class TimerTask protected () extends Runnable {
  // State visible to the companion Timer stub; both are no-ops, so these
  // fields are only here to keep the JVM-style API shape intact.
  private[util] var cancelled: Boolean = false
  private[util] var scheduled: Long = 0L

  def run(): Unit

  def cancel(): Boolean = {
    val wasScheduled = !cancelled
    cancelled = true
    wasScheduled
  }

  def scheduledExecutionTime(): Long = scheduled
}
