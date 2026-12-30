/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

class Tuple private (
    private[core] val data: Array[Array[Byte] | Null],
    private val forUpdate: Boolean
) {

  def this(length: Int) = this(new Array[Array[Byte] | Null](length), true)

  def this(data: Array[Array[Byte] | Null]) = this(data, false)

  def fieldCount(): Int = data.length

  def length(): Int = {
    var len = 0
    for (field <- data) {
      if (field != null) len += field.length
    }
    len
  }

  def get(index: Int): Array[Byte] | Null = data(index)

  def updateableCopy(): Tuple = copy(true)

  def readOnlyCopy(): Tuple = copy(false)

  private def copy(forUpdate: Boolean): Tuple = {
    val dataCopy = new Array[Array[Byte] | Null](data.length)
    System.arraycopy(data, 0, dataCopy, 0, data.length)
    new Tuple(dataCopy, forUpdate)
  }

  def set(index: Int, fieldData: Array[Byte] | Null): Unit = {
    if (!forUpdate) {
      throw new IllegalArgumentException("Attempted to write to readonly tuple")
    }
    data(index) = fieldData
  }
}
