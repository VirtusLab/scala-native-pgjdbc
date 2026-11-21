package bench

import scala.benchmark.{run, suite}

/** Runs the benchmarks with JMH command-line options, e.g. `-l`, `Select1 -wi 3 -i 5 -f 3 -rf json -rff out.json`.
  * The same benchmarks on both platforms (pgjdbc on the JVM, our driver on Native), plus the platform's extras
  * (the raw libpq baseline on Native). Packages: `calib` (canaries), `jdbc` (end to end), `cpu` (client-CPU
  * microbenchmarks without a server).
  */
object Main {
  def main(args: Array[String]): Unit =
    run(args.toSeq)(
      (Seq(
        suite[calib.Spin],
        suite[calib.Loopback],
        suite[jdbc.Connect],
        suite[jdbc.Select1],
        suite[jdbc.PointPrepared],
        suite[jdbc.Rows100],
        suite[jdbc.LargeResult],
        suite[jdbc.BatchInsert],
        suite[cpu.Utf8],
        suite[cpu.Decode],
        suite[cpu.Encode],
        suite[cpu.Bytea],
        suite[cpu.SqlParse],
        suite[cpu.Auth]
      ) ++ Platform.extraSuites)*
    )
}
