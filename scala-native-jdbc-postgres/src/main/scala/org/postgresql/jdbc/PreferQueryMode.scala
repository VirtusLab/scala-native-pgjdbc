/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

enum PreferQueryMode(val value: String)
    extends java.lang.Enum[PreferQueryMode] {
  case SIMPLE extends PreferQueryMode("simple")
  case EXTENDED_FOR_PREPARED extends PreferQueryMode("extendedForPrepared")
  case EXTENDED extends PreferQueryMode("extended")
  case EXTENDED_CACHE_EVERYTHING
      extends PreferQueryMode("extendedCacheEverything")
}

object PreferQueryMode {
  def of(mode: String): PreferQueryMode = {
    PreferQueryMode.values
      .find(_.value == mode)
      .getOrElse(PreferQueryMode.EXTENDED)
  }
}
