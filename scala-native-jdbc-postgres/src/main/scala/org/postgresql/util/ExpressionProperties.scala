/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.postgresql.util.internal.Nullness.castNonNull

import java.util.Properties
import java.util.regex.{Matcher, Pattern}

class ExpressionProperties(defaultProps: Properties*) extends Properties {

  private val defaultsArray: Array[Properties] = defaultProps.toArray

  override def getProperty(key: String): String | Null = {
    val value = getRawPropertyValue(key)
    replaceProperties(value)
  }

  override def getProperty(key: String, defaultValue: String): String = {
    var value = getRawPropertyValue(key)
    if (value == null) {
      value = defaultValue
    }
    val result = replaceProperties(value)
    if (result == null) defaultValue else result
  }

  def getRawPropertyValue(key: String): String | Null = {
    // Scala Native: javalib's Properties.getProperty(key) delegates to the overridable
    // getProperty(key, null), which this class overrides to call back here: infinite recursion.
    // This is the JDK's Properties.getProperty(key), which reads the table directly; the inherited
    // Properties.defaults is always null here (super() is the no-arg constructor), so only the table
    // is read. The call goes through Hashtable.get because javalib's Properties has no `get` of its
    // own while the JDK's does (we compile against the JDK and link against javalib).
    // TODO: fix upstream when proven correct
    val value: String | Null = (this: java.util.Hashtable[AnyRef, AnyRef]).get(key) match {
      case s: String => s
      case _         => null
    }
    if (value != null) {
      value
    } else {
      var found: String | Null = null
      var i = 0
      while (found == null && i < defaultsArray.length) {
        found = defaultsArray(i).getProperty(key)
        i += 1
      }
      found
    }
  }

  private def replaceProperties(value: String | Null): String | Null = {
    if (value == null) return null
    val matcher = ExpressionProperties.EXPRESSION.matcher(value)
    var sb: StringBuffer | Null = null
    while (matcher.find()) {
      if (sb == null) {
        sb = new StringBuffer()
      }
      var propValue = getProperty(castNonNull(matcher.group(1)))
      if (propValue == null) {
        propValue = matcher.group()
      }
      matcher.appendReplacement(sb, Matcher.quoteReplacement(propValue))
    }
    if (sb == null) return value
    matcher.appendTail(sb)
    sb.toString
  }
}

object ExpressionProperties {
  private val EXPRESSION = Pattern.compile("\\$\\{([^}]+)\\}")
}
