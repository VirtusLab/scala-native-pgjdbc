/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.Driver
import org.postgresql.core.BaseConnection
import org.postgresql.largeobject.LargeObject

import java.io.{InputStream, InputStreamReader, OutputStream, Reader, Writer}
import java.nio.charset.Charset
import java.sql.{Clob, SQLException}

class PgClob(conn: BaseConnection, oid: Long)
    extends AbstractBlobClob(conn, oid)
    with Clob {

  @throws[SQLException]
  override def getCharacterStream(pos: Long, length: Long): Reader = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      throw Driver.notImplemented(
        this.getClass,
        "getCharacterStream(long, long)"
      )
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def setString(pos: Long, str: String): Int = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      throw Driver.notImplemented(this.getClass, "setString(long,str)")
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def setString(pos: Long, str: String, offset: Int, len: Int): Int = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      throw Driver.notImplemented(
        this.getClass,
        "setString(long,String,int,int)"
      )
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def setAsciiStream(pos: Long): OutputStream = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      throw Driver.notImplemented(this.getClass, "setAsciiStream(long)")
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def setCharacterStream(pos: Long): Writer = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      throw Driver.notImplemented(this.getClass, "setCharacterStream(long)")
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def getAsciiStream(): InputStream =
    getBinaryStream()

  @throws[SQLException]
  override def getCharacterStream(): Reader = {
    val ignore = lock.obtain()
    try {
      val connectionCharset = Charset.forName(conn.getEncoding().name())
      new InputStreamReader(getBinaryStream(), connectionCharset)
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def getSubString(i: Long, j: Int): String = {
    val ignore = lock.obtain()
    try {
      assertPosition(i, j.toLong)
      val lo = getLo(false)
      lo.seek(i.toInt - 1)
      val connectionCharset = Charset.forName(conn.getEncoding().name())
      new String(lo.read(j), connectionCharset)
    } finally {
      ignore.close()
    }
  }

  /** For now, this is not implemented.
    */
  @throws[SQLException]
  override def position(pattern: String, start: Long): Long = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      throw Driver.notImplemented(this.getClass, "position(String,long)")
    } finally {
      ignore.close()
    }
  }

  /** This should be simply passing the byte value of the pattern Blob.
    */
  @throws[SQLException]
  override def position(pattern: Clob, start: Long): Long = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      throw Driver.notImplemented(this.getClass, "position(Clob,start)")
    } finally {
      ignore.close()
    }
  }
}
