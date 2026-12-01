/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

import munit.FunSuite

/** Checks the java.util.Arrays shadow in the core module (javalib 0.5.8's toString was quadratic). */
class ArraysShimTest extends FunSuite {

  test("toString formats like the JDK") {
    assertEquals(java.util.Arrays.toString(Array(1, -2, 3)), "[1, -2, 3]")
    assertEquals(java.util.Arrays.toString(new Array[Int](0)), "[]")
    assertEquals(java.util.Arrays.toString(null: Array[Int]), "null")
    assertEquals(java.util.Arrays.toString(Array('a', 'b')), "[a, b]")
    assertEquals(java.util.Arrays.toString(Array(1.5d, -0.0d)), "[1.5, -0.0]")
    assertEquals(java.util.Arrays.toString(Array[AnyRef]("x", null)), "[x, null]")
    assertEquals(java.util.Arrays.deepToString(Array[AnyRef](Array(1, 2), Array[AnyRef]("y"))), "[[1, 2], [y]]")
  }

  test("toString of a large array is linear") {
    val a = Array.tabulate(200000)(identity)
    val start = System.nanoTime()
    val s = java.util.Arrays.toString(a)
    val ms = (System.nanoTime() - start) / 1000000
    assert(s.startsWith("[0, 1, 2, ") && s.endsWith("199999]"))
    assert(ms < 2000, s"took $ms ms")
  }

  test("other members still work (sort, fill, equals, asList)") {
    val a = Array(3, 1, 2)
    java.util.Arrays.sort(a)
    assertEquals(a.toList, List(1, 2, 3))
    val b = new Array[Int](3)
    java.util.Arrays.fill(b, 7)
    assert(java.util.Arrays.equals(b, Array(7, 7, 7)))
    assertEquals(java.util.Arrays.asList("a", "b").size(), 2)
  }
}
