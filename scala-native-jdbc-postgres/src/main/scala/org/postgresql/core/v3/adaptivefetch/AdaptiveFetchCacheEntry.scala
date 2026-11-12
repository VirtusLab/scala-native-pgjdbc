/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
