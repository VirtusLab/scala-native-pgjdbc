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

/** This represents org.postgresql's circle datatype, consisting of a point and
  * a radius.
  */
class PGcircle extends PGobject with Cloneable {

  `type` = "circle"

  /** This is the center point. */
  var center: PGpoint | Null = null

  /** This is the radius. */
  var radius: Double = 0.0

  def this(x: Double, y: Double, r: Double) = {
    this()
    this.center = new PGpoint(x, y)
    this.radius = r
  }

  def this(c: PGpoint, r: Double) = {
    this()
    this.center = c
    this.radius = r
  }

  @throws[SQLException]
  def this(s: String) = {
    this()
    setValue(s)
  }

  @throws[SQLException]
  override def setValue(s: String | Null): Unit = {
    if (s == null) {
      center = null
      return
    }
    val t = new PGtokenizer(PGtokenizer.removeAngle(s), ',')
    if (t.getSize() != 2) {
      throw new PSQLException(
        GT.tr("Conversion to type {0} failed: {1}.", `type`, s),
        PSQLState.DATA_TYPE_MISMATCH
      )
    }
    try {
      center = new PGpoint(t.getToken(0))
      radius = java.lang.Double.parseDouble(t.getToken(1))
    } catch {
      case e: NumberFormatException =>
        throw new PSQLException(
          GT.tr("Conversion to type {0} failed: {1}.", `type`, s),
          PSQLState.DATA_TYPE_MISMATCH,
          e
        )
    }
  }

  override def equals(obj: Any): Boolean = obj match {
    case p: PGcircle =>
      val center = this.center
      val pCenter = p.center
      if (center == null) pCenter == null
      else if (pCenter == null) false
      else p.radius == radius && pCenter.equals(center)
    case _ => false
  }

  override def hashCode(): Int = {
    val c = this.center
    if (c == null) {
      return 0
    }
    val bits = java.lang.Double.doubleToLongBits(radius)
    var v = (bits ^ (bits >>> 32)).toInt
    v = v * 31 + c.hashCode()
    v
  }

  @throws[CloneNotSupportedException]
  override def clone(): AnyRef = {
    val newPGcircle = super.clone().asInstanceOf[PGcircle]
    val c = newPGcircle.center
    if (c != null) {
      newPGcircle.center = c.clone().asInstanceOf[PGpoint]
    }
    newPGcircle
  }

  override def getValue(): String | Null = {
    val c = this.center
    if (c == null) null else "<" + c + "," + radius + ">"
  }
}
