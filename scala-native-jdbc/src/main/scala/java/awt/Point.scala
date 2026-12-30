/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.awt

/** `java.awt.Point` for Scala Native, whose javalib has no `java.desktop` module (pgjdbc's
  * `PGpoint` has a deprecated `setLocation(java.awt.Point)` overload that the drop-in replacement
  * must keep). Written from the Java SE 17 API specification, not from JDK sources: a location in
  * integer `(x, y)` coordinate space with public mutable `x`/`y` fields. Only the `Point` members
  * are provided; the `java.awt.geom.Point2D` superclass and its distance methods are not.
  */
class Point(var x: Int, var y: Int) extends Serializable:

  /** A point at the origin `(0, 0)`. */
  def this() = this(0, 0)

  /** A point with the same location as `p`. */
  def this(p: Point) = this(p.x, p.y)

  /** The X coordinate as a `double`. */
  def getX(): Double = x.toDouble

  /** The Y coordinate as a `double`. */
  def getY(): Double = y.toDouble

  /** A copy of this point's location. */
  def getLocation(): Point = new Point(x, y)

  /** Sets the location to that of `p`. */
  def setLocation(p: Point): Unit = setLocation(p.x, p.y)

  /** Changes the location to `(x, y)`. */
  def setLocation(x: Int, y: Int): Unit = move(x, y)

  /** Sets the location to `(x, y)`, rounding each coordinate to the nearest integer; values below
    * `Integer.MIN_VALUE` or above `Integer.MAX_VALUE` are clamped to those bounds.
    */
  def setLocation(x: Double, y: Double): Unit =
    this.x = Point.round(x)
    this.y = Point.round(y)

  /** Moves this point to `(x, y)`. */
  def move(x: Int, y: Int): Unit =
    this.x = x
    this.y = y

  /** Translates this point by `dx` along the X axis and `dy` along the Y axis. */
  def translate(dx: Int, dy: Int): Unit =
    this.x += dx
    this.y += dy

  /** Two points are equal when their X and Y coordinates are equal. */
  override def equals(obj: Any): Boolean = obj match
    case p: Point => x == p.x && y == p.y
    case _        => false

  override def hashCode(): Int = 31 * (31 + x) + y

  /** `java.awt.Point[x=<x>,y=<y>]` (the runtime class name followed by the coordinates). */
  override def toString(): String = getClass().getName() + "[x=" + x + ",y=" + y + "]"

object Point:
  private def round(v: Double): Int =
    val r = Math.floor(v + 0.5)
    if r <= Int.MinValue.toDouble then Int.MinValue
    else if r >= Int.MaxValue.toDouble then Int.MaxValue
    else r.toInt
