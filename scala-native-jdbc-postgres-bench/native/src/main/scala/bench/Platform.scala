/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench

import scala.benchmark.{suite, BenchmarkSuite}

object Platform {
  /** The raw libpq baseline (Native only): the server-and-transport floor of the end-to-end benchmarks. */
  val extraSuites: Seq[BenchmarkSuite] = Seq(
    suite[libpq.Connect],
    suite[libpq.Select1],
    suite[libpq.PointPrepared],
    suite[libpq.Rows100],
    suite[libpq.LargeResult],
    suite[libpq.LargeResultNoDecode],
    suite[libpq.BatchInsert],
    suite[libpq.BatchInsertSeq],
    suite[libpq.ConnectAuth],
    suite[libpq.Scan],
    suite[libpq.ScanMillion]
  )
}
