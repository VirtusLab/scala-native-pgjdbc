/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

import java.nio.CharBuffer

import com.ongres.scram.common.util.Preconditions.checkNotNull

/** Utility to remove non-printable characters from the US-ASCII String.
  */
private[common] object UsAsciiUtils {

  /** Removes non-printable characters from the US-ASCII String.
    *
    * @param value
    *   The original String
    * @return
    *   The possibly modified String, without non-printable US-ASCII characters.
    * @throws IllegalArgumentException
    *   If the String is null or contains non US-ASCII characters.
    */
  def toPrintable(value: Array[Char]): Array[Char] = {
    checkNotNull(value, "value")
    val charBuffer = CharBuffer.allocate(value.length)
    for (ch <- value) {
      if (ch >= 127) {
        throw new IllegalArgumentException(
          "value contains character '" + ch + "' which is non US-ASCII"
        )
      } else if (ch >= 32) {
        charBuffer.put(ch)
      }
    }
    // Flip the buffer to prepare for reading
    charBuffer.flip()
    val charArray = new Array[Char](charBuffer.remaining())
    charBuffer.get(charArray)
    charArray
  }

  /** Removes non-printable characters from the US-ASCII String.
    *
    * @param value
    *   The original String
    * @return
    *   The possibly modified String, without non-printable US-ASCII characters.
    * @throws IllegalArgumentException
    *   If the String is null or contains non US-ASCII characters.
    */
  def toPrintable(value: String): String = {
    val charArray = checkNotNull(value, "value").toCharArray()
    new String(toPrintable(charArray))
  }

}
