/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

import java.nio.charset.StandardCharsets.UTF_8
import java.util.Base64

import com.ongres.saslprep.SASLprep
import com.ongres.scram.common.util.Preconditions.checkNotEmpty
import com.ongres.scram.common.util.Preconditions.checkNotNull
import com.ongres.stringprep.Profile

/** Class with static methods that provide support for converting to/from
  * salNames.
  *
  * @see
  *   <a href="https://tools.ietf.org/html/rfc5802#section-7">[RFC5802] Section
  *   7: Formal Syntax</a>
  */
private[common] object ScramStringFormatting {

  val SASL_PREP: Profile = new SASLprep()

  /** Given a value-safe-char (normalized UTF-8 String), return one where
    * characters ',' and '=' are represented by '=2C' or '=3D', respectively.
    *
    * @param value
    *   The value to convert so saslName
    * @return
    *   The saslName, with caracter escaped (if any)
    */
  def toSaslName(value: String): String = {
    if (value.isEmpty()) {
      value
    } else {
      val originalChars = SASL_PREP.prepareQuery(value.toCharArray())

      var comma = 0
      var equal = 0
      // Fast path
      for (c <- originalChars) {
        if (',' == c) {
          comma += 1
        } else if ('=' == c) {
          equal += 1
        }
      }
      if (comma == 0 && equal == 0) {
        new String(originalChars)
      } else {
        // Replace chars
        val saslChars =
          new Array[Char](originalChars.length + comma * 2 + equal * 2)
        var i = 0
        for (c <- originalChars) {
          if (',' == c) {
            saslChars(i) = '='; i += 1
            saslChars(i) = '2'; i += 1
            saslChars(i) = 'C'; i += 1
          } else if ('=' == c) {
            saslChars(i) = '='; i += 1
            saslChars(i) = '3'; i += 1
            saslChars(i) = 'D'; i += 1
          } else {
            saslChars(i) = c; i += 1
          }
        }

        new String(saslChars)
      }
    }
  }

  /** Given a saslName, return a non-escaped String.
    *
    * @param value
    *   The saslName
    * @return
    *   The saslName, unescaped
    * @throws IllegalArgumentException
    *   If a ',' character is present, or a '=' not followed by either '2C' or
    *   '3D'
    */
  def fromSaslName(value: String): String = {
    if (null == value || value.isEmpty()) {
      value
    } else {
      var equal = 0
      val orig = value.toCharArray()

      // Fast path
      var i = 0
      while (i < orig.length) {
        if (orig(i) == ',') {
          throw new IllegalArgumentException(
            "Invalid ',' character present in saslName"
          )
        }
        if (orig(i) == '=') {
          equal += 1
          if (i + 2 > orig.length - 1) {
            throw new IllegalArgumentException(
              "Invalid '=' character present in saslName"
            )
          }
          if (
            !((orig(i + 1) == '2' && orig(i + 2) == 'C')
              || (orig(i + 1) == '3' && orig(i + 2) == 'D'))
          ) {
            throw new IllegalArgumentException(
              "Invalid char '=" + orig(i + 1) + orig(
                i + 2
              ) + "' found in saslName"
            )
          }
        }
        i += 1
      }
      if (equal == 0) {
        value
      } else {
        // Replace characters
        val replaced = new Array[Char](orig.length - equal * 2)

        var r = 0
        var o = 0
        while (r < replaced.length) {
          if ('=' == orig(o)) {
            if (orig(o + 1) == '2' && orig(o + 2) == 'C') {
              replaced(r) = ','
            } else if (orig(o + 1) == '3' && orig(o + 2) == 'D') {
              replaced(r) = '='
            }
            o += 3
          } else {
            replaced(r) = orig(o)
            o += 1
          }
          r += 1
        }

        new String(replaced)
      }
    }
  }

  def base64Encode(value: Array[Byte]): String = {
    checkNotNull(value, "value")
    new String(Base64.getEncoder().encode(value), UTF_8)
  }

  def base64Decode(value: String): Array[Byte] = {
    checkNotEmpty(value, "value")
    Base64.getDecoder().decode(value.getBytes(UTF_8))
  }

}
