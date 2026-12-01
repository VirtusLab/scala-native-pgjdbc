/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.util.logging.{Level, Logger}

/** Helper class to handle boolean type of PostgreSQL.
  *
  * Based on values accepted by the PostgreSQL server:
  * https://www.postgresql.org/docs/current/static/datatype-boolean.html
  */
private[jdbc] object BooleanTypeUtil {

  private val LOGGER: Logger =
    Logger.getLogger("org.postgresql.jdbc.BooleanTypeUtil")

  /** Cast an Object value to the corresponding boolean value.
    *
    * @param in
    *   Object to cast into boolean
    * @return
    *   boolean value corresponding to the cast of the object
    * @throws PSQLException
    *   PSQLState.CANNOT_COERCE
    */
  @throws[PSQLException]
  def castToBoolean(in: AnyRef): Boolean = {
    if (LOGGER.isLoggable(Level.FINE)) {
      LOGGER.log(Level.FINE, "Cast to boolean: \"{0}\"", String.valueOf(in))
    }
    in match {
      case b: java.lang.Boolean   => b.booleanValue()
      case s: String              => fromString(s)
      case c: java.lang.Character => fromCharacter(c.charValue())
      case n: java.lang.Number    => fromNumber(n)
      case _                      =>
        throw new PSQLException(
          "Cannot cast to boolean",
          PSQLState.CANNOT_COERCE
        )
    }
  }

  @throws[PSQLException]
  def fromString(strval: String): Boolean = {
    // Leading or trailing whitespace is ignored, and case does not matter.
    val v = strval.trim()
    if (
      "1" == v || "true".equalsIgnoreCase(v) || "t".equalsIgnoreCase(v) ||
      "yes".equalsIgnoreCase(v) || "y".equalsIgnoreCase(v) ||
      "on".equalsIgnoreCase(v)
    ) {
      true
    } else if (
      "0" == v || "false".equalsIgnoreCase(v) || "f".equalsIgnoreCase(v) ||
      "no".equalsIgnoreCase(v) || "n".equalsIgnoreCase(v) ||
      "off".equalsIgnoreCase(v)
    ) {
      false
    } else {
      throw cannotCoerceException(strval)
    }
  }

  @throws[PSQLException]
  private def fromCharacter(charval: Char): Boolean = {
    if (
      '1' == charval || 't' == charval || 'T' == charval ||
      'y' == charval || 'Y' == charval
    ) {
      true
    } else if (
      '0' == charval || 'f' == charval || 'F' == charval ||
      'n' == charval || 'N' == charval
    ) {
      false
    } else {
      throw cannotCoerceException(java.lang.Character.valueOf(charval))
    }
  }

  @throws[PSQLException]
  private def fromNumber(numval: java.lang.Number): Boolean = {
    // Handles BigDecimal, Byte, Short, Integer, Long, Float, Double
    // based on the widening primitive conversions.
    val value = numval.doubleValue()
    if (value == 1.0d) true
    else if (value == 0.0d) false
    else throw cannotCoerceException(numval)
  }

  private def cannotCoerceException(value: AnyRef): PSQLException = {
    if (LOGGER.isLoggable(Level.FINE)) {
      LOGGER.log(
        Level.FINE,
        "Cannot cast to boolean: \"{0}\"",
        String.valueOf(value)
      )
    }
    new PSQLException(
      GT.tr("Cannot cast to boolean: \"{0}\"", String.valueOf(value)),
      PSQLState.CANNOT_COERCE
    )
  }
}
