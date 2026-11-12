/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

enum EscapeSyntaxCallMode(private val v: String) {
  case SELECT extends EscapeSyntaxCallMode("select")
  case CALL_IF_NO_RETURN extends EscapeSyntaxCallMode("callIfNoReturn")
  case CALL extends EscapeSyntaxCallMode("call")

  def value(): String = v
}

object EscapeSyntaxCallMode {
  def of(mode: String): EscapeSyntaxCallMode = {
    val all = EscapeSyntaxCallMode.values
    var i = 0
    while (i < all.length) {
      if (all(i).v == mode) return all(i)
      i += 1
    }
    SELECT
  }
}
