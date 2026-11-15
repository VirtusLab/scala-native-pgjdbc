/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package com.ongres

import com.ongres.saslprep.SASLprep
import com.ongres.stringprep.Stringprep

/** SASLprep (RFC 4013) over the ported OnGres stringprep library. */
class SASLprepSuite extends munit.FunSuite {

  private val saslPrep = new SASLprep()

  // RFC 4013, section 3 "Examples"
  test("RFC 4013 #1: SOFT HYPHEN mapped to nothing") {
    assertEquals(saslPrep.prepareStored("I­X"), "IX")
  }

  test("RFC 4013 #2: no transformation") {
    assertEquals(saslPrep.prepareStored("user"), "user")
  }

  test("RFC 4013 #3: case preserved, will not match #2") {
    assertEquals(saslPrep.prepareStored("USER"), "USER")
  }

  test("RFC 4013 #4: output is NFKC, input in ISO 8859-1") {
    assertEquals(saslPrep.prepareStored("ª"), "a")
  }

  test("RFC 4013 #5: output is NFKC, will match #1") {
    assertEquals(saslPrep.prepareStored("Ⅸ"), "IX")
  }

  test("RFC 4013 #6: error - prohibited character") {
    val e =
      intercept[IllegalArgumentException](saslPrep.prepareStored("\u0007"))
    assertEquals(e.getMessage, "Prohibited ASCII control \"0x0007\"")
  }

  test("RFC 4013 #7: error - check bidi") {
    val e = intercept[IllegalArgumentException](saslPrep.prepareStored("ا1"))
    assertEquals(
      e.getMessage,
      "RandALCat character is not the first and the last character"
    )
  }

  test("non-ASCII space mapped to SPACE") {
    assertEquals(saslPrep.prepareQuery("a b"), "a b")
  }

  test(
    "unassigned code points: allowed in queries, rejected in stored strings"
  ) {
    assertEquals(saslPrep.prepareQuery("aȡ"), "aȡ")
    val e = intercept[IllegalArgumentException](saslPrep.prepareStored("aȡ"))
    assertEquals(e.getMessage, "Unassigned code point \"0x0221\"")
  }

  test("RandALCat and LCat mixed") {
    val e =
      intercept[IllegalArgumentException](saslPrep.prepareStored("اaا"))
    assertEquals(e.getMessage, "Prohibited string with RandALCat and LCat")
  }

  test("empty input is returned as is") {
    assertEquals(saslPrep.prepareStored(""), "")
  }

  test("Stringprep.getProvider resolves SASLprep") {
    val p = Stringprep.getProvider("SASLprep")
    assert(p.isInstanceOf[SASLprep])
    assertEquals(p.prepareStored("I­X"), "IX")
  }

  test("Stringprep.getProvider rejects unknown and null names") {
    val e =
      intercept[IllegalArgumentException](Stringprep.getProvider("nameprep"))
    assertEquals(e.getMessage, "No provider found for: nameprep")
    val npe = intercept[NullPointerException](Stringprep.getProvider(null))
    assertEquals(npe.getMessage, "The profile name must not be null")
  }

  test("embedded NUL survives NFKC and is rejected as an ASCII control") {
    val e =
      intercept[IllegalArgumentException](saslPrep.prepareStored("a\u0000b"))
    assertEquals(e.getMessage, "Prohibited ASCII control \"0x0000\"")
  }

  test("unpaired surrogate survives NFKC and is rejected") {
    val e =
      intercept[IllegalArgumentException](saslPrep.prepareStored("a\uD800b"))
    assertEquals(e.getMessage, "Prohibited surrogate code point \"0xD800\"")
  }

  test("POSTGRESQL_PREPARATION falls back to the raw value on NUL and surrogates") {
    import com.ongres.scram.common.StringPreparation
    for (raw <- Seq("ab\u0000cd", "\u0000x", "a\uD800b")) {
      assertEquals(
        new String(StringPreparation.POSTGRESQL_PREPARATION.normalize(raw.toCharArray())),
        raw
      )
    }
  }

}
