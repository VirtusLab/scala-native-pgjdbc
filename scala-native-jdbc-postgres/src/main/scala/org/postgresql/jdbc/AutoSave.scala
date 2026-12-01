/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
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
