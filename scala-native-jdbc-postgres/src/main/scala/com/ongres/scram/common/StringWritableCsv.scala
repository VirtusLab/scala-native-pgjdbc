/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

import java.util.Arrays

import com.ongres.scram.common.util.Preconditions
import com.ongres.scram.common.util.Preconditions.checkNotNull

/** Helper class to generate Comma Separated Values of StringWritables.
  */
private[common] object StringWritableCsv {

  /** Write a sequence of StringWritableCsv to a StringBuffer. Null
    * StringWritables are not printed, but separator is still used. Separator is
    * a comma (',')
    *
    * @param sb
    *   The sb to write to
    * @param values
    *   Zero or more attribute-value pairs to write
    * @return
    *   The same sb, with data filled in (if any)
    * @throws IllegalArgumentException
    *   If sb is null
    */
  def writeTo(
      sb: java.lang.StringBuilder,
      values: StringWritable*
  ): java.lang.StringBuilder = {
    checkNotNull(sb, "sb")
    if (null == values || values.length == 0) {
      sb
    } else {
      if (null != values(0)) {
        Preconditions.castNonNull(values(0)).writeTo(sb)
      }
      var i = 1
      while (i < values.length) {
        sb.append(',')
        if (null != values(i)) {
          Preconditions.castNonNull(values(i)).writeTo(sb)
        }
        i += 1
      }

      sb
    }
  }

  /** Parse a String with a StringWritableCsv into its composing Strings
    * represented as Strings. No validation is performed on the individual
    * attribute-values returned.
    *
    * @param value
    *   The String with the set of attribute-values
    * @param n
    *   Number of entries to return (entries will be null of there were not
    *   enough). 0 means unlimited
    * @param offset
    *   How many entries to skip before start returning
    * @return
    *   An array of Strings which represent the individual attribute-values
    * @throws IllegalArgumentException
    *   If value is null or either n or offset are negative
    */
  def parseFrom(value: String, n: Int, offset: Int): Array[String] = {
    checkNotNull(value, "value")
    if (n < 0 || offset < 0) {
      throw new IllegalArgumentException("Limit and offset have to be >= 0")
    }

    if (value.isEmpty()) {
      new Array[String](0)
    } else {
      val split = value.split(",", -1)
      if (split.length < offset) {
        throw new IllegalArgumentException(
          "Not enough items for the given offset"
        )
      }

      Arrays.copyOfRange(
        split,
        offset,
        (if (n == 0) split.length else n) + offset
      )
    }
  }

  /** Parse a String with a StringWritableCsv into its composing Strings
    * represented as Strings. No validation is performed on the individual
    * attribute-values returned. Elements are returned starting from the first
    * available attribute-value.
    *
    * @param value
    *   The String with the set of attribute-values
    * @param n
    *   Number of entries to return (entries will be null of there were not
    *   enough). 0 means unlimited
    * @return
    *   An array of Strings which represent the individual attribute-values
    * @throws IllegalArgumentException
    *   If value is null or n is negative
    */
  def parseFrom(value: String, n: Int): Array[String] = {
    parseFrom(value, n, 0)
  }

  /** Parse a String with a StringWritableCsv into its composing Strings
    * represented as Strings. No validation is performed on the individual
    * attribute-values returned. All the available attribute-values will be
    * returned.
    *
    * @param value
    *   The String with the set of attribute-values
    * @return
    *   An array of Strings which represent the individual attribute-values
    * @throws IllegalArgumentException
    *   If value is null
    */
  def parseFrom(value: String): Array[String] = {
    parseFrom(value, 0, 0)
  }

}
