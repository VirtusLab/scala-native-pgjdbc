/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import java.util.Locale

enum AutoSave extends java.lang.Enum[AutoSave] {
  case NEVER, ALWAYS, CONSERVATIVE

  private val _value: String = this.name().toLowerCase(Locale.ROOT)

  def value(): String = _value
}

object AutoSave {
  def of(value: String): AutoSave = {
    val name = value.toUpperCase(Locale.ROOT)
    // Java's Enum.valueOf message (the Scala 3 enum valueOf words it differently)
    values.find(_.name() == name).getOrElse(
      throw new IllegalArgumentException("No enum constant org.postgresql.jdbc.AutoSave." + name)
    )
  }
}
