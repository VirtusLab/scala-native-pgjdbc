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

/** This implements a path (a multiple segmented line, which may be closed).
  */
class PGpath extends PGobject with Cloneable {

  `type` = "path"

  /** True if the path is open, false if closed. */
  var open: Boolean = false

  /** The points defining this path. */
  var points: Array[PGpoint] | Null = null

  def this(points: Array[PGpoint] | Null, open: Boolean) = {
    this()
    this.points = points
    this.open = open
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
    // First test to see if were open
    var body: String = s
    if (s.startsWith("[") && s.endsWith("]")) {
      open = true
      body = PGtokenizer.removeBox(s)
    } else if (s.startsWith("(") && s.endsWith(")")) {
      open = false
      body = PGtokenizer.removePara(s)
    } else {
      throw new PSQLException(
        GT.tr("Cannot tell if path is open or closed: {0}.", s),
        PSQLState.DATA_TYPE_MISMATCH
      )
    }

    val t = new PGtokenizer(body, ',')
    val npoints = t.getSize()
    val pts = new Array[PGpoint](npoints)
    this.points = pts
    var p = 0
    while (p < npoints) {
      pts(p) = new PGpoint(t.getToken(p))
      p += 1
    }
  }

  override def equals(obj: Any): Boolean = obj match {
    case p: PGpath =>
      val points = this.points
      val pPoints = p.points
      if (points == null) {
        pPoints == null
      } else if (pPoints == null) {
        false
      } else if (p.open != open) {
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
    val pts = this.points
    if (pts == null) {
      return 0
    }
    // XXX not very good..
    var hash = if (open) 1231 else 1237
    var i = 0
    while (i < pts.length && i < 5) {
      hash = hash * 31 + pts(i).hashCode()
      i += 1
    }
    hash
  }

  @throws[CloneNotSupportedException]
  override def clone(): AnyRef = {
    val newPGpath = super.clone().asInstanceOf[PGpath]
    val pts = newPGpath.points
    if (pts != null) {
      val newPoints = pts.clone()
      newPGpath.points = newPoints
      var i = 0
      while (i < newPoints.length) {
        newPoints(i) = newPoints(i).clone().asInstanceOf[PGpoint]
        i += 1
      }
    }
    newPGpath
  }

  override def getValue(): String | Null = {
    val pts = this.points
    if (pts == null) {
      return null
    }
    val b = new StringBuilder(if (open) "[" else "(")
    var p = 0
    while (p < pts.length) {
      if (p > 0) b.append(",")
      b.append(pts(p).toString())
      p += 1
    }
    b.append(if (open) "]" else ")")
    b.toString()
  }

  def isOpen(): Boolean = open && points != null

  def isClosed(): Boolean = !open && points != null

  def closePath(): Unit = { open = false }

  def openPath(): Unit = { open = true }
}
