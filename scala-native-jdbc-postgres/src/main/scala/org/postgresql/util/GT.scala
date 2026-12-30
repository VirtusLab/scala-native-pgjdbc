/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.text.MessageFormat
import java.util.{MissingResourceException, ResourceBundle}

object GT {

  private val _gt = new GT()
  private val noargs = Array.empty[AnyRef]

  def tr(message: String, args: AnyRef*): String =
    _gt.translate(message, if (args.isEmpty) null else args.toArray)
}

private class GT {

  // Scala Native: javalib's ResourceBundle has no getBundle (scala-native#5338) and pgjdbc's translations
  // (org.postgresql.translation.messages_*) are not ported, so there is no bundle and messages stay
  // untranslated, as with pgjdbc when getBundle throws MissingResourceException. Shadowing ResourceBundle
  // does not work in users' builds: javalib precedes this library on their classpath.
  private val bundle: ResourceBundle | Null = null

  def translate(message: String, args: Array[AnyRef]): String = {
    var msg = message
    if (bundle != null && msg != null) {
      try {
        msg = bundle.nn.getString(msg)
      } catch {
        case _: MissingResourceException => // use untranslated
      }
    }

    val actualArgs = if (args == null) GT.noargs else args

    if (msg != null) {
      msg = MessageFormat.format(msg, actualArgs: _*)
    }

    msg
  }
}
