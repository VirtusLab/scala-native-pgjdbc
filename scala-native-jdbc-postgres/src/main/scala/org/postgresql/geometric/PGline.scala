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

/** This implements a line represented by the linear equation Ax + By + C = 0.
  */
class PGline extends PGobject with Cloneable {

  `type` = "line"

  /** Coefficient of x. */
  var a: Double = 0.0

  /** Coefficient of y. */
  var b: Double = 0.0

  /** Constant. */
  var c: Double = 0.0

  /** If the line represents `null::line`.
    *
    * Note: in the Java original this is a private field named `isNull`, but in
    * Scala it would clash with [[PGobject.isNull]] which is a zero-arg method.
    * We keep the storage in a private field and override `isNull()` to expose
    * its value.
    */
  private var _isNull: Boolean = false

  override def isNull(): Boolean = _isNull

  def this(a: Double, b: Double, c: Double) = {
    this()
    this.a = a
    this.b = b
    this.c = c
  }

  def this(x1: Double, y1: Double, x2: Double, y2: Double) = {
    this()
    setCoords(x1, y1, x2, y2)
  }

  def this(p1: PGpoint | Null, p2: PGpoint | Null) = {
    this()
    setValue(p1, p2)
  }

  def this(lseg: PGlseg | Null) = {
    this()
    if (lseg == null) {
      _isNull = true
    } else {
      val pts = lseg.point
      if (pts == null) {
        _isNull = true
      } else {
        setValue(pts(0), pts(1))
      }
    }
  }

  private def setValue(p1: PGpoint | Null, p2: PGpoint | Null): Unit = {
    if (p1 == null || p2 == null) {
      _isNull = true
    } else {
      setCoords(p1.x, p1.y, p2.x, p2.y)
    }
  }

  private def setCoords(
      x1: Double,
      y1: Double,
      x2: Double,
      y2: Double
  ): Unit = {
    if (x1 == x2) {
      a = -1
      b = 0
    } else {
      a = (y2 - y1) / (x2 - x1)
      b = -1
    }
    c = y1 - a * x1
  }

  @throws[SQLException]
  def this(s: String) = {
    this()
    setValue(s)
  }

  @throws[SQLException]
  override def setValue(s: String | Null): Unit = {
    _isNull = s == null
    if (s == null) {
      return
    }
    if (s.trim().startsWith("{")) {
      val t = new PGtokenizer(PGtokenizer.removeCurlyBrace(s), ',')
      if (t.getSize() != 3) {
        throw new PSQLException(
          GT.tr("Conversion to type {0} failed: {1}.", `type`, s),
          PSQLState.DATA_TYPE_MISMATCH
        )
      }
      a = java.lang.Double.parseDouble(t.getToken(0))
      b = java.lang.Double.parseDouble(t.getToken(1))
      c = java.lang.Double.parseDouble(t.getToken(2))
    } else if (s.trim().startsWith("[")) {
      val t = new PGtokenizer(PGtokenizer.removeBox(s), ',')
      if (t.getSize() != 2) {
        throw new PSQLException(
          GT.tr("Conversion to type {0} failed: {1}.", `type`, s),
          PSQLState.DATA_TYPE_MISMATCH
        )
      }
      val point1 = new PGpoint(t.getToken(0))
      val point2 = new PGpoint(t.getToken(1))
      a = point2.x - point1.x
      b = point2.y - point1.y
      c = point1.y
    }
  }

  override def equals(obj: Any): Boolean = {
    if (this.asInstanceOf[AnyRef] eq obj.asInstanceOf[AnyRef]) {
      return true
    }
    if (obj == null || getClass() != obj.asInstanceOf[AnyRef].getClass()) {
      return false
    }
    if (!super.equals(obj)) {
      return false
    }
    val pGline = obj.asInstanceOf[PGline]
    if (_isNull) {
      return pGline.isNull()
    } else if (pGline.isNull()) {
      return false
    }
    java.lang.Double.compare(pGline.a, a) == 0 &&
    java.lang.Double.compare(pGline.b, b) == 0 &&
    java.lang.Double.compare(pGline.c, c) == 0
  }

  override def hashCode(): Int = {
    if (_isNull) {
      return 0
    }
    var result = super.hashCode()
    var temp = java.lang.Double.doubleToLongBits(a)
    result = 31 * result + (temp ^ (temp >>> 32)).toInt
    temp = java.lang.Double.doubleToLongBits(b)
    result = 31 * result + (temp ^ (temp >>> 32)).toInt
    temp = java.lang.Double.doubleToLongBits(c)
    result = 31 * result + (temp ^ (temp >>> 32)).toInt
    result
  }

  override def getValue(): String | Null =
    if (_isNull) null else "{" + a + "," + b + "," + c + "}"

  @throws[CloneNotSupportedException]
  override def clone(): AnyRef =
    // squid:S2157 "Cloneables" should implement "clone
    super.clone()
}
