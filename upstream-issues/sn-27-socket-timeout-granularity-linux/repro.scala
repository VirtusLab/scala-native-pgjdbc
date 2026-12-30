// Socket.setSoTimeout on Linux: a timed-out read takes whole kernel ticks, not the requested milliseconds
// Upstream: Scala Native javalib 0.5.13 (java/net/AbstractPlainSocketImpl.scala: setOption maps SO_TIMEOUT to
//   setsockopt(SO_RCVTIMEO), read() maps recv's EAGAIN to SocketTimeoutException)
// Expected (JDK): a read with setSoTimeout(t) on a socket that receives nothing throws SocketTimeoutException after
//   about t ms (the JDK waits with poll(), which keeps millisecond precision).
// Actual (Native, Linux): Linux converts SO_RCVTIMEO to jiffies, rounding up, and the wait ends on a tick boundary,
//   so a timeout takes whole ticks: setSoTimeout(1) takes about two ticks, 6.7 ms with CONFIG_HZ=300 (Arch).
//   macOS keeps the precision, so both agree there.
// Impact: pgjdbc's PGStream.hasMessagePending polls with setSoTimeout(1) after every notification, so
//   getNotifications costs about 6.8 ms instead of 1.2 ms per call on Linux.
// Run: ./repro.sh   (meaningful on Linux; on other systems it prints NOT REPRODUCED)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14

import java.net.{InetAddress, ServerSocket, Socket, SocketTimeoutException}

object Repro {
  // median wall time of `n` reads that time out after `timeoutMs`
  def timedOutReadMs(socket: Socket, timeoutMs: Int, n: Int): Double = {
    socket.setSoTimeout(timeoutMs)
    val in = socket.getInputStream
    val times = Array.fill(n) {
      val start = System.nanoTime()
      try { in.read(); throw new IllegalStateException("the peer never writes, read should time out") }
      catch { case _: SocketTimeoutException => () }
      (System.nanoTime() - start) / 1e6
    }
    times.sorted.apply(n / 2)
  }

  def main(args: Array[String]): Unit = {
    val server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress)
    val socket = new Socket(InetAddress.getLoopbackAddress, server.getLocalPort)
    val accepted = server.accept() // never writes
    try {
      timedOutReadMs(socket, 1, 5) // warm-up
      for (timeoutMs <- List(1, 10)) {
        val median = timedOutReadMs(socket, timeoutMs, 21)
        // allowance for scheduling noise: half the timeout plus half a millisecond
        val limit = timeoutMs * 1.5 + 0.5
        val msg = f"setSoTimeout($timeoutMs): a timed-out read takes $median%.2f ms (median of 21)"
        println(if (median <= limit) s"OK: $msg" else f"BUG: $msg, expected at most $limit%.1f ms")
      }
    } finally { accepted.close(); socket.close(); server.close() }
  }
}
