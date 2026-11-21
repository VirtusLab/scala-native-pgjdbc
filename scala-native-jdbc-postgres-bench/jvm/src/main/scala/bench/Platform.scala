package bench

import scala.benchmark.BenchmarkSuite

object Platform {
  /** The JVM has no extra contenders: the libpq baseline is Native-only. */
  val extraSuites: Seq[BenchmarkSuite] = Nil
}
