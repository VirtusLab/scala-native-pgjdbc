/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.sql.SQLException

/** Enum representing the supported PostgreSQL protocol versions. */
enum ProtocolVersion(private val major: Int, private val minor: Int)
    extends java.lang.Enum[ProtocolVersion] {

  /** Protocol version 3.0 */
  case v3_0 extends ProtocolVersion(3, 0)

  /** Protocol version 3.2 */
  case v3_2 extends ProtocolVersion(3, 2)

  /** Gets the major version number.
    *
    * @return
    *   the major version number
    */
  def getMajor(): Int = major

  /** Gets the minor version number.
    *
    * @return
    *   the minor version number
    */
  def getMinor(): Int = minor

  override def toString(): String = s"$major.$minor"
}

object ProtocolVersion {
  // pgjdbc: private static final ProtocolVersion[] values = values();
  // (Scala 3 enums already expose a public `values()`, matching Java's
  // implicit enum `values()`; this private cache mirrors the original field.)
  private val cachedValues: Array[ProtocolVersion] = ProtocolVersion.values

  /** @param major
    *   (int): The major version number of the protocol.
    * @param minor
    *   (int): The minor version number of the protocol.
    * @return
    *   A `ProtocolVersion` enum value representing the specified protocol
    *   version.
    * @throws SQLException
    *   if the requested protocol version is not supported.
    *
    * Performs a simple validation check to ensure that only supported protocol
    * versions are used. Currently, the PostgreSQL JDBC driver only supports
    * protocol versions 3.0 and 3.2.
    */
  @throws[SQLException]
  def fromMajorMinor(major: Int, minor: Int): ProtocolVersion = {
    val found = cachedValues.find(v => v.major == major && v.minor == minor)
    found match {
      case Some(version) => version
      case None =>
        throw new PSQLException(
          GT.tr(
            "Invalid version number major: {0}, minor: {1}",
            Integer.valueOf(major),
            Integer.valueOf(minor)
          ),
          PSQLState.NOT_IMPLEMENTED
        )
    }
  }
}
