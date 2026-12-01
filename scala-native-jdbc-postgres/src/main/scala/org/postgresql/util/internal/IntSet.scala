/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util.internal

import java.util.{BitSet, Collection, HashSet, Set as JSet}

/** Read-optimized `Set` for storing [[org.postgresql.core.Oid]] values. Note:
  * the set does not support nullable values.
  */
final class IntSet {

  /** Contains values outside [0..MAX_OID_TO_STORE_IN_BITSET] range. This field
    * is null if bitSet contains all the values.
    */
  private var set: JSet[Integer] | Null = null

  /** Contains values in range of [0..MAX_OID_TO_STORE_IN_BITSET].
    */
  private val bitSet: BitSet = new BitSet()

  /** Clears the contents of the set.
    */
  def clear(): Unit = {
    set = null
    bitSet.clear()
  }

  /** Adds all the values to the set.
    * @param values
    *   set of values to add
    */
  def addAll(values: Collection[? <: Integer]): Unit = {
    val it = values.iterator()
    while (it.hasNext()) {
      // Java auto-unboxing: a null element throws NullPointerException
      add(it.next().intValue())
    }
  }

  /** Adds a single value to the set.
    *
    * @param value
    *   value to add
    * @return
    *   true if the set did not already contain the specified value
    */
  def add(value: Int): Boolean = {
    if (value >= 0 && value <= IntSet.MAX_OID_TO_STORE_IN_BITSET) {
      val contains = bitSet.get(value)
      if (!contains) {
        bitSet.set(value)
        true
      } else {
        false
      }
    } else {
      val current = this.set
      val target: JSet[Integer] =
        if (current == null) {
          val created = new HashSet[Integer]()
          this.set = created
          created
        } else {
          current
        }
      target.add(Integer.valueOf(value))
    }
  }

  /** Removes a value from the set.
    * @param value
    *   value to remove
    * @return
    *   true if the element was
    */
  def remove(value: Int): Boolean = {
    if (value >= 0 && value <= IntSet.MAX_OID_TO_STORE_IN_BITSET) {
      val contains = bitSet.get(value)
      if (contains) {
        bitSet.clear(value)
        true
      } else {
        false
      }
    } else {
      val current = this.set
      current != null && current.remove(Integer.valueOf(value))
    }
  }

  /** Checks if a given value belongs to the set.
    * @param value
    *   value to check
    * @return
    *   true if the value belons to the set
    */
  def contains(value: Int): Boolean = {
    if (value >= 0 && value <= IntSet.MAX_OID_TO_STORE_IN_BITSET) {
      bitSet.get(value)
    } else {
      val current = this.set
      current != null && current.contains(Integer.valueOf(value))
    }
  }

  /** Returns a mutable snapshot of the values stored in the current set.
    * @return
    *   a mutable snapshot of the values stored in the current set
    */
  def toMutableSet(): JSet[Integer] = {
    val current = this.set
    val result: JSet[Integer] = new HashSet[Integer](
      ((bitSet.cardinality() + (if (current != null) current.size() else 0)) /
        0.75f).toInt
    )
    if (current != null) {
      result.addAll(current)
    }
    bitSet.stream().forEach(v => result.add(Integer.valueOf(v)))
    result
  }
}

object IntSet {

  /** Maximal Oid that will bs stored in `BitSet`. If Oid exceeds this value,
    * then it will be stored in `Set<Int>` only. In theory, Oids can be up to
    * 32bit, so we want to limit per-connection memory utilization. Allow
    * `BitSet` to consume up to 8KiB (one for send and one for receive).
    */
  private val MAX_OID_TO_STORE_IN_BITSET: Int = 8192 * 8
}
