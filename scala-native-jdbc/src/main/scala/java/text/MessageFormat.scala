/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.text

class MessageFormat(private val pattern: String) extends Format {
  def format(
      arguments: scala.Array[AnyRef],
      result: StringBuffer,
      pos: FieldPosition
  ): StringBuffer = {
    result.append(MessageFormat.format(pattern, arguments*))
    result
  }

  def format(
      source: AnyRef,
      toAppendTo: StringBuffer,
      pos: FieldPosition
  ): StringBuffer = {
    source match {
      case args: scala.Array[AnyRef] => format(args, toAppendTo, pos)
      case _                         => toAppendTo.append(source.toString)
    }
    toAppendTo
  }

  def parseObject(source: String, pos: ParsePosition): AnyRef = null
}

object MessageFormat {
  def format(pattern: String, arguments: Array[AnyRef]): String =
    format(pattern, arguments.toIndexedSeq*)

  def format(pattern: String, arguments: AnyRef*): String = {
    val sb = new StringBuilder()
    var i = 0
    val len = pattern.length()
    while (i < len) {
      val c = pattern.charAt(i)
      if (c == '{' && i + 1 < len) {
        val end = pattern.indexOf('}', i + 1)
        if (end > i) {
          val spec = pattern.substring(i + 1, end)
          // Extract just the argument index (before any comma for format type)
          val commaIdx = spec.indexOf(',')
          val indexStr =
            if (commaIdx >= 0) spec.substring(0, commaIdx).trim()
            else spec.trim()
          try {
            val idx = indexStr.toInt
            if (idx >= 0 && idx < arguments.length) {
              sb.append(
                if (arguments(idx) != null) arguments(idx).toString else "null"
              )
            } else {
              sb.append(pattern.substring(i, end + 1))
            }
          } catch {
            case _: NumberFormatException =>
              sb.append(pattern.substring(i, end + 1))
          }
          i = end + 1
        } else {
          sb.append(c)
          i += 1
        }
      } else if (c == '\'' && i + 1 < len) {
        if (pattern.charAt(i + 1) == '\'') {
          sb.append('\'')
          i += 2
        } else {
          val end = pattern.indexOf('\'', i + 1)
          if (end > i) {
            sb.append(pattern.substring(i + 1, end))
            i = end + 1
          } else {
            sb.append(pattern.substring(i + 1))
            i = len
          }
        }
      } else {
        sb.append(c)
        i += 1
      }
    }
    sb.toString()
  }
}
