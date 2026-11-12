/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

// TODO: stub - implement full encoding prediction in Wave 4 (PGStream)
// Only DecodeResult is needed now for ServerErrorMessage API compatibility.
object EncodingPredictor {

  class DecodeResult(val result: String, val encoding: String | Null) {
    def this(result: String) = this(result, null)
  }

  def decode(bytes: Array[Byte], offset: Int, length: Int): DecodeResult |
    Null = null
}
