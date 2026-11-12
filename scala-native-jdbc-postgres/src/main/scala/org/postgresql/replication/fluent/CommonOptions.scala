/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.replication.fluent

import org.postgresql.replication.LogSequenceNumber

trait CommonOptions {
  def getSlotName(): String | Null
  def getStartLSNPosition(): LogSequenceNumber
  def getStatusInterval(): Int
  def getAutomaticFlush(): Boolean
}
