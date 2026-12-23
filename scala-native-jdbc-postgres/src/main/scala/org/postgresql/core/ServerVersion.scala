/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

enum ServerVersion(versionStr: String)
    extends java.lang.Enum[ServerVersion]
    with Version {

  private val version: Int = ServerVersion.parseServerVersionStr(versionStr)

  case INVALID extends ServerVersion("0.0.0")
  case v8_2 extends ServerVersion("8.2.0")
  case v8_3 extends ServerVersion("8.3.0")
  case v8_4 extends ServerVersion("8.4.0")
  case v9_0 extends ServerVersion("9.0.0")
  case v9_1 extends ServerVersion("9.1.0")
  case v9_2 extends ServerVersion("9.2.0")
  case v9_3 extends ServerVersion("9.3.0")
  case v9_4 extends ServerVersion("9.4.0")
  case v9_5 extends ServerVersion("9.5.0")
  case v9_6 extends ServerVersion("9.6.0")
  case v10 extends ServerVersion("10")
  case v11 extends ServerVersion("11")
  case v12 extends ServerVersion("12")
  case v13 extends ServerVersion("13")
  case v14 extends ServerVersion("14")
  case v15 extends ServerVersion("15")
  case v16 extends ServerVersion("16")
  case v17 extends ServerVersion("17")
  case v18 extends ServerVersion("18")
  case v19 extends ServerVersion("19")
  case v20 extends ServerVersion("20")

  override def getVersionNum(): Int = version

  override def getMajorVersionNumber(): Int = version / 10000
}

object ServerVersion {

  def from(version: String | Null): Version = {
    val versionNum = parseServerVersionStr(version)
    new Version {
      override def getVersionNum(): Int = versionNum

      override def getMajorVersionNumber(): Int = versionNum / 10000

      override def equals(obj: Any): Boolean = obj match {
        case v: Version => this.getVersionNum() == v.getVersionNum()
        case _          => false
      }

      override def hashCode(): Int = getVersionNum()

      override def toString: String = versionNum.toString
    }
  }

  private[core] def parseServerVersionStr(serverVersion: String | Null): Int = {
    if (serverVersion == null) return 0

    // Scala Native: javalib has no NumberFormat, which pgjdbc uses with a ParsePosition to read the parts
    val parts = new Array[Int](3)
    var versionParts = 0
    var pos = 0
    var continue = true
    while (continue && versionParts < 3) {
      val start = pos
      while (pos < serverVersion.length() && serverVersion.charAt(pos).isDigit) {
        pos += 1
      }
      if (pos == start) {
        continue = false
      } else {
        parts(versionParts) = serverVersion.substring(start, pos).toInt
        if (pos == serverVersion.length() || serverVersion.charAt(pos) != '.') {
          continue = false
        } else {
          // Skip .
          pos += 1
          versionParts += 1
        }
      }
    }
    versionParts += 1

    if (parts(0) >= 10000) {
      /*
       * PostgreSQL version 1000? I don't think so. We're seeing a version like 90401; return it
       * verbatim, but only if there's nothing else in the version. If there is, treat it as a parse
       * error.
       */
      if (pos == serverVersion.length() && versionParts == 1) {
        return parts(0)
      } else {
        throw new NumberFormatException(
          "First major-version part equal to or greater than 10000 in invalid version string: "
            + serverVersion
        )
      }
    }

    if (versionParts >= 3) {
      if (parts(1) > 99) {
        throw new NumberFormatException(
          "Unsupported second part of major version > 99 in invalid version string: "
            + serverVersion
        )
      }
      if (parts(2) > 99) {
        throw new NumberFormatException(
          "Unsupported second part of minor version > 99 in invalid version string: "
            + serverVersion
        )
      }
      return (parts(0) * 100 + parts(1)) * 100 + parts(2)
    }
    if (versionParts == 2) {
      if (parts(0) >= 10) {
        return parts(0) * 100 * 100 + parts(1)
      }
      if (parts(1) > 99) {
        throw new NumberFormatException(
          "Unsupported second part of major version > 99 in invalid version string: "
            + serverVersion
        )
      }
      return (parts(0) * 100 + parts(1)) * 100
    }
    if (versionParts == 1) {
      if (parts(0) >= 10) {
        return parts(0) * 100 * 100
      }
    }
    0
  }
}
