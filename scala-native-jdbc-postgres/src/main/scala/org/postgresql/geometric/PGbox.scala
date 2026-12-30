/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.geometric

import org.postgresql.util.{
  GT,
  PGBinaryObject,
  PGobject,
  PGtokenizer,
  PSQLException,
  PSQLState
}
import org.postgresql.util.internal.Nullness.castNonNull

import java.sql.SQLException

/** This represents the box datatype within org.postgresql.
  */
class PGbox extends PGobject with PGBinaryObject with Cloneable {

  `type` = "box"

  /** These are the two points. */
  var point: Array[PGpoint] | Null = null

  def this(x1: Double, y1: Double, x2: Double, y2: Double) = {
    this()
    this.point = Array(new PGpoint(x1, y1), new PGpoint(x2, y2))
  }

  def this(p1: PGpoint, p2: PGpoint) = {
    this()
    this.point = Array(p1, p2)
  }

  @throws[SQLException]
  def this(s: String) = {
    this()
    setValue(s)
  }

  @throws[SQLException]
  override def setValue(value: String | Null): Unit = {
    if (value == null) {
      this.point = null
      return
    }
    val t = new PGtokenizer(value, ',')
    if (t.getSize() != 2) {
      throw new PSQLException(
        GT.tr("Conversion to type {0} failed: {1}.", `type`, value),
        PSQLState.DATA_TYPE_MISMATCH
      )
    }

    var pts = this.point
    if (pts == null) {
      pts = new Array[PGpoint](2)
      this.point = pts
    }
    pts(0) = new PGpoint(t.getToken(0))
    pts(1) = new PGpoint(t.getToken(1))
  }

  override def setByteValue(value: Array[Byte], offset: Int): Unit = {
    var pts = this.point
    if (pts == null) {
      pts = new Array[PGpoint](2)
      this.point = pts
    }
    pts(0) = new PGpoint()
    pts(0).setByteValue(value, offset)
    pts(1) = new PGpoint()
    pts(1).setByteValue(value, offset + pts(0).lengthInBytes())
    this.point = pts
  }

  override def equals(obj: Any): Boolean = obj match {
    case p: PGbox =>
      val point = this.point
      val pPoint = p.point
      if (point == null) {
        pPoint == null
      } else if (pPoint == null) {
        false
      } else if (pPoint(0).equals(point(0)) && pPoint(1).equals(point(1))) {
        true
      } else if (pPoint(0).equals(point(1)) && pPoint(1).equals(point(0))) {
        true
      } else if (
        pPoint(0).x == point(0).x && pPoint(0).y == point(1).y
        && pPoint(1).x == point(1).x && pPoint(1).y == point(0).y
      ) {
        // Using the opposite two points of the box:
        // (x1,y1),(x2,y2) -> (x1,y2),(x2,y1)
        true
      } else if (
        pPoint(0).x == point(1).x && pPoint(0).y == point(0).y
        && pPoint(1).x == point(0).x && pPoint(1).y == point(1).y
      ) {
        // Using the opposite two points of the box, and the points are swapped
        // (x1,y1),(x2,y2) -> (x2,y1),(x1,y2)
        true
      } else {
        false
      }
    case _ => false
  }

  override def hashCode(): Int = {
    // This relies on the behaviour of point's hashcode being an exclusive-OR of
    // its X and Y components; we end up with an exclusive-OR of the two X and
    // two Y components, which is equal whenever equals() would return true
    // since xor is commutative.
    val p = this.point
    if (p == null) 0 else p(0).hashCode() ^ p(1).hashCode()
  }

  @throws[CloneNotSupportedException]
  override def clone(): AnyRef = {
    val newPGbox = super.clone().asInstanceOf[PGbox]
    val pts = newPGbox.point
    if (pts != null) {
      val copied = pts.clone()
      newPGbox.point = copied
      var i = 0
      while (i < copied.length) {
        if (copied(i) != null) {
          copied(i) = copied(i).clone().asInstanceOf[PGpoint]
        }
        i += 1
      }
    }
    newPGbox
  }

  override def getValue(): String | Null = {
    val pts = this.point
    if (pts == null) null
    else pts(0).toString() + "," + pts(1).toString()
  }

  override def lengthInBytes(): Int = {
    val pts = this.point
    if (pts == null) 0 else pts(0).lengthInBytes() + pts(1).lengthInBytes()
  }

  override def toBytes(bytes: Array[Byte], offset: Int): Unit = {
    val point = castNonNull(this.point).asInstanceOf[Array[PGpoint]]
    point(0).toBytes(bytes, offset)
    point(1).toBytes(bytes, offset + point(0).lengthInBytes())
  }
}
