/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql.rowset.serial

import java.io.{CharArrayReader, InputStream, OutputStream, Reader, Writer}
import java.sql.{Clob, SQLException}
import java.util.Arrays

/** `javax.sql.rowset.serial.SerialClob` for Scala Native, whose javalib has no `javax.sql.rowset`
  * (pgjdbc's BlobTest passes one to `PreparedStatement.setClob`). Written from the Java SE 17 API
  * specification, not from JDK sources: an in-memory copy of a CLOB value, optionally remembering
  * the `Clob` it was built from (`getAsciiStream`, `setAsciiStream`, `setCharacterStream` and
  * `free` use it). Methods called after `free()` throw `SerialException`.
  */
class SerialClob private (private var buf: Array[Char] | Null, private var clob: Clob | Null)
    extends Clob
    with Serializable
    with Cloneable:

  private var len: Long = if buf == null then 0L else buf.nn.length.toLong
  private val origLen: Long = len

  @throws[SQLException]
  def this(ch: Array[Char]) =
    this(
      { if ch == null then throw new SerialException("Cannot instantiate a SerialClob object with a null char array"); ch.clone() },
      null
    )

  @throws[SQLException]
  def this(clob: Clob) =
    this(
      {
        if clob == null then
          throw new SQLException("Cannot instantiate a SerialClob object with a null Clob object")
        val n = clob.length().toInt
        val reader = clob.getCharacterStream()
        if reader == null then
          throw new SQLException(
            "Invalid Clob object. The call to getCharacterStream returned null which cannot be serialized."
          )
        val chars = new Array[Char](n)
        try
          var read = 0
          var r = 0
          while read < n && r >= 0 do
            r = reader.read(chars, read, n - read)
            if r > 0 then read += r
        catch
          case e: java.io.IOException =>
            throw new SerialException("SerialClob: " + e.getMessage)
        finally reader.close()
        chars
      },
      clob
    )

  private def valid(): Array[Char] =
    val b = buf
    if b == null then
      throw new SerialException(
        "Error: You cannot call a method on a SerialClob instance once free() has been called."
      )
    b

  override def length(): Long =
    valid()
    len

  override def getCharacterStream(): Reader =
    val b = valid()
    new CharArrayReader(b, 0, len.toInt)

  override def getAsciiStream(): InputStream =
    valid()
    val underlying = clob
    if underlying != null then underlying.getAsciiStream() else null

  override def getSubString(pos: Long, length: Int): String =
    val b = valid()
    if pos < 1 || pos > len then throw new SerialException("Invalid position in SerialClob object set")
    if (pos - 1) + length > len then throw new SerialException("Invalid position and substring length")
    new String(b, (pos - 1).toInt, length)

  override def getCharacterStream(pos: Long, length: Long): Reader =
    val b = valid()
    if pos < 1 || pos > len then throw new SerialException("Invalid position in Clob object set")
    if (pos - 1) + length > len then throw new SerialException("Invalid position and substring length")
    if length <= 0 then throw new SerialException("Invalid length specified")
    new CharArrayReader(b, (pos - 1).toInt, length.toInt)

  override def position(searchStr: String, start: Long): Long =
    val b = valid()
    if start < 1 || start > len then -1L
    else
      val n = len.toInt
      val m = searchStr.length
      var i = (start - 1).toInt
      var found = -1L
      while found < 0 && i + m <= n do
        var j = 0
        while j < m && b(i + j) == searchStr.charAt(j) do j += 1
        if j == m then found = (i + 1).toLong
        i += 1
      found

  override def position(searchStr: Clob, start: Long): Long =
    valid()
    position(searchStr.getSubString(1, searchStr.length().toInt), start)

  override def setString(pos: Long, str: String): Int =
    setString(pos, str, 0, str.length)

  override def setString(pos: Long, str: String, offset: Int, length: Int): Int =
    val b = valid()
    if offset < 0 || offset > str.length then
      throw new SerialException("Invalid offset in String object set")
    if pos < 1 || pos > len then throw new SerialException("Invalid position in Clob object set")
    if length.toLong > origLen then throw new SerialException("Buffer is not sufficient to hold the value")
    if length + offset > str.length then
      throw new SerialException(
        "Invalid OffSet. Cannot have combined offset and length that is greater that the Clob buffer"
      )
    val start = (pos - 1).toInt
    val end = start + length
    val target = if end > b.length then Arrays.copyOf(b, end) else b
    str.getChars(offset, offset + length, target, start)
    buf = target
    if end.toLong > len then len = end.toLong
    length

  override def setAsciiStream(pos: Long): OutputStream =
    valid()
    val underlying = clob
    val out = if underlying == null then null else underlying.setAsciiStream(pos)
    if out == null then
      throw new SerialException(
        "Unsupported operation. SerialClob cannot return a writable ascii stream\n unless instantiated with a Clob object that has a setAsciiStream() implementation"
      )
    out

  override def setCharacterStream(pos: Long): Writer =
    valid()
    val underlying = clob
    val out = if underlying == null then null else underlying.setCharacterStream(pos)
    if out == null then
      throw new SerialException(
        "Unsupported operation. SerialClob cannot return a writable character stream\n unless instantiated with a Clob object that has a setCharacterStream implementation"
      )
    out

  override def truncate(length: Long): Unit =
    val b = valid()
    if length > len then throw new SerialException("Length more than what can be truncated")
    else
      len = length
      buf = if length == 0 then new Array[Char](0) else Arrays.copyOf(b, length.toInt)

  override def free(): Unit =
    if buf != null then
      buf = null
      val underlying = clob
      if underlying != null then underlying.free()
      clob = null

  override def equals(obj: Any): Boolean = obj match
    case that: SerialClob => (this eq that) || (len == that.len && Arrays.equals(buf, that.buf))
    case _ => false

  override def hashCode(): Int =
    java.util.Objects.hash(Integer.valueOf(Arrays.hashCode(buf)), java.lang.Long.valueOf(len), java.lang.Long.valueOf(origLen))

  override def clone(): Object =
    val b = buf
    val copy = new SerialClob(if b == null then null else b.clone(), null)
    copy.len = len
    copy
