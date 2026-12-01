/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import java.io.IOException

import scala.util.boundary
import scala.util.boundary.break

/** Predicts encoding for error messages based on some heuristics.
  *
  *   1. For certain languages, it is known how "FATAL" is translated
  *   1. For Japanese, several common words are hardcoded
  *   1. Then try various LATIN encodings
  */
class EncodingPredictor

object EncodingPredictor {

  /** In certain cases the encoding is not known for sure (e.g. before
    * authentication). In such cases, backend might send messages in "native to
    * database" encoding, thus pgjdbc has to guess the encoding nad
    */
  class DecodeResult private[core] (
      val result: String,
      val encoding: String | Null // JVM name
  )

  private[core] class Translation private[core] (
      val fatalText: String | Null,
      private[EncodingPredictor] val texts: Array[String] | Null,
      val language: String,
      encodingsArgs: String*
  ) {
    val encodings: Array[String] = encodingsArgs.toArray
  }

  private val FATAL_TRANSLATIONS: Array[Translation] =
    Array[Translation](
      new Translation("ВАЖНО", null, "ru", "WIN", "ALT", "KOI8"),
      new Translation("致命错误", null, "zh_CN", "EUC_CN", "GBK", "BIG5"),
      new Translation("KATASTROFALNY", null, "pl", "LATIN2"),
      new Translation("FATALE", null, "it", "LATIN1", "LATIN9"),
      new Translation(
        "FATAL",
        Array[String](
          "は存在しません" /* ~ does not exist */,
          "ロール" /* ~ role */,
          "ユーザ" /* ~ user */
        ),
        "ja",
        "EUC_JP",
        "SJIS"
      ),
      new Translation(
        null,
        null,
        "fr/de/es/pt_BR",
        "LATIN1",
        "LATIN3",
        "LATIN4",
        "LATIN5",
        "LATIN7",
        "LATIN9"
      )
    )

  def decode(bytes: Array[Byte], offset: Int, length: Int): DecodeResult | Null = {
    val defaultEncoding: Encoding = Encoding.defaultEncoding()
    // Scala Native: index loops, and the body of the inner loop in tryEncoding, where `continue` is a null result
    // and `return` a non-null one. The direct port used `for` closures and nested boundaries, where every break
    // throws boundary.Break, and on Native a throw runs the system unwinder
    // (docs/benchmark-results/2026-11-21-cpu.md).
    var result: DecodeResult | Null = null
    var t = 0
    while (result == null && t < FATAL_TRANSLATIONS.length) {
      val tr = FATAL_TRANSLATIONS(t)
      var e = 0
      while (result == null && e < tr.encodings.length) {
        result = tryEncoding(tr, tr.encodings(e), defaultEncoding, bytes, offset, length)
        e += 1
      }
      t += 1
    }
    result
  }

  /** One iteration of [[decode]]'s inner loop: `null` where pgjdbc `continue`s, the result where it returns. */
  private def tryEncoding(
      tr: Translation,
      encoding: String,
      defaultEncoding: Encoding,
      bytes: Array[Byte],
      offset: Int,
      length: Int
  ): DecodeResult | Null = {
    val encoder: Encoding = Encoding.getDatabaseEncoding(encoding)
    if (encoder eq defaultEncoding) {
      null
    }
    // If there is a translation for "FATAL", then try typical encodings for that language
    else if (tr.fatalText != null && !containsFatal(tr, encoder, bytes, offset, length)) {
      null
    }
    // No idea how to tell Japanese from Latin languages, thus just hard-code certain Japanese words
    else if (tr.texts != null && !containsAnyText(tr, encoder, bytes, offset, length)) {
      // Error message does not have key parts, will try other encodings
      null
    } else {
      try {
        val decoded: String = encoder.decode(bytes, offset, length)
        if (decoded.indexOf(65533) != -1) {
          // bad character in string, try another encoding
          null
        } else {
          new DecodeResult(decoded, encoder.name())
        }
      } catch {
        case e: IOException =>
          // do not care
          null
      }
    }
  }

  /** The `tr.fatalText != null` block of pgjdbc's loop: false where it `continue`s. */
  private def containsFatal(
      tr: Translation,
      encoder: Encoding,
      bytes: Array[Byte],
      offset: Int,
      length: Int
  ): Boolean = {
    var encoded: Array[Byte] | Null = null
    try {
      val tmp: Array[Byte] = encoder.encode(tr.fatalText.nn)
      encoded = new Array[Byte](tmp.length + 2)
      encoded(0) = 'S'.toByte
      encoded(encoded.length - 1) = 0
      System.arraycopy(tmp, 0, encoded, 1, tmp.length)
    } catch {
      case e: IOException =>
        encoded = null // should not happen
    }
    encoded != null && arrayContains(bytes, offset, length, encoded, 0, encoded.length)
  }

  /** The `tr.texts != null` block of pgjdbc's loop: its `foundOne`. */
  private def containsAnyText(
      tr: Translation,
      encoder: Encoding,
      bytes: Array[Byte],
      offset: Int,
      length: Int
  ): Boolean = {
    val texts = tr.texts.nn
    var foundOne = false
    var k = 0
    while (!foundOne && k < texts.length) {
      try {
        val textBytes: Array[Byte] = encoder.encode(texts(k))
        if (arrayContains(bytes, offset, length, textBytes, 0, textBytes.length)) {
          foundOne = true
        }
      } catch {
        case e: IOException =>
        // do not care, will try other encodings
      }
      k += 1
    }
    foundOne
  }

  private def arrayContains(
      first: Array[Byte],
      firstOffset: Int,
      firstLength: Int,
      second: Array[Byte],
      secondOffset: Int,
      secondLength: Int
  ): Boolean = {
    boundary[Boolean] {
      if (firstLength < secondLength) {
        break(false)
      }

      var i = 0
      while (i < firstLength) {
        while (i < firstLength && first(firstOffset + i) != second(secondOffset)) {
          // find the first matching byte
          i += 1
        }

        var j = 1
        while (j < secondLength && first(firstOffset + i + j) == second(secondOffset + j)) {
          // compare arrays
          j += 1
        }
        if (j == secondLength) {
          break(true)
        }
        i += 1
      }
      false
    }
  }
}
