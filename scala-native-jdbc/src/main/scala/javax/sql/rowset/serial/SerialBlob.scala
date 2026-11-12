package javax.sql.rowset.serial

import java.io.{ByteArrayInputStream, InputStream, OutputStream}
import java.sql.Blob

class SerialBlob(buf: scala.Array[Byte])
    extends Blob
    with java.io.Serializable {
  private val data: scala.Array[Byte] = buf.clone()

  def this(blob: Blob) = this({
    val bytes = blob.getBytes(1, blob.length().toInt)
    bytes
  })

  override def length(): Long = data.length.toLong

  override def getBytes(pos: Long, length: Int): scala.Array[Byte] = {
    val start = (pos - 1).toInt
    val result = new scala.Array[Byte](length)
    System.arraycopy(data, start, result, 0, length)
    result
  }

  override def getBinaryStream(): InputStream = new ByteArrayInputStream(data)

  override def getBinaryStream(pos: Long, length: Long): InputStream = {
    val start = (pos - 1).toInt
    new ByteArrayInputStream(data, start, length.toInt)
  }

  override def position(pattern: scala.Array[Byte], start: Long): Long =
    throw new UnsupportedOperationException

  override def position(pattern: Blob, start: Long): Long =
    throw new UnsupportedOperationException

  override def setBytes(pos: Long, bytes: scala.Array[Byte]): Int =
    throw new UnsupportedOperationException

  override def setBytes(
      pos: Long,
      bytes: scala.Array[Byte],
      offset: Int,
      len: Int
  ): Int =
    throw new UnsupportedOperationException

  override def setBinaryStream(pos: Long): OutputStream =
    throw new UnsupportedOperationException

  override def truncate(len: Long): Unit =
    throw new UnsupportedOperationException

  override def free(): Unit = ()
}
