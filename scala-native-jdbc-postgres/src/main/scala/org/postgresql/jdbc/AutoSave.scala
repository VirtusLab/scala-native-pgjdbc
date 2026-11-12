/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import java.util.Locale

enum AutoSave(val value: String) extends java.lang.Enum[AutoSave] {
  case NEVER extends AutoSave("never")
  case ALWAYS extends AutoSave("always")
  case CONSERVATIVE extends AutoSave("conservative")
}

object AutoSave {
  def of(value: String): AutoSave =
    AutoSave.valueOf(value.toUpperCase(Locale.ROOT))
}
