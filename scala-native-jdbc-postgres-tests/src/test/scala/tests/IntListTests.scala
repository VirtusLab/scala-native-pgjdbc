/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.util.IntList

/** Ported from pgjdbc's util/IntListTest.java.
  *
  * Tests [[IntList]].
  */
class IntListTests extends munit.FunSuite:

  test("size") {
    val list = new IntList()
    assertEquals(list.size(), 0)
    list.add(3)
    assertEquals(list.size(), 1)

    for i <- 0 until 48 do
      list.add(i)
    assertEquals(list.size(), 49)

    list.clear()
    assertEquals(list.size(), 0)
  }

  test("get_empty") {
    val list = new IntList()
    intercept[ArrayIndexOutOfBoundsException] { list.get(0) }
  }

  test("get_negative") {
    val list = new IntList()
    list.add(3)
    intercept[ArrayIndexOutOfBoundsException] { list.get(-1) }
  }

  test("get_tooLarge") {
    val list = new IntList()
    list.add(3)
    intercept[ArrayIndexOutOfBoundsException] { list.get(1) }
  }

  test("get") {
    val list = new IntList()
    list.add(3)
    assertEquals(list.get(0), 3)

    for i <- 0 until 1048 do
      list.add(i)

    assertEquals(list.get(0), 3)

    for i <- 0 until 1048 do
      assertEquals(list.get(i + 1), i)

    list.clear()
    list.add(4)
    assertEquals(list.get(0), 4)
  }

  test("toArray") {
    val emptyArray = new IntList().toArray()
    val list = new IntList()
    assert(emptyArray eq list.toArray(), "emptyList.toArray()")

    list.add(45)
    assert(java.util.Arrays.equals(list.toArray(), Array[Int](45)))

    list.clear()
    assert(emptyArray eq list.toArray(), "emptyList.toArray() after clearing the list")

    val expected = new Array[Int](1048)
    for i <- 0 until 1048 do
      list.add(i)
      expected(i) = i
    assert(java.util.Arrays.equals(list.toArray(), expected))
  }

end IntListTests
