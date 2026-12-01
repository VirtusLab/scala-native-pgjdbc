/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

//> using scala 3.3.9
//> using nativeVersion 0.5.12
//> using nativeMode release-full

// Which boundary/break shapes compile to a plain jump, and which throw boundary.Break? Each variant finds the
// index of `x` in a 16-char array (position 9) the same way. A throw costs microseconds on Scala Native (the
// system unwinder) and nanoseconds on the JVM; a jump costs nanoseconds on both.
//
//   scala-cli run --native scripts/boundary-breaks.scala      (and --jvm 21 for comparison)
//
// Measured 2026-11-21 (Scala 3.3.9, Scala Native 0.5.12, M1 Pro): plain jumps only for a boundary that is not
// nested in another. A break inside a closure, inside try/catch, in a helper taking the label, or anywhere
// within nested boundaries throws: 5-70 us per call on Native against 10 ns. See
// docs/benchmark-results/2026-11-21-cpu.md. Rough timing (best of 5 rounds), not a JMH benchmark.

import scala.util.boundary
import scala.util.boundary.break

object Breaks {
  val arr: Array[Char] = "abcdefghijklmnop".toCharArray
  @volatile var target: Char = 'j'
  @volatile var sink: Int = 0

  // 1. no boundary at all: while + flag
  def plainWhile(a: Array[Char], x: Char): Int = {
    var i = 0; var r = -1
    while (r < 0 && i < a.length) { if (a(i) == x) r = i; i += 1 }
    r
  }

  // 2. boundary + break directly in a while loop of the same method
  def localBreak(a: Array[Char], x: Char): Int = boundary {
    var i = 0
    while (i < a.length) { if (a(i) == x) break(i); i += 1 }
    -1
  }

  // 3. break inside a for-comprehension (closure)
  def closureBreak(a: Array[Char], x: Char): Int = boundary {
    var i = 0
    for (c <- a) { if (c == x) break(i); i += 1 }
    -1
  }

  // 4. explicit labels: inner boundary[Unit] per iteration (`continue`), outer for the result,
  //    the shape of Parser.parseSql
  def nestedLabels(a: Array[Char], x: Char): Int = boundary { outer ?=>
    var i = 0
    while (i < a.length) {
      boundary[Unit] { inner ?=>
        if (a(i) != x) { i += 1; break()(using inner) }
        break(i)(using outer)
      }
    }
    -1
  }

  // 5. break inside a match case in the loop
  def matchBreak(a: Array[Char], x: Char): Int = boundary {
    var i = 0
    while (i < a.length) {
      a(i) match {
        case c if c == x => break(i)
        case _           => i += 1
      }
    }
    -1
  }

  // 6. break inside try/catch within the boundary body
  def tryBreak(a: Array[Char], x: Char): Int = boundary {
    var i = 0
    while (i < a.length) {
      try { if (a(i) == x) break(i) }
      catch { case e: IllegalStateException => sink = 1 }
      i += 1
    }
    -1
  }

  // 7. break(0) early exit, then a closure-free loop: Parser.getMatchedPosition after the fix
  def earlyExit(a: Array[Char], x: Char): Int = boundary {
    if (a.length == 0) break(0)
    var i = 0
    while (i < a.length) { if (a(i) == x) break(i); i += 1 }
    0
  }

  // 8. the label passed to a helper method (break in another method)
  private def helper(a: Array[Char], x: Char, i: Int)(using boundary.Label[Int]): Unit =
    if (a(i) == x) break(i)
  def helperBreak(a: Array[Char], x: Char): Int = boundary {
    var i = 0
    while (i < a.length) { helper(a, x, i); i += 1 }
    -1
  }

  // 9. boundary inside an enum case method (SqlParseState), break local
  enum E {
    case A
    def find(a: Array[Char], x: Char): Int = boundary {
      var i = 0
      while (i < a.length) { if (a(i) == x) break(i); i += 1 }
      -1
    }
  }

  // 10. break with an explicitly typed boundary in an expression position (val r = boundary {...})
  def boundaryAsValue(a: Array[Char], x: Char): Int = {
    val r: Int = boundary {
      var i = 0
      while (i < a.length) { if (a(i) == x) break(i); i += 1 }
      -1
    }
    r + 0
  }

  // 4a. one boundary, named label, explicit `using`
  def namedLabel(a: Array[Char], x: Char): Int = boundary { l ?=>
    var i = 0
    while (i < a.length) { if (a(i) == x) break(i)(using l); i += 1 }
    -1
  }

  // 4b. nested boundaries, unnamed labels: break() picks the inner Label[Unit], break(i) the outer Label[Int]
  def nestedImplicit(a: Array[Char], x: Char): Int = boundary {
    var i = 0
    while (i < a.length) {
      boundary[Unit] {
        if (a(i) != x) { i += 1; break() }
        break(i)
      }
    }
    -1
  }

  // 4c. inner continue-boundary only (inner break, no break to the outer label from inside)
  def innerContinueOnly(a: Array[Char], x: Char): Int = {
    var i = 0; var r = -1
    while (r < 0 && i < a.length) {
      boundary[Unit] {
        if (a(i) != x) { i += 1; break() }
        r = i
      }
    }
    r
  }

  // 4d. nested, named inner label used explicitly, outer break implicit
  def namedInner(a: Array[Char], x: Char): Int = boundary {
    var i = 0
    while (i < a.length) {
      boundary[Unit] { inner ?=>
        if (a(i) != x) { i += 1; break()(using inner) }
        break(i)
      }
    }
    -1
  }

  // 4e. nested, named outer label, inner implicit
  def namedOuter(a: Array[Char], x: Char): Int = boundary { outer ?=>
    var i = 0
    while (i < a.length) {
      boundary[Unit] {
        if (a(i) != x) { i += 1; break() }
        break(i)(using outer)
      }
    }
    -1
  }

  // 4f. outer break from inside the inner boundary, but the inner label is never broken to
  def outerOnlyInside(a: Array[Char], x: Char): Int = boundary {
    var i = 0
    while (i < a.length) {
      boundary[Unit] {
        if (a(i) == x) break(i)
        i += 1
      }
    }
    -1
  }

  // 4g. inner continue-breaks, and the outer break moved after the inner boundary (via a flag)
  def outerAfterInner(a: Array[Char], x: Char): Int = boundary {
    var i = 0
    while (i < a.length) {
      var found = false
      boundary[Unit] {
        if (a(i) != x) { i += 1; break() }
        found = true
      }
      if (found) break(i)
    }
    -1
  }

  val variants: Seq[(String, (Array[Char], Char) => Int)] = Seq(
    "1 plain while, no boundary" -> plainWhile,
    "2 local break in while" -> localBreak,
    "3 break inside for (closure)" -> closureBreak,
    "4 nested explicit labels" -> nestedLabels,
    "4a one boundary, named label" -> namedLabel,
    "4b nested, unnamed labels" -> nestedImplicit,
    "4c inner continue only" -> innerContinueOnly,
    "4d nested, named inner" -> namedInner,
    "4e nested, named outer" -> namedOuter,
    "4f outer break inside inner only" -> outerOnlyInside,
    "4g outer break after inner" -> outerAfterInner,
    "5 break in match case" -> matchBreak,
    "6 break inside try/catch" -> tryBreak,
    "7 early break(0) + loop" -> earlyExit,
    "8 break in helper (using label)" -> helperBreak,
    "9 local break in enum method" -> ((a, x) => E.A.find(a, x)),
    "10 boundary as a val" -> boundaryAsValue
  )

  def main(args: Array[String]): Unit = {
    val platform = if (System.getProperty("java.vm.name", "").contains("Scala Native")) "native" else "jvm"
    for ((name, f) <- variants) {
      require(f(arr, target) == 9, s"$name returned ${f(arr, target)}")
      // each round runs for about 100 ms; the first 3 rounds are warmup (JIT); report the best of the rest
      var best = Double.MaxValue
      for (round <- 0 until 8) {
        val t0 = System.nanoTime()
        var calls = 0L
        var acc = 0
        while (System.nanoTime() - t0 < 100000000L) {
          var k = 0
          while (k < 100) { acc += f(arr, target); k += 1 }
          calls += 100
        }
        val ns = (System.nanoTime() - t0).toDouble / calls
        sink = acc
        if (round >= 3) best = math.min(best, ns)
      }
      println(f"$platform%-6s $name%-34s $best%10.1f ns/call")
    }
  }
}
