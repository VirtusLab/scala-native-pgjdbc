/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

import org.postgresql.geometric.PGpoint
import org.postgresql.util.PGmoney

/** `isNull` is a public field of pgjdbc's PGmoney and PGpoint; here it is a method with a setter. */
class PublicNullFieldTests extends munit.FunSuite:

  test("PGmoney.isNull can be set") {
    val money = new PGmoney(1.5)
    assertEquals(money.getValue(), "$1.5")
    money.isNull = true
    assert(money.isNull())
    assertEquals(money.getValue(), null)
    assertEquals(money, new PGmoney(null: String))
    money.isNull = false
    assertEquals(money.getValue(), "$1.5")
  }

  test("PGpoint.isNull can be set") {
    val point = new PGpoint(1, 2)
    point.isNull = true
    assertEquals(point.getValue(), null)
    point.isNull = false
    assertEquals(point.getValue(), "(1.0,2.0)")
  }
