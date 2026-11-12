/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.sql.SQLException

enum ProtocolVersion(val major: Int, val minor: Int) {
  case v3_0 extends ProtocolVersion(3, 0)
  case v3_2 extends ProtocolVersion(3, 2)

  def getMajor(): Int = major
  def getMinor(): Int = minor

  override def toString(): String = s"$major.$minor"
}

object ProtocolVersion {
  private val allValues = ProtocolVersion.values

  @throws[SQLException]
  def fromMajorMinor(major: Int, minor: Int): ProtocolVersion = {
    var i = 0
    while (i < allValues.length) {
      val v = allValues(i)
      if (v.major == major && v.minor == minor) return v
      i += 1
    }
    throw new PSQLException(
      GT.tr(
        "Invalid version number major: {0}, minor: {1}",
        major.asInstanceOf[AnyRef],
        minor.asInstanceOf[AnyRef]
      ),
      PSQLState.NOT_IMPLEMENTED
    )
  }
}
