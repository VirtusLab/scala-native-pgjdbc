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
  ByteConverter,
  GT,
  PGBinaryObject,
  PGobject,
  PGtokenizer,
  PSQLException,
  PSQLState
}

import java.sql.SQLException

/** It maps to the point datatype in org.postgresql.
  *
  * This implements a version of java.awt.Point, except it uses double to
  * represent the coordinates.
  */
class PGpoint extends PGobject with PGBinaryObject with Cloneable {

  `type` = "point"

  /** The X coordinate of the point. */
  var x: Double = 0.0

  /** The Y coordinate of the point. */
  var y: Double = 0.0

  /** True if the point represents `null::point`.
    *
    * Note: in the Java original this is a public field named `isNull`, but in
    * Scala it would clash with [[PGobject.isNull]] which is a zero-arg method.
    * We keep the storage in a private field, override `isNull()` to read it and
    * expose `isNull_=` so that `point.isNull = true` writes it as in Java.
    */
  private var _isNull: Boolean = false

  override def isNull(): Boolean = _isNull

  // Scala: write side of the Java public field `isNull` (see above).
  def isNull_=(isNull: Boolean): Unit = {
    _isNull = isNull
  }

  def this(x: Double, y: Double) = {
    this()
    this.x = x
    this.y = y
  }

  /** This is called mainly from the other geometric types, when a point is
    * embedded within their definition.
    */
  @throws[SQLException]
  def this(value: String) = {
    this()
    setValue(value)
  }

  @throws[SQLException]
  override def setValue(s: String | Null): Unit = {
    _isNull = s == null
    if (s == null) {
      return
    }
    val t = new PGtokenizer(PGtokenizer.removePara(s), ',')
    try {
      x = java.lang.Double.parseDouble(t.getToken(0))
      y = java.lang.Double.parseDouble(t.getToken(1))
    } catch {
      case e: NumberFormatException =>
        throw new PSQLException(
          GT.tr("Conversion to type {0} failed: {1}.", `type`, s),
          PSQLState.DATA_TYPE_MISMATCH,
          e
        )
    }
  }

  override def setByteValue(value: Array[Byte], offset: Int): Unit = {
    _isNull = false
    x = ByteConverter.float8(value, offset)
    y = ByteConverter.float8(value, offset + 8)
  }

  override def equals(obj: Any): Boolean = obj match {
    case p: PGpoint =>
      if (_isNull) p.isNull()
      else if (p.isNull()) false
      else x == p.x && y == p.y
    case _ => false
  }

  override def hashCode(): Int = {
    if (_isNull) {
      return 0
    }
    val v1 = java.lang.Double.doubleToLongBits(x)
    val v2 = java.lang.Double.doubleToLongBits(y)
    (v1 ^ v2 ^ (v1 >>> 32) ^ (v2 >>> 32)).toInt
  }

  override def getValue(): String | Null =
    if (_isNull) null else "(" + x + "," + y + ")"

  override def lengthInBytes(): Int = if (_isNull) 0 else 16

  override def toBytes(bytes: Array[Byte], offset: Int): Unit = {
    if (_isNull) {
      return
    }
    ByteConverter.float8(bytes, offset, x)
    ByteConverter.float8(bytes, offset + 8, y)
  }

  /** Translate the point by the supplied amount. */
  def translate(x: Int, y: Int): Unit = translate(x.toDouble, y.toDouble)

  /** Translate the point by the supplied amount. */
  def translate(x: Double, y: Double): Unit = {
    _isNull = false
    this.x += x
    this.y += y
  }

  /** Moves the point to the supplied coordinates. */
  def move(x: Int, y: Int): Unit = setLocation(x, y)

  /** Moves the point to the supplied coordinates. */
  def move(x: Double, y: Double): Unit = {
    _isNull = false
    this.x = x
    this.y = y
  }

  /** Moves the point to the supplied coordinates. */
  def setLocation(x: Int, y: Int): Unit = move(x.toDouble, y.toDouble)

  /** Moves the point to the supplied java.awt.Point refer to java.awt.Point for
    * description of this.
    *
    * @deprecated Will be removed for avoiding a dependency to the `java.desktop`
    *   module.
    */
  // Scala Native: java.awt.Point is the core module's shim (no java.desktop in javalib).
  @deprecated("Will be removed for avoiding a dependency to the java.desktop module")
  def setLocation(p: java.awt.Point): Unit = setLocation(p.x, p.y)

  @throws[CloneNotSupportedException]
  override def clone(): AnyRef =
    // squid:S2157 "Cloneables" should implement "clone
    super.clone()
}
