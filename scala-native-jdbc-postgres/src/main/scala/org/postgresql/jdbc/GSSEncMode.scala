/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.PGProperty
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.util.Properties

enum GSSEncMode(val value: String) {
  case DISABLE extends GSSEncMode("disable")
  case ALLOW extends GSSEncMode("allow")
  case PREFER extends GSSEncMode("prefer")
  case REQUIRE extends GSSEncMode("require")

  def requireEncryption(): Boolean = this.ordinal >= REQUIRE.ordinal
}

object GSSEncMode {
  private val allValues = GSSEncMode.values

  @throws[PSQLException]
  def of(info: Properties): GSSEncMode = {
    val gssEncMode = PGProperty.GSS_ENC_MODE.getOrDefault(info)
    if (gssEncMode == null) return ALLOW
    var i = 0
    while (i < allValues.length) {
      if (allValues(i).value.equalsIgnoreCase(gssEncMode)) return allValues(i)
      i += 1
    }
    throw new PSQLException(
      GT.tr("Invalid gssEncMode value: {0}", gssEncMode.asInstanceOf[AnyRef]),
      PSQLState.CONNECTION_UNABLE_TO_CONNECT
    )
  }
}
