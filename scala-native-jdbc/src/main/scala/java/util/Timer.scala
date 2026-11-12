package java.util

/** Minimal no-op shadow of `java.util.Timer` for Scala Native.
  *
  * Scala Native 0.5.8's javalib does not provide `java.util.Timer`. The
  * pgjdbc codebase uses it for query-timeout cancellation via
  * `SharedTimer`/`StatementCancelTimerTask`. This shadow links those call
  * sites but NEVER actually runs scheduled tasks — query timeouts are
  * effectively disabled on Scala Native until a real timer is wired up.
  */
class Timer(name: String, isDaemon: Boolean) {
  def this() = this("Timer", false)
  def this(isDaemon: Boolean) = this("Timer", isDaemon)
  def this(name: String) = this(name, false)

  private var cancelled: Boolean = false

  def schedule(task: TimerTask, delay: Long): Unit = ()
  def schedule(task: TimerTask, delay: Long, period: Long): Unit = ()
  def schedule(task: TimerTask, firstTime: Date, period: Long): Unit = ()
  def schedule(task: TimerTask, firstTime: Date): Unit = ()

  def scheduleAtFixedRate(
      task: TimerTask,
      delay: Long,
      period: Long
  ): Unit = ()
  def scheduleAtFixedRate(
      task: TimerTask,
      firstTime: Date,
      period: Long
  ): Unit = ()

  def cancel(): Unit = cancelled = true

  def purge(): Int = 0
}
