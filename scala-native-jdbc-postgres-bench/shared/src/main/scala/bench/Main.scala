/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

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
        // phase 3 (docs/BENCHMARK.md 3.C)
        suite[jdbc.ConnectAuth],
        suite[jdbc.PooledCheckout],
        suite[jdbc.IsValid],
        suite[jdbc.ProtocolMode],
        suite[jdbc.QueryTimeout],
        suite[jdbc.CancelLatency],
        suite[jdbc.PointByType],
        suite[jdbc.Echo],
        suite[jdbc.Scan],
        suite[jdbc.ColumnType],
        suite[jdbc.ZonedColumn],
        suite[jdbc.Getters],
        suite[jdbc.ScanMillion],
        suite[jdbc.FetchSize],
        suite[jdbc.WideRow],
        suite[jdbc.ScrollUpdate],
        suite[jdbc.InsertSingle],
        suite[jdbc.Batch],
        suite[jdbc.Returning],
        suite[jdbc.UpdateDelete],
        suite[jdbc.Copy],
        suite[jdbc.Txn],
        suite[jdbc.Xa],
        suite[jdbc.LargeObjects],
        suite[jdbc.Callable],
        suite[jdbc.Metadata],
        suite[jdbc.Notify],
        suite[jdbc.SslQuery],
        suite[jdbc.Concurrent1],
        suite[jdbc.Concurrent4],
        suite[jdbc.Concurrent8],
        suite[jdbc.Concurrent16],
        suite[cpu.Utf8],
        suite[cpu.Decode],
        suite[cpu.Encode],
        suite[cpu.Bytea],
        suite[cpu.SqlParse],
        suite[cpu.Auth]
      ) ++ Platform.extraSuites)*
    )
}
