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
import org.postgresql.replication.{
  LogSequenceNumber,
  PGReplicationStream,
  ReplicationType
}
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.sql.SQLException
import java.util.Date
import java.util.concurrent.TimeUnit
import java.util.logging.{Level, Logger}

class V3PGReplicationStream(
    private val copyDual: CopyDual,
    startLSN: LogSequenceNumber,
    updateIntervalMs: Long,
    private val automaticFlush: Boolean,
    private val replicationType: ReplicationType
) extends PGReplicationStream {

  private val updateInterval: Long =
    updateIntervalMs * V3PGReplicationStream.NANOS_PER_MILLISECOND
  private var lastStatusUpdate: Long = System
    .nanoTime() - (updateIntervalMs * V3PGReplicationStream.NANOS_PER_MILLISECOND)
  private var closeFlag: Boolean = false

  private var lastServerLSN: LogSequenceNumber = LogSequenceNumber.INVALID_LSN
  @volatile private var lastReceiveLSN0: LogSequenceNumber = startLSN
  @volatile private var lastAppliedLSN0: LogSequenceNumber =
    LogSequenceNumber.INVALID_LSN
  @volatile private var lastFlushedLSN0: LogSequenceNumber =
    LogSequenceNumber.INVALID_LSN
  @volatile private var startOfLastMessageLSN: LogSequenceNumber =
    LogSequenceNumber.INVALID_LSN
  @volatile private var explicitlyFlushedLSN: LogSequenceNumber =
    LogSequenceNumber.INVALID_LSN

  @throws[SQLException]
  override def read(): ByteBuffer | Null = {
    checkClose()
    var payload: ByteBuffer | Null = null
    while (payload == null && copyDual.isActive()) {
      payload = readInternal(true)
    }
    payload
  }

  @throws[SQLException]
  override def readPending(): ByteBuffer | Null = {
    checkClose()
    readInternal(false)
  }

  override def getLastReceiveLSN(): LogSequenceNumber = lastReceiveLSN0

  override def getLastFlushedLSN(): LogSequenceNumber = lastFlushedLSN0

  override def getLastAppliedLSN(): LogSequenceNumber = lastAppliedLSN0

  override def setFlushedLSN(flushed: LogSequenceNumber): Unit = {
    this.lastFlushedLSN0 = flushed
  }

  override def setAppliedLSN(applied: LogSequenceNumber): Unit = {
    this.lastAppliedLSN0 = applied
  }

  @throws[SQLException]
  override def forceUpdateStatus(): Unit = {
    checkClose()
    updateStatusInternal(
      lastReceiveLSN0,
      lastFlushedLSN0,
      lastAppliedLSN0,
      true
    )
  }

  override def isClosed(): Boolean = closeFlag || !copyDual.isActive()

  @throws[SQLException]
  private def readInternal(block: Boolean): ByteBuffer | Null = {
    var updateStatusRequired = false
    while (copyDual.isActive()) {
      val buffer = receiveNextData(block)

      if (updateStatusRequired || isTimeUpdate()) {
        timeUpdateStatus()
      }

      if (buffer == null) return null

      val code = buffer.get()
      code.toChar match {
        case 'k' => // KeepAlive message
          updateStatusRequired = processKeepAliveMessage(buffer)
          updateStatusRequired |= updateInterval == 0
        case 'w' => // XLogData
          return processXLogData(buffer)
        case _ =>
          throw new PSQLException(
            GT.tr(
              "Unexpected packet type during replication: {0}",
              Integer.toString(code)
            ),
            PSQLState.PROTOCOL_VIOLATION
          )
      }
    }
    null
  }

  @throws[SQLException]
  private def receiveNextData(block: Boolean): ByteBuffer | Null = {
    try {
      val message = copyDual.readFromCopy(block)
      if (message != null) ByteBuffer.wrap(message) else null
    } catch {
      case e: PSQLException =>
        if (e.getCause().isInstanceOf[SocketTimeoutException]) null
        else throw e
    }
  }

  private def isTimeUpdate(): Boolean = {
    if (updateInterval == 0) return false
    val diff = System.nanoTime() - lastStatusUpdate
    diff >= updateInterval
  }

  @throws[SQLException]
  private def timeUpdateStatus(): Unit = {
    updateStatusInternal(
      lastReceiveLSN0,
      lastFlushedLSN0,
      lastAppliedLSN0,
      false
    )
  }

  @throws[SQLException]
  private def updateStatusInternal(
      received: LogSequenceNumber,
      flushed: LogSequenceNumber,
      applied: LogSequenceNumber,
      replyRequired: Boolean
  ): Unit = {
    val reply = prepareUpdateStatus(received, flushed, applied, replyRequired)
    copyDual.writeToCopy(reply, 0, reply.length)
    copyDual.flushCopy()
    explicitlyFlushedLSN = flushed
    lastStatusUpdate = System.nanoTime()
  }

  private def prepareUpdateStatus(
      received: LogSequenceNumber,
      flushed: LogSequenceNumber,
      applied: LogSequenceNumber,
      replyRequired: Boolean
  ): Array[Byte] = {
    val byteBuffer = ByteBuffer.allocate(1 + 8 + 8 + 8 + 8 + 1)
    val now = System.currentTimeMillis()
    val systemClock = TimeUnit.MICROSECONDS.convert(
      now - V3PGReplicationStream.POSTGRES_EPOCH_2000_01_01,
      TimeUnit.MILLISECONDS
    )

    if (V3PGReplicationStream.LOGGER.isLoggable(Level.FINEST)) {
      val clock = new Date(now)
      V3PGReplicationStream.LOGGER.log(
        Level.FINEST,
        " FE=> StandbyStatusUpdate(received: {0}, flushed: {1}, applied: {2}, clock: {3})",
        Array[AnyRef](
          received.asString(),
          flushed.asString(),
          applied.asString(),
          clock
        )
      )
    }

    byteBuffer.put('r'.toByte)
    byteBuffer.putLong(received.asLong())
    byteBuffer.putLong(flushed.asLong())
    byteBuffer.putLong(applied.asLong())
    byteBuffer.putLong(systemClock)
    if (replyRequired) byteBuffer.put(1.toByte)
    else
      byteBuffer.put(
        if (received == LogSequenceNumber.INVALID_LSN) 1.toByte else 0.toByte
      )

    lastStatusUpdate = now
    byteBuffer.array()
  }

  private def processKeepAliveMessage(buffer: ByteBuffer): Boolean = {
    lastServerLSN = LogSequenceNumber.valueOf(buffer.getLong())
    if (lastServerLSN.asLong() > lastReceiveLSN0.asLong()) {
      lastReceiveLSN0 = lastServerLSN
    }
    if (
      automaticFlush && explicitlyFlushedLSN.asLong() >= startOfLastMessageLSN
        .asLong()
      && lastServerLSN.asLong() > explicitlyFlushedLSN.asLong()
      && lastServerLSN.asLong() > lastFlushedLSN0.asLong()
    ) {
      lastFlushedLSN0 = lastServerLSN
    }

    val lastServerClock = buffer.getLong()
    val replyRequired = buffer.get() != 0

    if (V3PGReplicationStream.LOGGER.isLoggable(Level.FINEST)) {
      val clockTime = new Date(
        TimeUnit.MILLISECONDS.convert(lastServerClock, TimeUnit.MICROSECONDS)
          + V3PGReplicationStream.POSTGRES_EPOCH_2000_01_01
      )
      V3PGReplicationStream.LOGGER.log(
        Level.FINEST,
        "  <=BE Keepalive(lastServerWal: {0}, clock: {1} needReply: {2})",
        Array[AnyRef](
          lastServerLSN.asString(),
          clockTime,
          replyRequired.asInstanceOf[AnyRef]
        )
      )
    }

    replyRequired
  }

  private def processXLogData(buffer: ByteBuffer): ByteBuffer = {
    val startLsn = buffer.getLong()
    startOfLastMessageLSN = LogSequenceNumber.valueOf(startLsn)
    lastServerLSN = LogSequenceNumber.valueOf(buffer.getLong())
    val systemClock = buffer.getLong()

    if (replicationType == ReplicationType.LOGICAL) {
      lastReceiveLSN0 = LogSequenceNumber.valueOf(startLsn)
    } else if (replicationType == ReplicationType.PHYSICAL) {
      val payloadSize = buffer.limit() - buffer.position()
      lastReceiveLSN0 = LogSequenceNumber.valueOf(startLsn + payloadSize)
    }

    if (V3PGReplicationStream.LOGGER.isLoggable(Level.FINEST)) {
      V3PGReplicationStream.LOGGER.log(
        Level.FINEST,
        "  <=BE XLogData(currWal: {0}, lastServerWal: {1}, clock: {2})",
        Array[AnyRef](
          lastReceiveLSN0.asString(),
          lastServerLSN.asString(),
          systemClock.asInstanceOf[AnyRef]
        )
      )
    }

    buffer.slice()
  }

  @throws[PSQLException]
  private def checkClose(): Unit = {
    if (isClosed()) {
      throw new PSQLException(
        GT.tr("This replication stream has been closed."),
        PSQLState.CONNECTION_DOES_NOT_EXIST
      )
    }
  }

  @throws[SQLException]
  override def close(): Unit = {
    if (isClosed()) return
    V3PGReplicationStream.LOGGER.log(Level.FINEST, " FE=> StopReplication")
    copyDual.endCopy()
    closeFlag = true
  }
}

object V3PGReplicationStream {
  private val LOGGER = Logger.getLogger(classOf[V3PGReplicationStream].getName)
  val POSTGRES_EPOCH_2000_01_01: Long = 946684800000L
  private val NANOS_PER_MILLISECOND: Long = 1000000L
}
