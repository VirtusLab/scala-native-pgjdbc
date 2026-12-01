/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.util.Arrays

final class IntList {
  private var ints: Array[Int] = IntList.EMPTY_INT_ARRAY
  private var _size: Int = 0

  def add(i: Int): Unit = {
    val size = this._size
    ensureCapacity(size)
    ints(size) = i
    this._size = size + 1
  }

  private def ensureCapacity(size: Int): Unit = {
    val length = ints.length
    if (size >= length) {
      val newLength =
        if (length == 0) 8
        else if (length < 1024) length << 1
        else length + (length >> 1)
      ints = Arrays.copyOf(ints, newLength)
    }
  }

  def size(): Int = _size

  def get(i: Int): Int = {
    if (i < 0 || i >= _size) {
      throw new ArrayIndexOutOfBoundsException(s"Index: $i, Size: ${_size}")
    }
    ints(i)
  }

  def clear(): Unit = {
    _size = 0
  }

  def toArray(): Array[Int] = {
    if (_size == 0) IntList.EMPTY_INT_ARRAY
    else Arrays.copyOf(ints, _size)
  }

  override def toString: String = {
    val sb = new StringBuilder("[")
    var i = 0
    while (i < _size) {
      if (i > 0) sb.append(", ")
      sb.append(ints(i))
      i += 1
    }
    sb.append("]")
    sb.toString()
  }
}

object IntList {
  private val EMPTY_INT_ARRAY = new Array[Int](0)
}
