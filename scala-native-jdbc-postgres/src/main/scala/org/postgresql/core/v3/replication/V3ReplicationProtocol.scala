/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3.replication

import org.postgresql.copy.CopyDual
import org.postgresql.core.{PGStream, QueryExecutor, ReplicationProtocol}
import org.postgresql.replication.{PGReplicationStream, ReplicationType}
import org.postgresql.replication.fluent.CommonOptions
import org.postgresql.replication.fluent.logical.LogicalReplicationOptions
import org.postgresql.replication.fluent.physical.PhysicalReplicationOptions
import org.postgresql.util.{GT, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.io.IOException
import java.sql.SQLException
import java.util.Properties
import java.util.logging.{Level, Logger}

class V3ReplicationProtocol(
    private val queryExecutor: QueryExecutor,
    private val pgStream: PGStream
) extends ReplicationProtocol {

  @throws[SQLException]
  override def startLogical(
      options: LogicalReplicationOptions
  ): PGReplicationStream = {
    val query = V3ReplicationProtocol.createStartLogicalQuery(options)
    initializeReplication(query, options, ReplicationType.LOGICAL)
  }

  @throws[SQLException]
  override def startPhysical(
      options: PhysicalReplicationOptions
  ): PGReplicationStream = {
    val query = V3ReplicationProtocol.createStartPhysicalQuery(options)
    initializeReplication(query, options, ReplicationType.PHYSICAL)
  }

  @throws[SQLException]
  private def initializeReplication(
      query: String,
      options: CommonOptions,
      replicationType: ReplicationType
  ): PGReplicationStream = {
    V3ReplicationProtocol.LOGGER.log(
      Level.FINEST,
      " FE=> StartReplication(query: {0})",
      query
    )

    configureSocketTimeout(options)
    val copyDual = queryExecutor.startCopy(query, true).asInstanceOf[CopyDual]

    new V3PGReplicationStream(
      castNonNull(copyDual),
      options.getStartLSNPosition(),
      options.getStatusInterval(),
      options.getAutomaticFlush(),
      replicationType
    )
  }

  @throws[PSQLException]
  private def configureSocketTimeout(options: CommonOptions): Unit = {
    if (options.getStatusInterval() != 0) {
      try {
        val previousTimeOut = pgStream.getSocket().getSoTimeout()

        val minimalTimeOut =
          if (previousTimeOut > 0) {
            Math.min(previousTimeOut, options.getStatusInterval())
          } else {
            options.getStatusInterval()
          }

        pgStream.getSocket().setSoTimeout(minimalTimeOut)
        // Use blocking 1ms reads for `available()` checks
        pgStream.setMinStreamAvailableCheckDelay(0)
      } catch {
        case ioe: IOException =>
          throw new PSQLException(
            GT.tr("The connection attempt failed."),
            PSQLState.CONNECTION_UNABLE_TO_CONNECT,
            ioe
          )
      }
    }
  }
}

object V3ReplicationProtocol {
  private val LOGGER = Logger.getLogger(classOf[V3ReplicationProtocol].getName)

  /** START_REPLICATION [SLOT slot_name] [PHYSICAL] XXX/XXX.
    */
  private def createStartPhysicalQuery(
      options: PhysicalReplicationOptions
  ): String = {
    val builder = new StringBuilder()
    builder.append("START_REPLICATION")

    if (options.getSlotName() != null) {
      builder.append(" SLOT ").append(options.getSlotName())
    }

    builder
      .append(" PHYSICAL ")
      .append(options.getStartLSNPosition().asString())
    builder.toString()
  }

  /** START_REPLICATION SLOT slot_name LOGICAL XXX/XXX [ ( option_name
    * [option_value] [, ... ] ) ]
    */
  private def createStartLogicalQuery(
      options: LogicalReplicationOptions
  ): String = {
    val builder = new StringBuilder()
    builder
      .append("START_REPLICATION SLOT ")
      .append(options.getSlotName())
      .append(" LOGICAL ")
      .append(options.getStartLSNPosition().asString())

    val slotOptions = options.getSlotOptions()
    if (slotOptions.isEmpty()) {
      builder.toString()
    } else {
      // todo replace on java 8
      builder.append(" (")
      var isFirst = true
      val names = slotOptions.stringPropertyNames().iterator()
      while (names.hasNext()) {
        val name = names.next()
        if (isFirst) {
          isFirst = false
        } else {
          builder.append(", ")
        }
        builder
          .append('"')
          .append(name)
          .append('"')
          .append(" ")
          .append('\'')
          .append(slotOptions.getProperty(name))
          .append('\'')
      }
      builder.append(")")

      builder.toString()
    }
  }
}
