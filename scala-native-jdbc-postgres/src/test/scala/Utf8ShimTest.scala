/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

import munit.FunSuite

import java.nio.charset.StandardCharsets.UTF_8

/** Checks the niocharset.UTF_8 shadow in the core module: malformed input is replaced the way
  * the JDK replaces it (javalib 0.5.12 turned a truncated E0 80 into a single U+FFFD).
  */
class Utf8ShimTest extends FunSuite {

  private def decode(bytes: Int*): String = new String(bytes.map(_.toByte).toArray, UTF_8)
  private val R = "�"

  test("truncated or overlong prefixes give one replacement per byte") {
    assertEquals(decode(0xe0), R)
    assertEquals(decode(0xe0, 0x80), R * 2)
    assertEquals(decode(0xf0), R)
    assertEquals(decode(0xf0, 0x80), R * 2)
    assertEquals(decode(0xf0, 0x80, 0x80), R * 3)
    assertEquals(decode(0xf4, 0x90), R * 2)
    assertEquals(decode(0xf5, 0x80), R * 2)
    assertEquals(decode(0xe0, 0x80, 0x41), R * 2 + "A")
  }

  test("a valid but truncated prefix is one replacement, as on the JDK") {
    assertEquals(decode(0xe2, 0x82), R)
    assertEquals(decode(0xf0, 0x9f, 0x98), R)
    assertEquals(decode(0x41, 0xe2, 0x82), "A" + R)
  }

  test("valid sequences still decode") {
    assertEquals(decode(0x41, 0xc3, 0xa9, 0xe2, 0x82, 0xac), "Aé€")
    assertEquals(decode(0xf0, 0x9f, 0x98, 0x80), "😀")
    assertEquals(decode(0xf4, 0x8f, 0xbf, 0xbf), "􏿿")
    assertEquals(decode(0xed, 0xa0, 0x80), R) // encoded surrogate: one replacement, as on the JDK
  }
}
