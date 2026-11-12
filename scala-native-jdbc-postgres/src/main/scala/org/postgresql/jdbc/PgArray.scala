/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.core.BaseConnection

import java.sql.{Array => SQLArray}

/** PostgreSQL JDBC Array implementation.
  *
  * Wave 5.7f Phase A skeleton (upgraded from 5.7e forward-decl). Mirrors vendor
  * constructors from
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/jdbc/PgArray.java`.
  *
  * Kept `abstract` in Phase A — Phase E ports the real decoding logic.
  */
abstract class PgArray protected (
    val connection: BaseConnection,
    val oid: Int,
    var fieldString: String | Null,
    var fieldBytes: Array[Byte] | Null
) extends SQLArray {

  def this(connection: BaseConnection, oid: Int, fieldString: String | Null) =
    this(connection, oid, fieldString, null)

  def this(
      connection: BaseConnection,
      oid: Int,
      fieldBytes: Array[Byte] | Null
  ) =
    this(connection, oid, null, fieldBytes)
}

object PgArray {

  /** Quotes an array element, preserving the 5.7e helper used by
    * `ArrayEncoding`.
    */
  def escapeArrayElement(b: StringBuilder, s: String): Unit = {
    b.append('"')
    var j = 0
    while (j < s.length) {
      val c = s.charAt(j)
      if (c == '"' || c == '\\') {
        b.append('\\')
      }
      b.append(c)
      j += 1
    }
    b.append('"')
  }
}
