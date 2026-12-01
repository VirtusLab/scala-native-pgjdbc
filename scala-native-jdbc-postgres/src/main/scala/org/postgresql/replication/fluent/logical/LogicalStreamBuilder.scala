/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication.fluent.logical

import org.postgresql.replication.LogSequenceNumber
import org.postgresql.replication.PGReplicationStream
import org.postgresql.replication.fluent.AbstractStreamBuilder

import java.sql.SQLException
import java.util.Properties

class LogicalStreamBuilder(
    private val startCallback: StartLogicalReplicationCallback
) extends AbstractStreamBuilder[ChainedLogicalStreamBuilder]
    with ChainedLogicalStreamBuilder
    with LogicalReplicationOptions {

  private val slotOptions: Properties = new Properties()

  override protected def self(): ChainedLogicalStreamBuilder = this

  @throws[SQLException]
  override def start(): PGReplicationStream =
    startCallback.start(this)

  override def getSlotName(): String | Null = slotName

  override def withStartPosition(
      lsn: LogSequenceNumber
  ): ChainedLogicalStreamBuilder = {
    startPosition = lsn
    this
  }

  override def withSlotOption(
      optionName: String,
      optionValue: Boolean
  ): ChainedLogicalStreamBuilder = {
    slotOptions.setProperty(optionName, String.valueOf(optionValue))
    this
  }

  override def withSlotOption(
      optionName: String,
      optionValue: Int
  ): ChainedLogicalStreamBuilder = {
    slotOptions.setProperty(optionName, String.valueOf(optionValue))
    this
  }

  override def withSlotOption(
      optionName: String,
      optionValue: String
  ): ChainedLogicalStreamBuilder = {
    slotOptions.setProperty(optionName, optionValue)
    this
  }

  override def withSlotOptions(
      options: Properties
  ): ChainedLogicalStreamBuilder = {
    val names = options.stringPropertyNames()
    val it = names.iterator()
    while (it.hasNext()) {
      val propertyName = it.next()
      slotOptions.setProperty(
        propertyName,
        options.getProperty(propertyName).nn
      )
    }
    this
  }

  override def getStartLSNPosition(): LogSequenceNumber = startPosition

  override def getSlotOptions(): Properties = slotOptions

  override def getStatusInterval(): Int = statusIntervalMs

  override def getAutomaticFlush(): Boolean = automaticFlush
}
