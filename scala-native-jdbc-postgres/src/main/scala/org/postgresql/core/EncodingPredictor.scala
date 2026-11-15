/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
    boundary[DecodeResult | Null] { outer ?=>
      for (tr <- FATAL_TRANSLATIONS) {
        for (encoding <- tr.encodings) {
          boundary[Unit] { continue ?=>
            val encoder: Encoding = Encoding.getDatabaseEncoding(encoding)
            if (encoder eq defaultEncoding) {
              break()(using continue)
            }

            // If there is a translation for "FATAL", then try typical encodings for that language
            if (tr.fatalText != null) {
              var encoded: Array[Byte] = null
              try {
                val tmp: Array[Byte] = encoder.encode(tr.fatalText.nn)
                encoded = new Array[Byte](tmp.length + 2)
                encoded(0) = 'S'.toByte
                encoded(encoded.length - 1) = 0
                System.arraycopy(tmp, 0, encoded, 1, tmp.length)
              } catch {
                case e: IOException =>
                  break()(using continue) // should not happen
              }

              if (!arrayContains(bytes, offset, length, encoded, 0, encoded.length)) {
                break()(using continue)
              }
            }

            // No idea how to tell Japanese from Latin languages, thus just hard-code certain Japanese words
            if (tr.texts != null) {
              var foundOne = false
              boundary[Unit] { textsLoop ?=>
                for (text <- tr.texts.nn) {
                  try {
                    val textBytes: Array[Byte] = encoder.encode(text)
                    if (arrayContains(bytes, offset, length, textBytes, 0, textBytes.length)) {
                      foundOne = true
                      break()(using textsLoop)
                    }
                  } catch {
                    case e: IOException =>
                    // do not care, will try other encodings
                  }
                }
              }
              if (!foundOne) {
                // Error message does not have key parts, will try other encodings
                break()(using continue)
              }
            }

            try {
              val decoded: String = encoder.decode(bytes, offset, length)
              if (decoded.indexOf(65533) != -1) {
                // bad character in string, try another encoding
                break()(using continue)
              }
              break(new DecodeResult(decoded, encoder.name()))(using outer)
            } catch {
              case e: IOException =>
              // do not care
            }
          }
        }
      }
      null
    }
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
