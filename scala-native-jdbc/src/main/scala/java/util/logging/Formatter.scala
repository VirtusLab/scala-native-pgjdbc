/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

import java.util.MissingResourceException

/** Scala Native port of `java.util.logging.Formatter`.
  *
  * A Formatter provides support for formatting LogRecords.
  */
abstract class Formatter protected () {

  /** Format the given log record and return the formatted string. */
  def format(record: LogRecord): String

  /** Return the header string for a set of formatted records. The base class
    * returns an empty string.
    */
  def getHead(h: Handler): String = ""

  /** Return the tail string for a set of formatted records. The base class
    * returns an empty string.
    */
  def getTail(h: Handler): String = ""

  /** Localize and format the message string from a log record.
    *
    * The message string is first localized to a format string using the
    * record's ResourceBundle. If there are parameters and the format string
    * contains "{0" .. "{9" (a '{' followed by a digit) java.text.MessageFormat
    * is used to format the string; otherwise the format string is returned
    * unchanged.
    */
  def formatMessage(record: LogRecord): String = synchronized {
    var format = record.getMessage()
    val catalog = record.getResourceBundle()
    if (catalog != null) {
      try {
        format = catalog.getString(format)
      } catch {
        case _: MissingResourceException =>
          // Drop through.  Use record message as format
          format = record.getMessage()
      }
    }
    // Do the formatting.
    try {
      val parameters = record.getParameters()
      if (parameters == null || parameters.length == 0) {
        // No parameters.  Just return format string.
        return format
      }
      // Is it a java.text style format?
      // Ideally we could match with
      // Pattern.compile("\\{\\d").matcher(format).find())
      // However the cost is 14% higher, so we cheaply use indexOf
      // and charAt to look for that pattern.
      var index = -1
      val fence = format.length() - 1
      index = format.indexOf('{', index + 1)
      while (index > -1) {
        if (index >= fence) return format
        val digit = format.charAt(index + 1)
        if (digit >= '0' && digit <= '9') {
          // spread explicitly: a bare Array[AnyRef] argument resolves to the
          // shim's `format(String, AnyRef*)` overload as a single argument
          return java.text.MessageFormat.format(
            format,
            parameters.toIndexedSeq*
          )
        }
        index = format.indexOf('{', index + 1)
      }
      format
    } catch {
      case _: Exception =>
        // Formatting failed: use localized format string.
        format
    }
  }
}
