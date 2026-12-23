/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

import org.virtuslab.jdbc.postgres.internal.Normalizer
import org.virtuslab.jdbc.postgres.internal.Normalizer.Form

/** Our Normalizer over bundled utf8proc must match the JDK's java.text.Normalizer. */
class NormalizerShimTest extends munit.FunSuite {

  test("four forms") {
    assertEquals(Normalizer.normalize("ﬁ", Form.NFKC), "fi")
    assertEquals(Normalizer.normalize("ﬁ", Form.NFC), "ﬁ")
    assertEquals(Normalizer.normalize("é", Form.NFD), "é")
    assertEquals(Normalizer.normalize("é", Form.NFC), "é")
    assertEquals(Normalizer.normalize("Ⅸ", Form.NFKD), "IX")
    assertEquals(Normalizer.normalize("Å", Form.NFKD), "Å")
  }

  test("ASCII and empty input unchanged") {
    assertEquals(Normalizer.normalize("user", Form.NFKC), "user")
    assertEquals(Normalizer.normalize("", Form.NFKC), "")
  }

  test("supplementary characters") {
    assertEquals(Normalizer.normalize("𝐀", Form.NFKC), "A")
    assertEquals(Normalizer.normalize("x😀", Form.NFKC), "x😀")
  }

  test("embedded NUL is kept") {
    assertEquals(Normalizer.normalize("a\u0000ﬁ", Form.NFKC), "a\u0000fi")
    assertEquals(Normalizer.normalize("\u0000é", Form.NFD), "\u0000é")
  }

  test("unpaired surrogates pass through unchanged") {
    assertEquals(Normalizer.normalize("\uD800ﬁ", Form.NFKC), "\uD800fi")
    assertEquals(Normalizer.normalize("ﬁ\uDC00", Form.NFKC), "fi\uDC00")
    // no composition across the surrogate
    assertEquals(Normalizer.normalize("e\uD800́", Form.NFC), "e\uD800́")
  }

  test("CharBuffer input") {
    val cb = java.nio.CharBuffer.wrap("a\u0000ﬁ".toCharArray())
    assertEquals(Normalizer.normalize(cb, Form.NFKC), "a\u0000fi")
  }

  test("isNormalized") {
    assert(Normalizer.isNormalized("é", Form.NFC))
    assert(!Normalizer.isNormalized("é", Form.NFD))
  }

  test("null arguments") {
    intercept[NullPointerException](Normalizer.normalize(null, Form.NFC))
    intercept[NullPointerException](Normalizer.normalize("a", null))
  }
}
