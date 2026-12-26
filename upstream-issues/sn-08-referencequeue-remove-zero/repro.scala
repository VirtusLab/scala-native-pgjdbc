// ReferenceQueue.remove(timeout) can block forever (remaining == 0 -> wait(0))
// Status (2026-12-20): FIXED in Scala Native 0.5.13 by #5366 (scala-native#5334); the text below describes 0.5.12.
// Upstream: Scala Native javalib 0.5.12 (java/lang/ref/ReferenceQueue.scala, private remove:
//   `val remaining = deadline - now(); if (remaining < 0) return null; wait(remaining)`)
// Expected (JDK): remove(t) on an empty queue returns null after about t ms.
// Actual (Native): wait(remaining) wakes up just after the deadline, usually still within the
//   deadline millisecond, so remaining == 0 and the loop calls wait(0), which waits forever.
//   Not a rare race: with timeouts of 1..20 ms one of the first few calls hangs. The check should be `<= 0`
//   (now() is also the non-monotonic currentTimeMillis).
// Run: ./repro.sh   (or: scala-cli run repro.scala / scala-cli run --platform jvm repro.scala)
//   The calls run on a worker thread; the main thread is a 10 s watchdog.
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14
import java.lang.ref.ReferenceQueue

object Repro {
  val Calls = 300 // remove(1)..remove(20), ~3 s in total when nothing hangs

  def main(args: Array[String]): Unit = {
    val q = new ReferenceQueue[AnyRef]
    @volatile var done = 0
    val worker = new Thread(() => while (done < Calls) { q.remove(done % 20 + 1); done += 1 })
    worker.setDaemon(true)
    val t0 = System.nanoTime()
    worker.start()
    worker.join(10000)
    val secs = (System.nanoTime() - t0) / 1e9
    if (worker.isAlive) {
      val before = done
      Thread.sleep(1000)
      println(f"BUG: remove(${before % 20 + 1}) call #${before + 1} has not returned (stuck for over $secs%.0f s; $before calls returned, ${done - before} more in the last second)")
    } else println(f"OK: $Calls calls of remove(1..20) on an empty queue returned null in $secs%.1f s")
    System.exit(0)
  }
}
