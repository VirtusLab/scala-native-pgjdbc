/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql.rowset.serial

import java.io.{ByteArrayInputStream, InputStream, OutputStream}
import java.sql.{Blob, SQLException}
import java.util.Arrays

/** `javax.sql.rowset.serial.SerialBlob` for Scala Native, whose javalib has no `javax.sql.rowset`
  * (pgjdbc's BlobTest passes one to `PreparedStatement.setBlob`). Written from the Java SE 17 API
  * specification, not from JDK sources: an in-memory copy of a BLOB value, optionally remembering
  * the `Blob` it was built from (only `setBinaryStream` and `free` use it). Methods called after
  * `free()` throw `SerialException`.
  */
class SerialBlob private (private var buf: Array[Byte] | Null, private var blob: Blob | Null)
    extends Blob
    with Serializable
    with Cloneable:

  private var len: Long = if buf == null then 0L else buf.nn.length.toLong
  private val origLen: Long = len

  @throws[SQLException]
  def this(b: Array[Byte]) =
    this(
      { if b == null then throw new SerialException("Cannot instantiate a SerialBlob object with a null byte array"); b.clone() },
      null
    )

  @throws[SQLException]
  def this(blob: Blob) =
    this(
      {
        if blob == null then
          throw new SQLException("Cannot instantiate a SerialBlob object with a null Blob object")
        blob.getBytes(1, blob.length().toInt)
      },
      blob
    )

  private def valid(): Array[Byte] =
    val b = buf
    if b == null then
      throw new SerialException(
        "Error: You cannot call a method on a SerialBlob instance once free() has been called."
      )
    b

  override def getBytes(pos: Long, length: Int): Array[Byte] =
    val b = valid()
    var n = length.toLong
    if n > len then n = len
    if pos < 1 || len - pos < 0 then
      throw new SerialException(
        "Invalid arguments: position cannot be less than 1 or greater than the length of the SerialBlob"
      )
    val start = pos - 1
    if n > len - start then n = len - start
    Arrays.copyOfRange(b, start.toInt, (start + n).toInt)

  override def length(): Long =
    valid()
    len

  override def getBinaryStream(): InputStream =
    val b = valid()
    new ByteArrayInputStream(b, 0, len.toInt)

  override def getBinaryStream(pos: Long, length: Long): InputStream =
    val b = valid()
    if pos < 1 || pos > len then throw new SerialException("Invalid position in BLOB object set")
    if length < 1 || pos + length > len + 1 then
      throw new SerialException("length is < 1 or pos + length > total number of bytes")
    new ByteArrayInputStream(b, (pos - 1).toInt, length.toInt)

  override def position(pattern: Array[Byte], start: Long): Long =
    val b = valid()
    if start < 1 || start > len then -1L
    else
      val n = len.toInt
      val m = pattern.length
      var i = (start - 1).toInt
      var found = -1L
      while found < 0 && i + m <= n do
        var j = 0
        while j < m && b(i + j) == pattern(j) do j += 1
        if j == m then found = (i + 1).toLong
        i += 1
      found

  override def position(pattern: Blob, start: Long): Long =
    valid()
    position(pattern.getBytes(1, pattern.length().toInt), start)

  override def setBytes(pos: Long, bytes: Array[Byte]): Int =
    setBytes(pos, bytes, 0, bytes.length)

  override def setBytes(pos: Long, bytes: Array[Byte], offset: Int, length: Int): Int =
    val b = valid()
    if offset < 0 || offset > bytes.length then
      throw new SerialException("Invalid offset in byte array set")
    if pos < 1 || pos > len then throw new SerialException("Invalid position in BLOB object set")
    if length.toLong > origLen then throw new SerialException("Buffer is not sufficient to hold the value")
    if length + offset > bytes.length then
      throw new SerialException(
        "Invalid OffSet. Cannot have combined offset and length that is greater that the Blob buffer"
      )
    val start = (pos - 1).toInt
    val end = start + length
    val target = if end > b.length then Arrays.copyOf(b, end) else b
    System.arraycopy(bytes, offset, target, start, length)
    buf = target
    if end.toLong > len then len = end.toLong
    length

  override def setBinaryStream(pos: Long): OutputStream =
    valid()
    val underlying = blob
    val out = if underlying == null then null else underlying.setBinaryStream(pos)
    if out == null then
      throw new SerialException(
        "Unsupported operation. SerialBlob cannot return a writable binary stream, unless instantiated with a Blob object that provides a setBinaryStream() implementation"
      )
    out

  override def truncate(length: Long): Unit =
    val b = valid()
    if length > len then throw new SerialException("Length more than what can be truncated")
    else if length.toInt == 0 then
      buf = new Array[Byte](0)
      len = 0L
    else
      buf = Arrays.copyOf(b, length.toInt)
      len = length

  override def free(): Unit =
    if buf != null then
      buf = null
      val underlying = blob
      if underlying != null then underlying.free()
      blob = null

  override def equals(obj: Any): Boolean = obj match
    case that: SerialBlob => (this eq that) || (len == that.len && Arrays.equals(buf, that.buf))
    case _ => false

  override def hashCode(): Int =
    java.util.Objects.hash(Integer.valueOf(Arrays.hashCode(buf)), java.lang.Long.valueOf(len), java.lang.Long.valueOf(origLen))

  override def clone(): Object =
    val b = buf
    val copy = new SerialBlob(if b == null then null else b.clone(), null)
    copy.len = len
    copy
