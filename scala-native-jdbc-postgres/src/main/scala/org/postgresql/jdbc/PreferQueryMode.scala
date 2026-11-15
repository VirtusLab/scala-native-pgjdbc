/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import scala.util.boundary
import scala.util.boundary.break

/** Specifies which mode is used to execute queries to database: simple means ('Q' execute, no parse, no bind, text mode only),
  * extended means always use bind/execute messages, extendedForPrepared means extended for prepared statements only.
  *
  * <p>Note: this is for debugging purposes only.</p>
  *
  * @see org.postgresql.PGProperty#PREFER_QUERY_MODE
  */
enum PreferQueryMode(private val _value: String) extends java.lang.Enum[PreferQueryMode] {
  case SIMPLE extends PreferQueryMode("simple")
  case EXTENDED_FOR_PREPARED extends PreferQueryMode("extendedForPrepared")
  case EXTENDED extends PreferQueryMode("extended")
  case EXTENDED_CACHE_EVERYTHING extends PreferQueryMode("extendedCacheEverything")

  def value(): String = _value
}

object PreferQueryMode {
  def of(mode: String): PreferQueryMode = boundary {
    for (preferQueryMode <- values) {
      if (preferQueryMode._value.equals(mode)) {
        break(preferQueryMode)
      }
    }
    EXTENDED
  }
}
