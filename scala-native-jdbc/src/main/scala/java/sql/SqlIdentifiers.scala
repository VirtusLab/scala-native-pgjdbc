/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

/** Identifier syntax for the default methods `Statement.enquoteIdentifier` and `Statement.isSimpleIdentifier`. */
private[sql] object SqlIdentifiers {

  /** A simple SQL identifier: a letter, then letters, digits and underscores. */
  val Simple: java.util.regex.Pattern = java.util.regex.Pattern.compile("[\\p{Alpha}][\\p{Alnum}_]*")

  /** An identifier that can be put in double quotes: no double quote and no NUL. */
  val Quotable: java.util.regex.Pattern = java.util.regex.Pattern.compile("[^\u0000\"]+")
}
