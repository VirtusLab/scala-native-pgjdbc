/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

/** Optimised byte[] to number parser. */
object NumberParser {

  private val FAST_NUMBER_FAILED: NumberFormatException =
    new NumberFormatException() {
      override def fillInStackTrace(): Throwable = this
    }

  private val MAX_LONG_DIV_TEN: Long = java.lang.Long.MAX_VALUE / 10L

  /** Optimised byte[] to number parser. This code does not handle null values,
    * so the caller must do checkResultSet and handle null values prior to
    * calling this function. Fraction part is discarded.
    *
    * @param bytes
    *   integer represented as a sequence of ASCII bytes
    * @return
    *   The parsed number.
    * @throws NumberFormatException
    *   If the number is invalid or out of range for fast parsing. The value
    *   must then be parsed by another (less optimised) method.
    */
  @throws[NumberFormatException]
  def getFastLong(bytes: Array[Byte], minVal: Long, maxVal: Long): Long = {
    val len = bytes.length
    if (len == 0) {
      throw FAST_NUMBER_FAILED
    }

    val neg = bytes(0) == '-'

    var `val`: Long = 0L
    var start = if (neg) 1 else 0
    var done = false
    while (!done && start < len) {
      var b = bytes(start); start += 1
      if (b < '0' || b > '9') {
        if (b == '.') {
          if ((neg && len == 2) || (!neg && len == 1)) {
            // we have to check that string is not "." or "-."
            throw FAST_NUMBER_FAILED
          }
          // check that the rest of the buffer contains only digits
          while (start < len) {
            b = bytes(start); start += 1
            if (b < '0' || b > '9') {
              throw FAST_NUMBER_FAILED
            }
          }
          done = true
        } else {
          throw FAST_NUMBER_FAILED
        }
      } else {
        if (`val` <= MAX_LONG_DIV_TEN) {
          `val` *= 10L
          `val` += (b - '0').toLong
        } else {
          throw FAST_NUMBER_FAILED
        }
      }
    }

    if (`val` < 0) {
      // It is possible to get overflow in two situations:
      // 1. for MIN_VALUE, because abs(MIN_VALUE)=MAX_VALUE+1. In this situation thanks to
      //    complement arithmetic we got correct result and shouldn't do anything with it.
      // 2. for incorrect string, representing a number greater than MAX_VALUE, for example
      //    "9223372036854775809", it this case we have to throw exception
      if (!(neg && `val` == java.lang.Long.MIN_VALUE)) {
        throw FAST_NUMBER_FAILED
      }
    } else if (neg) {
      `val` = -`val`
    }

    if (`val` < minVal || `val` > maxVal) {
      throw FAST_NUMBER_FAILED
    }
    `val`
  }
}
