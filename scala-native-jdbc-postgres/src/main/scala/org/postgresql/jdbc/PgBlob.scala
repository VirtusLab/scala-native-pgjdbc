/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.BaseConnection
import org.postgresql.largeobject.LargeObject

import java.io.InputStream
import java.sql.{Blob, SQLException}

class PgBlob(conn: BaseConnection, oid: Long)
    extends AbstractBlobClob(conn, oid)
    with Blob {

  @throws[SQLException]
  override def getBinaryStream(pos: Long, length: Long): InputStream = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      val subLO = getLo(false).copy()
      addSubLO(subLO)
      if (pos > Integer.MAX_VALUE) {
        subLO.seek64(pos - 1, LargeObject.SEEK_SET)
      } else {
        subLO.seek((pos.toInt) - 1, LargeObject.SEEK_SET)
      }
      subLO.getInputStream(length)
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def setBytes(pos: Long, bytes: Array[Byte]): Int =
    setBytes(pos, bytes, 0, bytes.length)

  @throws[SQLException]
  override def setBytes(
      pos: Long,
      bytes: Array[Byte],
      offset: Int,
      len: Int
  ): Int = {
    val ignore = lock.obtain()
    try {
      assertPosition(pos)
      getLo(true).seek((pos - 1).toInt)
      getLo(true).write(bytes, offset, len)
      len
    } finally {
      ignore.close()
    }
  }
}
