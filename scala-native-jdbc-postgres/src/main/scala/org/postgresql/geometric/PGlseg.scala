/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.geometric

import org.postgresql.util.{GT, PGobject, PGtokenizer, PSQLException, PSQLState}

import java.sql.SQLException

/** This implements a lseg (line segment) consisting of two points.
  */
class PGlseg extends PGobject with Cloneable {

  `type` = "lseg"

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
  override def setValue(s: String | Null): Unit = {
    if (s == null) {
      this.point = null
      return
    }
    val t = new PGtokenizer(PGtokenizer.removeBox(s), ',')
    if (t.getSize() != 2) {
      throw new PSQLException(
        GT.tr("Conversion to type {0} failed: {1}.", `type`, s),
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

  override def equals(obj: Any): Boolean = obj match {
    case p: PGlseg =>
      val point = this.point
      val pPoint = p.point
      if (point == null) pPoint == null
      else if (pPoint == null) false
      else
        (pPoint(0).equals(point(0)) && pPoint(1).equals(point(1))) ||
        (pPoint(0).equals(point(1)) && pPoint(1).equals(point(0)))
    case _ => false
  }

  override def hashCode(): Int = {
    val pts = this.point
    if (pts == null) 0 else pts(0).hashCode() ^ pts(1).hashCode()
  }

  @throws[CloneNotSupportedException]
  override def clone(): AnyRef = {
    val newPGlseg = super.clone().asInstanceOf[PGlseg]
    val pts = newPGlseg.point
    if (pts != null) {
      val copied = pts.clone()
      newPGlseg.point = copied
      var i = 0
      while (i < copied.length) {
        if (copied(i) != null) {
          copied(i) = copied(i).clone().asInstanceOf[PGpoint]
        }
        i += 1
      }
    }
    newPGlseg
  }

  override def getValue(): String | Null = {
    val pts = this.point
    if (pts == null) null
    else "[" + pts(0) + "," + pts(1) + "]"
  }
}
