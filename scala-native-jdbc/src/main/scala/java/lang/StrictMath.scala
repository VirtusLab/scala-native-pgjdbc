/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.lang

/** Partial `java.lang.StrictMath` for Scala Native, whose javalib (checked 0.5.12) has no
  * StrictMath at all: a reachable call fails at nativeLink with "Unknown static method".
  *
  * Only the operations pgjdbc uses are provided (`nextUp`/`nextDown`, in its ResultSetTest), plus
  * `nextAfter`, which they are defined by. These are exact IEEE 754 operations with one correct
  * result, so StrictMath and Math agree on them and delegating to javalib's `Math` (C `nextafter`)
  * is JDK-faithful. Transcendental functions are deliberately absent: StrictMath promises fdlibm's
  * bit-exact results, which delegating to `Math` would not give.
  *
  * TODO: fix upstream when proven correct (add StrictMath to Scala Native's javalib).
  */
object StrictMath:

  def nextAfter(start: scala.Double, direction: scala.Double): scala.Double =
    Math.nextAfter(start, direction)

  def nextAfter(start: scala.Float, direction: scala.Double): scala.Float =
    Math.nextAfter(start, direction)

  def nextUp(d: scala.Double): scala.Double = Math.nextUp(d)

  def nextUp(f: scala.Float): scala.Float = Math.nextUp(f)

  def nextDown(d: scala.Double): scala.Double = Math.nextDown(d)

  def nextDown(f: scala.Float): scala.Float = Math.nextDown(f)
