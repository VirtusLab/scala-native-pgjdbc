/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3.adaptivefetch

class AdaptiveFetchCacheEntry {
  private var size: Int = -1
  private var counter: Int = 0
  private var maximumRowSizeBytes: Int = -1

  def getSize(): Int = size
  def setSize(size: Int): Unit = this.size = size
  def getCounter(): Int = counter
  def setCounter(counter: Int): Unit = this.counter = counter
  def getMaximumRowSizeBytes(): Int = maximumRowSizeBytes
  def setMaximumRowSizeBytes(maximumRowSizeBytes: Int): Unit =
    this.maximumRowSizeBytes = maximumRowSizeBytes
  def incrementCounter(): Unit = counter += 1
  def decrementCounter(): Unit = counter -= 1
}
