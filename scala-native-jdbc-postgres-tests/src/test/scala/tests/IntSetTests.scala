/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.core.Oid
import org.postgresql.util.internal.IntSet

import java.util.Arrays

/** Ported from pgjdbc's util/internal/IntSetTest.java.
  *
  * pgjdbc's `intSet` field is fresh per test (JUnit creates one test instance per test); here each
  * test creates its own IntSet.
  */
class IntSetTests extends munit.FunSuite:

  private val values: List[Int] =
    List(Oid.UNSPECIFIED, Oid.INT4, Oid.BYTEA, Oid.VARCHAR, Integer.MIN_VALUE, Integer.MAX_VALUE)

  for oid <- values do
    test(s"empty_contains_no_values[$oid]") {
      val intSet = new IntSet()
      assert(!intSet.contains(oid), "empty intset should not contain oid " + oid)
    }

  for oid <- values do
    test(s"contains_added_value[$oid]") {
      val intSet = new IntSet()
      intSet.add(oid)
      assert(intSet.contains(oid), "intset should contain the oid that was just added: " + oid)
    }

  for oid <- values do
    test(s"clear_removes_elements[$oid]") {
      val intSet = new IntSet()
      intSet.add(oid)
      intSet.clear()
      assert(!intSet.contains(oid), "intset should contain oid " + oid + " after .clear()")
    }

  for oid <- values do
    test(s"compact_does_not_contain_other_values[$oid]") {
      val intSet = new IntSet()
      intSet.add(Oid.INT8)
      intSet.add(Oid.BIT)
      assert(!intSet.contains(oid), "intset contains only INT8 and BIT, so it should not contain oid " + oid)
    }

  for oid <- values do
    test(s"non_compact_does_not_contain_other_values[$oid]") {
      val intSet = new IntSet()
      intSet.add(Oid.INT8)
      intSet.add(Oid.BIT)
      intSet.add(23465234)
      assert(
        !intSet.contains(oid),
        "intset contains only INT8, BIT, and 23465234, so it should not contain oid " + oid
      )
    }

  test("addAll_contains_all_values") {
    val intSet = new IntSet()
    val values = Arrays.asList[Integer](Oid.UNSPECIFIED, Oid.INT4, Oid.BYTEA, Oid.VARCHAR)
    intSet.addAll(values)
    values.forEach { value =>
      assert(intSet.contains(value), "intset should contain oid " + value + " after addAdd(" + values + ")")
    }
  }

  test("addAll_does_not_contains_other_values") {
    val intSet = new IntSet()
    val values = Arrays.asList[Integer](Oid.UNSPECIFIED, Oid.INT4, Oid.BYTEA, Oid.VARCHAR,
      Integer.MIN_VALUE, Integer.MAX_VALUE)
    intSet.addAll(values)
    assert(!intSet.contains(Oid.BIT), "intset should not contain BIT after addAll(" + values + ")")

    assert(!intSet.contains(2736453), "intset should not contain 2736453 after addAll(" + values + ")")

    assert(!intSet.contains(-2736453), "intset should not contain -2736453 after addAll(" + values + ")")
  }

  test("toMutableSet_contains_all_values") {
    val intSet = new IntSet()
    val values = Arrays.asList[Integer](Oid.UNSPECIFIED, Oid.INT4, Oid.BYTEA, Oid.VARCHAR, 24337)
    intSet.addAll(values)
  }

end IntSetTests
