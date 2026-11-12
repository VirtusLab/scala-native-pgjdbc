/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

package org.postgresql.util

import org.postgresql.util.internal.Nullness.castNonNull

import java.io.{
  ByteArrayInputStream,
  ByteArrayOutputStream,
  Closeable,
  IOException,
  InputStream,
  OutputStream
}
import java.nio.file.Files

/** Wrapper around a length-limited InputStream.
  */
final class StreamWrapper private (
    private val stream: InputStream | Null,
    private val rawData: Array[Byte] | Null,
    val offset: Int,
    val length: Int,
    private var tempFileHolder: TempFileHolder | Null,
    private var cleaner: LazyCleaner.Cleanable[IOException] | Null
) extends Closeable {

  private val leakHandle: AnyRef = new Object()

  def this(data: Array[Byte], offset: Int, length: Int) =
    this(null, data, offset, length, null, null)

  def this(stream: InputStream, length: Int) =
    this(stream, null, 0, length, null, null)

  def this(stream: InputStream) = {
    this(null, null, 0, 0, null, null)
    // This constructor delegates the heavy work to the companion factory
    throw new UnsupportedOperationException("Use StreamWrapper.fromStream()")
  }

  def getStream(): InputStream = {
    if (stream != null) return stream
    val tfh = tempFileHolder
    if (tfh != null) return tfh.getStream()
    new ByteArrayInputStream(castNonNull(rawData), offset, length)
  }

  @throws[IOException]
  override def close(): Unit = {
    val c = cleaner
    if (c != null) {
      c.clean()
    }
  }

  def getLength(): Int = length

  def getOffset(): Int = offset

  def getBytes(): Array[Byte] | Null = rawData

  override def toString(): String = s"<stream of $length bytes>"
}

object StreamWrapper {
  private val MAX_MEMORY_BUFFER_BYTES = 51200
  private val TEMP_FILE_PREFIX = "postgres-pgjdbc-stream"

  @throws[PSQLException]
  def fromStream(stream: InputStream): StreamWrapper = {
    try {
      val memoryOutputStream = new ByteArrayOutputStream()
      val memoryLength =
        copyStream(stream, memoryOutputStream, MAX_MEMORY_BUFFER_BYTES)
      val rawData = memoryOutputStream.toByteArray

      if (memoryLength == -1) {
        val tempFile = Files.createTempFile(TEMP_FILE_PREFIX, ".tmp")
        try {
          val diskOutputStream = Files.newOutputStream(tempFile)
          try {
            diskOutputStream.write(rawData)
            val diskLength = copyStream(
              stream,
              diskOutputStream,
              Int.MaxValue - rawData.length
            )
            if (diskLength == -1) {
              throw new PSQLException(
                GT.tr("Object is too large to send over the protocol."),
                PSQLState.NUMERIC_CONSTANT_OUT_OF_RANGE
              )
            }
            val totalLength = rawData.length + diskLength
            val tfh = new TempFileHolder(tempFile)
            val leakHandle = new Object()
            val cleanable =
              LazyCleanerImpl.getInstance().register(leakHandle, tfh)
            new StreamWrapper(null, null, 0, totalLength, tfh, cleanable)
          } finally {
            diskOutputStream.close()
          }
        } catch {
          case e @ (_: RuntimeException | _: Error | _: PSQLException) =>
            try { tempFile.toFile.delete() }
            catch { case _: Throwable => }
            throw e
        }
      } else {
        new StreamWrapper(rawData, 0, rawData.length)
      }
    } catch {
      case e: PSQLException => throw e
      case e: IOException   =>
        throw new PSQLException(
          GT.tr("An I/O error occurred while sending to the backend."),
          PSQLState.IO_ERROR,
          e
        )
    }
  }

  private def copyStream(
      inputStream: InputStream,
      outputStream: OutputStream,
      limit: Int
  ): Int = {
    var totalLength = 0
    val buffer = new Array[Byte](2048)
    var readLength = inputStream.read(buffer)
    while (readLength > 0) {
      totalLength += readLength
      outputStream.write(buffer, 0, readLength)
      if (totalLength >= limit) {
        return -1
      }
      readLength = inputStream.read(buffer)
    }
    totalLength
  }
}
