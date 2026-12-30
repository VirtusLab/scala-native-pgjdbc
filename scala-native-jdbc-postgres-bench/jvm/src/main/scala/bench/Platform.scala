/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench

import scala.benchmark.BenchmarkSuite

object Platform {
  /** The JVM has no extra contenders: the libpq baseline is Native-only. */
  val extraSuites: Seq[BenchmarkSuite] = Nil
}
