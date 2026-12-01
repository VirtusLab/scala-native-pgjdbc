/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.{BaseConnection, ServerVersion}
import org.postgresql.largeobject.{LargeObject, LargeObjectManager}
import org.postgresql.util.{GT, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.io.{InputStream, OutputStream}
import java.sql.{Blob, SQLException}
import java.util.ArrayList

/** This class holds all of the methods common to both Blobs and Clobs.
  */
abstract class AbstractBlobClob(
    protected val conn: BaseConnection,
    private val oid: Long
) extends AnyRef {

  private var currentLo: LargeObject | Null = null
  private var currentLoIsWriteable: Boolean = false
  private val support64bit: Boolean = conn.haveMinimumServerVersion(90300)

  /** We create separate LargeObjects for methods that use streams so they won't
    * interfere with each other.
    */
  private var subLOs: ArrayList[LargeObject] | Null =
    new ArrayList[LargeObject]()

  protected final val lock: ResourceLock = new ResourceLock()

  @throws[SQLException]
  def free(): Unit = {
    val ignore = lock.obtain()
    try {
      val lo = currentLo
      if (lo != null) {
        lo.close()
        currentLo = null
        currentLoIsWriteable = false
      }
      val subs = subLOs
      if (subs != null) {
        val it = subs.iterator()
        while (it.hasNext) {
          it.next().close()
        }
      }
      subLOs = null
    } finally {
      ignore.close()
    }
  }

  /** For Blobs this should be in bytes while for Clobs it should be in
    * characters. Since we really haven't figured out how to handle character
    * sets for Clobs the current implementation uses bytes for both Blobs and
    * Clobs.
    */
  @throws[SQLException]
  def truncate(len: Long): Unit = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      if (!conn.haveMinimumServerVersion(ServerVersion.v8_3)) {
        throw new PSQLException(
          GT.tr(
            "Truncation of large objects is only implemented in 8.3 and later servers."
          ),
          PSQLState.NOT_IMPLEMENTED
        )
      }

      if (len < 0) {
        throw new PSQLException(
          GT.tr("Cannot truncate LOB to a negative length."),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
      if (len > Integer.MAX_VALUE) {
        if (support64bit) {
          getLo(true).truncate64(len)
        } else {
          throw new PSQLException(
            GT.tr(
              "PostgreSQL LOBs can only index to: {0}",
              Integer.MAX_VALUE.asInstanceOf[AnyRef]
            ),
            PSQLState.INVALID_PARAMETER_VALUE
          )
        }
      } else {
        getLo(true).truncate(len.toInt)
      }
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  def length(): Long = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      if (support64bit) {
        getLo(false).size64()
      } else {
        getLo(false).size().toLong
      }
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  def getBytes(pos: Long, length: Int): Array[Byte] = {
    val ignore = lock.obtain()
    try {
      assertPosition(pos)
      getLo(false).seek((pos - 1).toInt, LargeObject.SEEK_SET)
      getLo(false).read(length)
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  def getBinaryStream(): InputStream = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      val subLO = getLo(false).copy()
      addSubLO(subLO)
      subLO.seek(0, LargeObject.SEEK_SET)
      subLO.getInputStream()
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  def setBinaryStream(pos: Long): OutputStream = {
    val ignore = lock.obtain()
    try {
      assertPosition(pos)
      val subLO = getLo(true).copy()
      addSubLO(subLO)
      subLO.seek((pos - 1).toInt)
      subLO.getOutputStream()
    } finally {
      ignore.close()
    }
  }

  /** Iterate over the buffer looking for the specified pattern.
    */
  @throws[SQLException]
  def position(pattern: Array[Byte], start: Long): Long = {
    val ignore = lock.obtain()
    try {
      assertPosition(start, pattern.length.toLong)

      var position = 1
      var patternIdx = 0
      var result = -1L
      var tmpPosition = 1

      val i = new LOIterator(start - 1)
      var continue = true
      while (continue && i.hasNext()) {
        val b = i.next()
        if (b == pattern(patternIdx)) {
          if (patternIdx == 0) {
            tmpPosition = position
          }
          patternIdx += 1
          if (patternIdx == pattern.length) {
            result = tmpPosition.toLong
            continue = false
          }
        } else {
          patternIdx = 0
        }
        position += 1
      }

      result
    } finally {
      ignore.close()
    }
  }

  /** Iterates over a large object returning byte values. Will buffer the data
    * from the large object.
    */
  private class LOIterator(start: Long) {
    private val BUFFER_SIZE = 8096
    private val buffer = new Array[Byte](BUFFER_SIZE)
    private var idx = BUFFER_SIZE
    private var numBytes = BUFFER_SIZE

    getLo(false).seek(start.toInt)

    @throws[SQLException]
    def hasNext(): Boolean = {
      if (idx < numBytes) {
        true
      } else {
        numBytes = getLo(false).read(buffer, 0, BUFFER_SIZE)
        idx = 0
        numBytes > 0
      }
    }

    def next(): Byte = {
      val b = buffer(idx)
      idx += 1
      b
    }
  }

  /** This is simply passing the byte value of the pattern Blob.
    */
  @throws[SQLException]
  def position(pattern: Blob, start: Long): Long =
    position(pattern.getBytes(1, pattern.length().toInt), start)

  /** Throws an exception if the pos value exceeds the max value by which the
    * large object API can index.
    */
  @throws[SQLException]
  protected def assertPosition(pos: Long): Unit =
    assertPosition(pos, 0L)

  /** Throws an exception if the pos value exceeds the max value by which the
    * large object API can index.
    */
  @throws[SQLException]
  protected def assertPosition(pos: Long, len: Long): Unit = {
    checkFreed()
    if (pos < 1) {
      throw new PSQLException(
        GT.tr("LOB positioning offsets start at 1."),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    if (pos + len - 1 > Integer.MAX_VALUE) {
      throw new PSQLException(
        GT.tr(
          "PostgreSQL LOBs can only index to: {0}",
          Integer.MAX_VALUE.asInstanceOf[AnyRef]
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
  }

  /** Checks that this LOB hasn't been free()d already.
    */
  @throws[SQLException]
  protected def checkFreed(): Unit = {
    if (subLOs == null) {
      throw new PSQLException(
        GT.tr("free() was called on this LOB previously"),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }
  }

  @throws[SQLException]
  protected def getLo(forWrite: Boolean): LargeObject = {
    val ignore = lock.obtain()
    try {
      var lo = currentLo
      if (lo != null) {
        if (forWrite && !currentLoIsWriteable) {
          // Reopen the stream in read-write, at the same pos.
          val currentPos = lo.tell()

          val lom = conn.getLargeObjectAPI()
          val newLo = lom.open(oid, LargeObjectManager.READWRITE)
          castNonNull(subLOs).add(lo)
          lo = newLo
          currentLo = lo

          if (currentPos != 0) {
            lo.seek(currentPos)
          }
        }

        return lo
      }
      val lom = conn.getLargeObjectAPI()
      lo = lom.open(
        oid,
        if (forWrite) LargeObjectManager.READWRITE else LargeObjectManager.READ
      )
      currentLo = lo
      currentLoIsWriteable = forWrite
      lo
    } finally {
      ignore.close()
    }
  }

  protected def addSubLO(subLO: LargeObject): Unit = {
    castNonNull(subLOs).add(subLO)
  }
}
