/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.io.UnsupportedEncodingException
import java.net.{URLDecoder, URLEncoder}

/** This class helps with URL encoding and decoding. UTF-8 encoding is used by
  * default to make encoding consistent across the driver, and encoding might be
  * changed via `postgresql.url.encoding` property.
  *
  * Note: this should not be used outside of PostgreSQL source, this is not a
  * public API of the driver.
  */
object URLCoder {
  private val ENCODING_FOR_URL: String =
    System.getProperty("postgresql.url.encoding", "UTF-8")

  /** Decodes `x-www-form-urlencoded` string into Java string.
    *
    * @param encoded
    *   encoded value
    * @return
    *   decoded value
    */
  def decode(encoded: String): String = {
    try URLDecoder.decode(encoded, ENCODING_FOR_URL)
    catch {
      case e: UnsupportedEncodingException =>
        throw new IllegalStateException(
          "Unable to decode URL entry via " + ENCODING_FOR_URL + ". This should not happen",
          e
        )
    }
  }

  /** Encodes Java string into `x-www-form-urlencoded` format.
    *
    * @param plain
    *   input value
    * @return
    *   encoded value
    */
  def encode(plain: String): String = {
    try URLEncoder.encode(plain, "UTF-8")
    catch {
      case e: UnsupportedEncodingException =>
        throw new IllegalStateException(
          "Unable to encode URL entry via " + ENCODING_FOR_URL + ". This should not happen",
          e
        )
    }
  }
}
