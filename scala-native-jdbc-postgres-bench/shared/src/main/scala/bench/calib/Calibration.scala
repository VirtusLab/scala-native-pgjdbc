/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.calib

import scala.benchmark.*
import java.util.concurrent.TimeUnit

/** Canaries with an independently known cost, run first in every session (docs/BENCHMARK.md section 1). If they
  * deviate from expectations by more than 2%, the session's numbers are not trusted.
  *
  * Busy-waits `nanos` ns by the clock: the expected result is `nanos` plus one clock read.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Spin {
  @Param(Array("1000", "100000")) var nanos: Long = 0L

  @Benchmark def run(): Long = {
    val end = System.nanoTime() + nanos
    var n = 0L
    while (System.nanoTime() < end) n += 1
    n
  }
}

/** A loopback TCP echo round trip, the shape of every driver call minus the server: OS-bound, so it must measure
  * the same on both platforms. It is also the transport floor of the end-to-end benchmarks.
  */
@State(Scope.Benchmark)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Loopback {
  var server: java.net.ServerSocket = null
  var client: java.net.Socket = null
  var in: java.io.InputStream = null
  var out: java.io.OutputStream = null

  @Setup(Level.Trial) def setup(): Unit = {
    server = new java.net.ServerSocket(0)
    val echo = new Thread(() => {
      val s = server.accept()
      s.setTcpNoDelay(true)
      val i = s.getInputStream
      val o = s.getOutputStream
      val buf = new Array[Byte](64)
      try {
        var n = i.read(buf)
        while (n >= 0) { o.write(buf, 0, n); o.flush(); n = i.read(buf) }
      } catch { case _: java.io.IOException => () }
    })
    echo.setDaemon(true)
    echo.start()
    client = new java.net.Socket("127.0.0.1", server.getLocalPort)
    client.setTcpNoDelay(true)
    in = client.getInputStream
    out = client.getOutputStream
  }

  @TearDown(Level.Trial) def tearDown(): Unit = { client.close(); server.close() }

  @Benchmark def run(): Int = { out.write(42); out.flush(); in.read() }
}
