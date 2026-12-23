// Arrays.toString takes quadratic time
// Status (2026-12-20): fixed on Scala Native main by #5390 (scala-native#5330), merged after 0.5.13; still reproduces on 0.5.13.
// Upstream: Scala Native javalib 0.5.12 (java/util/Arrays.scala, toStringImpl:
//   `result += ", "; result += a(i)` on an immutable String, copying the whole prefix each step)
// Expected (JDK): linear time (StringBuilder); 64k ints take about a millisecond.
// Actual (Native): time grows ~4x per doubling of the length (quadratic): seconds at 64k elements.
// Run: ./repro.sh   (or: scala-cli run repro.scala / scala-cli run --platform jvm repro.scala)
//   A watchdog thread stops the program after 60 s.
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

object Repro {
  def ms(f: => Any): Double = { val t0 = System.nanoTime(); f; (System.nanoTime() - t0) / 1e6 }

  def main(args: Array[String]): Unit = {
    val watchdog = new Thread(() => {
      Thread.sleep(60000)
      println("BUG: Arrays.toString did not finish within 60 s (watchdog)")
      System.exit(0)
    })
    watchdog.setDaemon(true)
    watchdog.start()

    Arrays_toString(new Array[Int](1000)) // warm-up
    var times = Map.empty[Int, Double]
    for (n <- List(1000, 8000, 32000, 64000)) {
      val a = new Array[Int](n)
      val t = ms(java.util.Arrays.toString(a))
      val tSb = ms(Arrays_toString(a))
      times += n -> t
      println(f"n=$n%6d  Arrays.toString: $t%9.1f ms   StringBuilder equivalent: $tSb%6.1f ms")
    }
    val ratio = times(64000) / times(8000) // linear: ~8x, quadratic: ~64x
    if (times(64000) > 500 && ratio > 20)
      println(f"BUG: quadratic: 8x more elements took ${ratio}%.0fx longer, 64k elements took ${times(64000)}%.0f ms")
    else
      println(f"OK: 64k elements took ${times(64000)}%.1f ms (8x more elements: ${ratio}%.1fx longer)")
  }

  // linear reference implementation
  def Arrays_toString(a: Array[Int]): String = {
    val sb = new java.lang.StringBuilder("[")
    var i = 0
    while (i < a.length) { if (i != 0) sb.append(", "); sb.append(a(i)); i += 1 }
    sb.append(']').toString
  }
}
