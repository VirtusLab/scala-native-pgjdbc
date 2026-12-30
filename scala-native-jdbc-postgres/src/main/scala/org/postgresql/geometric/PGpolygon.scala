/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.geometric

import org.postgresql.util.{PGobject, PGtokenizer}

import java.sql.SQLException

/** This implements the polygon datatype within PostgreSQL.
  */
class PGpolygon extends PGobject with Cloneable {

  `type` = "polygon"

  /** The points defining the polygon. */
  var points: Array[PGpoint] | Null = null

  def this(points: Array[PGpoint]) = {
    this()
    this.points = points
  }

  @throws[SQLException]
  def this(s: String) = {
    this()
    setValue(s)
  }

  @throws[SQLException]
  override def setValue(s: String | Null): Unit = {
    if (s == null) {
      points = null
      return
    }
    val t = new PGtokenizer(PGtokenizer.removePara(s), ',')
    val npoints = t.getSize()
    var pts = this.points
    if (pts == null || pts.length != npoints) {
      pts = new Array[PGpoint](npoints)
      this.points = pts
    }
    var p = 0
    while (p < npoints) {
      pts(p) = new PGpoint(t.getToken(p))
      p += 1
    }
  }

  override def equals(obj: Any): Boolean = obj match {
    case p: PGpolygon =>
      val points = this.points
      val pPoints = p.points
      if (points == null) {
        pPoints == null
      } else if (pPoints == null) {
        false
      } else if (pPoints.length != points.length) {
        false
      } else {
        var i = 0
        var eq = true
        while (i < points.length && eq) {
          if (!points(i).equals(pPoints(i))) eq = false
          i += 1
        }
        eq
      }
    case _ => false
  }

  override def hashCode(): Int = {
    var hash = 0
    val pts = this.points
    if (pts == null) {
      return hash
    }
    var i = 0
    while (i < pts.length && i < 5) {
      hash = hash * 31 + pts(i).hashCode()
      i += 1
    }
    hash
  }

  @throws[CloneNotSupportedException]
  override def clone(): AnyRef = {
    val newPGpolygon = super.clone().asInstanceOf[PGpolygon]
    val pts = newPGpolygon.points
    if (pts != null) {
      val newPoints = pts.clone()
      newPGpolygon.points = newPoints
      var i = 0
      while (i < newPoints.length) {
        if (newPoints(i) != null) {
          newPoints(i) = newPoints(i).clone().asInstanceOf[PGpoint]
        }
        i += 1
      }
    }
    newPGpolygon
  }

  override def getValue(): String | Null = {
    val pts = this.points
    if (pts == null) {
      return null
    }
    val b = new StringBuilder()
    b.append("(")
    var p = 0
    while (p < pts.length) {
      if (p > 0) b.append(",")
      b.append(pts(p).toString())
      p += 1
    }
    b.append(")")
    b.toString()
  }
}
