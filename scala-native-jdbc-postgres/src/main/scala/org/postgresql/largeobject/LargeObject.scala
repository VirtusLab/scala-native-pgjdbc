/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.largeobject

import org.postgresql.core.BaseConnection
import org.postgresql.fastpath.{Fastpath, FastpathArg}
import org.postgresql.util.{ByteStreamWriter, PSQLException, PSQLState}

import java.io.{IOException, InputStream, OutputStream}
import java.sql.SQLException

/** This class provides the basic methods required to run the interface, plus a
  * pair of methods that provide InputStream and OutputStream classes for this
  * object.
  *
  * Normally, client code would use the getAsciiStream, getBinaryStream, or
  * getUnicodeStream methods in ResultSet, or setAsciiStream, setBinaryStream,
  * or setUnicodeStream methods in PreparedStatement to access Large Objects.
  *
  * However, sometimes lower level access to Large Objects are required, that
  * are not supported by the JDBC specification.
  *
  * Refer to org.postgresql.largeobject.LargeObjectManager on how to gain access
  * to a Large Object, or how to create one.
  *
  * @see
  *   org.postgresql.largeobject.LargeObjectManager
  */
// Java: the constructors are protected (visible to the package and to subclasses).
class LargeObject protected[largeobject] (
    private val fp: Fastpath, // Fastpath API to use
    private val oid: Long, // OID of this object
    private val mode: Int, // read/write mode of this object
    conn0: BaseConnection | Null,
    commitOnClose0: Boolean
) extends AutoCloseable {

  private var conn: BaseConnection | Null = null // Only initialized when open a LOB with CommitOnClose
  private val commitOnClose: Boolean = // Only initialized when open a LOB with CommitOnClose
    if (commitOnClose0) {
      this.conn = conn0
      true
    } else {
      false
    }

  private val fd: Int = { // the descriptor of the open large object
    val args = new Array[FastpathArg](2)
    args(0) = Fastpath.createOIDArg(oid)
    args(1) = new FastpathArg(mode)
    fp.getInteger("lo_open", args)
  }

  private var os: BlobOutputStream | Null = null // The current output stream

  private var closed: Boolean = false // true when we are closed

  /** This opens a large object.
    *
    * @param fp
    *   FastPath API for the connection to use
    * @param oid
    *   of the Large Object to open
    * @param mode
    *   Mode of opening the large object (defined in LargeObjectManager)
    * @throws SQLException
    *   if a database-access error occurs.
    */
  protected[largeobject] def this(fp: Fastpath, oid: Long, mode: Int) =
    this(fp, oid, mode, null, false)

  @throws[SQLException]
  def copy(): LargeObject = new LargeObject(fp, oid, mode)

  /** @return
    *   the OID of this LargeObject
    * @deprecated
    *   As of 8.3, replaced by getLongOID()
    */
  @deprecated("As of 8.3, replaced by getLongOID()", "8.3")
  def getOID(): Int = oid.toInt

  /** @return
    *   the OID of this LargeObject
    */
  def getLongOID(): Long = oid

  /** This method closes the object. You must not call methods in this object
    * after this is called.
    *
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  override def close(): Unit = {
    if (!closed) {
      // flush any open output streams
      if (os != null) {
        try {
          // we can't call os.close() otherwise we go into an infinite loop!
          os.nn.flush()
        } catch {
          case ioe: IOException =>
            throw new PSQLException(
              "Exception flushing output stream",
              PSQLState.DATA_ERROR,
              ioe
            )
        } finally {
          os = null
        }
      }

      // finally close
      val args = new Array[FastpathArg](1)
      args(0) = new FastpathArg(fd)
      fp.fastpath("lo_close", args) // true here as we dont care!!
      closed = true
      val c = this.conn
      if (this.commitOnClose && c != null) {
        c.commit()
      }
    }
  }

  /** Reads some data from the object, and return as a byte[] array.
    *
    * @param len
    *   number of bytes to read
    * @return
    *   byte[] array containing data read
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def read(len: Int): Array[Byte] = {
    val args = new Array[FastpathArg](2)
    args(0) = new FastpathArg(fd)
    args(1) = new FastpathArg(len)
    val bytes = fp.getData("loread", args)
    if (bytes == null) LargeObject.EMPTY_BYTE_ARRAY
    else bytes
  }

  /** Reads some data from the object into an existing array.
    *
    * @param buf
    *   destination array
    * @param off
    *   offset within array
    * @param len
    *   number of bytes to read
    * @return
    *   the number of bytes actually read
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def read(buf: Array[Byte], off: Int, len: Int): Int = {
    val b = read(len)
    if (b.length == 0) return 0
    val actual = Math.min(len, b.length)
    System.arraycopy(b, 0, buf, off, actual)
    actual
  }

  /** Writes an array to the object.
    *
    * @param buf
    *   array to write
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def write(buf: Array[Byte]): Unit = {
    val args = new Array[FastpathArg](2)
    args(0) = new FastpathArg(fd)
    args(1) = new FastpathArg(buf)
    fp.fastpath("lowrite", args)
  }

  /** Writes some data from an array to the object.
    *
    * @param buf
    *   destination array
    * @param off
    *   offset within array
    * @param len
    *   number of bytes to write
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def write(buf: Array[Byte], off: Int, len: Int): Unit = {
    val args = new Array[FastpathArg](2)
    args(0) = new FastpathArg(fd)
    args(1) = new FastpathArg(buf, off, len)
    fp.fastpath("lowrite", args)
  }

  /** Writes some data from a given writer to the object.
    *
    * @param writer
    *   the source of the data to write
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def write(writer: ByteStreamWriter): Unit = {
    val args = new Array[FastpathArg](2)
    args(0) = new FastpathArg(fd)
    args(1) = FastpathArg.of(writer)
    fp.fastpath("lowrite", args)
  }

  /** Sets the current position within the object.
    *
    * @param pos
    *   position within object
    * @param ref
    *   Either SEEK_SET, SEEK_CUR or SEEK_END
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def seek(pos: Int, ref: Int): Unit = {
    val args = new Array[FastpathArg](3)
    args(0) = new FastpathArg(fd)
    args(1) = new FastpathArg(pos)
    args(2) = new FastpathArg(ref)
    fp.fastpath("lo_lseek", args)
  }

  /** Sets the current position within the object using 64-bit value (9.3+).
    *
    * @param pos
    *   position within object
    * @param ref
    *   Either SEEK_SET, SEEK_CUR or SEEK_END
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def seek64(pos: Long, ref: Int): Unit = {
    val args = new Array[FastpathArg](3)
    args(0) = new FastpathArg(fd)
    args(1) = new FastpathArg(pos)
    args(2) = new FastpathArg(ref)
    fp.fastpath("lo_lseek64", args)
  }

  /** Sets the current position within the object.
    *
    * @param pos
    *   position within object from beginning
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def seek(pos: Int): Unit = seek(pos, LargeObject.SEEK_SET)

  /** @return
    *   the current position within the object
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def tell(): Int = {
    val args = new Array[FastpathArg](1)
    args(0) = new FastpathArg(fd)
    fp.getInteger("lo_tell", args)
  }

  /** @return
    *   the current position within the object
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def tell64(): Long = {
    val args = new Array[FastpathArg](1)
    args(0) = new FastpathArg(fd)
    fp.getLong("lo_tell64", args)
  }

  /** This method is inefficient, as the only way to find out the size of the
    * object is to seek to the end, record the current position, then return to
    * the original position.
    *
    * @return
    *   the size of the large object
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def size(): Int = {
    val cp = tell()
    seek(0, LargeObject.SEEK_END)
    val sz = tell()
    seek(cp, LargeObject.SEEK_SET)
    sz
  }

  /** See size() for information about efficiency.
    *
    * @return
    *   the size of the large object
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def size64(): Long = {
    val cp = tell64()
    seek64(0, LargeObject.SEEK_END)
    val sz = tell64()
    seek64(cp, LargeObject.SEEK_SET)
    sz
  }

  /** Truncates the large object to the given length in bytes.
    *
    * @param len
    *   given length in bytes
    * @throws SQLException
    *   if something goes wrong
    */
  @throws[SQLException]
  def truncate(len: Int): Unit = {
    val args = new Array[FastpathArg](2)
    args(0) = new FastpathArg(fd)
    args(1) = new FastpathArg(len)
    fp.getInteger("lo_truncate", args)
  }

  /** Truncates the large object to the given length in bytes.
    *
    * @param len
    *   given length in bytes
    * @throws SQLException
    *   if something goes wrong
    */
  @throws[SQLException]
  def truncate64(len: Long): Unit = {
    val args = new Array[FastpathArg](2)
    args(0) = new FastpathArg(fd)
    args(1) = new FastpathArg(len)
    fp.getInteger("lo_truncate64", args)
  }

  /** Returns an InputStream from this object.
    *
    * @return
    *   InputStream from this object
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def getInputStream(): InputStream = new BlobInputStream(this)

  /** Returns an InputStream from this object, that will limit the amount of
    * data that is visible.
    *
    * @param limit
    *   maximum number of bytes the resulting stream will serve
    * @return
    *   InputStream from this object
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def getInputStream(limit: Long): InputStream =
    new BlobInputStream(this, BlobInputStream.DEFAULT_MAX_BUFFER_SIZE, limit)

  /** Returns an InputStream from this object, that will limit the amount of
    * data that is visible.
    *
    * @param bufferSize
    *   buffer size for the stream
    * @param limit
    *   maximum number of bytes the resulting stream will serve
    * @return
    *   InputStream from this object
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def getInputStream(bufferSize: Int, limit: Long): InputStream =
    new BlobInputStream(this, bufferSize, limit)

  /** Returns an OutputStream to this object.
    *
    * @return
    *   OutputStream from this object
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def getOutputStream(): OutputStream = {
    if (os == null) {
      os = new BlobOutputStream(this)
    }
    os.nn
  }
}

object LargeObject {

  /** Indicates a seek from the beginning of a file. */
  val SEEK_SET: Int = 0

  /** Indicates a seek from the current position. */
  val SEEK_CUR: Int = 1

  /** Indicates a seek from the end of a file. */
  val SEEK_END: Int = 2

  private val EMPTY_BYTE_ARRAY: Array[Byte] = new Array[Byte](0)
}
