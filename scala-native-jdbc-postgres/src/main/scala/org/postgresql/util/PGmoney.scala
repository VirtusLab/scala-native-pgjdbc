/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.sql.SQLException

/** This implements a class that handles the PostgreSQL money and cash types.
  */
class PGmoney extends PGobject with Cloneable {

  `type` = "money"

  /** The value of the field
    */
  var `val`: Double = 0.0

  /** If the object represents `null::money`
    *
    * Note: in the Java original this is a public field named `isNull`, but in
    * Scala it would clash with [[PGobject.isNull]] which is a zero-arg method.
    * We keep the storage in a private field, override `isNull()` to read it and
    * expose `isNull_=` so that `money.isNull = true` writes it as in Java.
    */
  private var _isNull: Boolean = false

  override def isNull(): Boolean = _isNull

  // Scala: write side of the Java public field `isNull` (see above).
  def isNull_=(isNull: Boolean): Unit = {
    _isNull = isNull
  }

  def this(value: Double) = {
    this()
    `val` = value
  }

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
    try {
      val negative = s.charAt(0) == '('

      // Remove any () (for negative) & currency symbol
      var s1 = PGtokenizer.removePara(s).substring(1)

      // Strip out any , in currency
      var pos = s1.indexOf(',')
      while (pos != -1) {
        s1 = s1.substring(0, pos) + s1.substring(pos + 1)
        pos = s1.indexOf(',')
      }

      `val` = java.lang.Double.parseDouble(s1)
      `val` = if (negative) -`val` else `val`

    } catch {
      case e: NumberFormatException =>
        throw new PSQLException(
          GT.tr("Conversion of money failed."),
          PSQLState.NUMERIC_CONSTANT_OUT_OF_RANGE,
          e
        )
    }
  }

  override def hashCode(): Int = {
    if (_isNull) {
      return 0
    }
    val prime = 31
    var result = super.hashCode()
    val temp = java.lang.Double.doubleToLongBits(`val`)
    result = prime * result + (temp ^ (temp >>> 32)).toInt
    result
  }

  override def equals(obj: Any): Boolean = obj match {
    case p: PGmoney =>
      if (_isNull) p.isNull()
      else if (p.isNull()) false
      else `val` == p.`val`
    case _ => false
  }

  override def getValue(): String | Null = {
    if (_isNull) {
      null
    } else if (`val` < 0) {
      "-$" + (-`val`)
    } else {
      "$" + `val`
    }
  }

  @throws[CloneNotSupportedException]
  override def clone(): AnyRef =
    // squid:S2157 "Cloneables" should implement "clone
    super.clone()
}
