/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.util.PGtokenizer

/** Ported from pgjdbc's util/PGtokenizerTest.java. */
class PGtokenizerTests extends munit.FunSuite:

  test("tokenize") {
    val pGtokenizer = new PGtokenizer("1,2EC1830300027,1,,", ',')
    assertEquals(pGtokenizer.getSize(), 5)
  }

  test("tokenize2") {
    val pGtokenizer = new PGtokenizer(",,d,\"f(10\",\"(mime,pdf,pdf)\",test,2018-10-11,1010", ',')
    assertEquals(pGtokenizer.getSize(), 8)
  }

  test("tokenize3") {
    val pGtokenizer = new PGtokenizer(",,d,\"f)10\",\"(mime,pdf,pdf)\",test,2018-10-11,1010", ',')
    assertEquals(pGtokenizer.getSize(), 8)
  }

  test("tokenize4") {
    val pGtokenizer = new PGtokenizer(",,d,\"f()10\",\"(mime,pdf,pdf)\",test,2018-10-11,1010", ',')
    assertEquals(pGtokenizer.getSize(), 8)
  }

  test("removePara") {
    val string = PGtokenizer.removePara("(1,2EC1830300027,1,,)")
    assertEquals(string, "1,2EC1830300027,1,,")
  }

end PGtokenizerTests
