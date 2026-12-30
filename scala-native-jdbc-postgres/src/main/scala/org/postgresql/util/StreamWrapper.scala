/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.postgresql.util.internal.Nullness.castNonNull

import java.io.{ByteArrayInputStream, ByteArrayOutputStream, Closeable, IOException, InputStream, OutputStream}
import java.nio.file.{Files, Path}

import scala.util.Using

/** Wrapper around a length-limited InputStream.
  *
  * @author Oliver Jowett (oliver@opencloud.com)
  */
// Scala: a secondary constructor must first call the primary one, so the Java `final` fields are
// private vars set by the primary constructor and, for StreamWrapper(InputStream), by its body.
final class StreamWrapper private (
    stream0: InputStream | Null,
    rawData0: Array[Byte] | Null,
    offset0: Int,
    length0: Int
) extends Closeable {
  import StreamWrapper.{MAX_MEMORY_BUFFER_BYTES, TEMP_FILE_PREFIX, copyStream}

  private var stream: InputStream | Null = stream0
  private var tempFileHolder: TempFileHolder | Null = null
  // Scala Native: not `private`. LazyCleaner treats this object as collectable once nothing
  // references it, and a private field that is written but never read is eliminated (by scalac or
  // by the Scala Native optimizer), which let the GC collect the handle while the owner was alive
  // and run the leak action on a live object (closing a connection in use). A non-private field
  // is kept, so the handle lives exactly as long as its owner, as in pgjdbc.
  // TODO: fix upstream when proven correct
  private[util] val leakHandle: AnyRef = new Object()
  private var cleaner: LazyCleaner.Cleanable[IOException] | Null = null
  private var rawData: Array[Byte] | Null = rawData0
  private var offset: Int = offset0
  private var length: Int = length0

  def this(data: Array[Byte], offset: Int, length: Int) = {
    this(null, data, offset, length)
  }

  def this(stream: InputStream, length: Int) = {
    this(stream, null, 0, length)
  }

  @throws[PSQLException]
  def this(stream: InputStream) = {
    this(null, null, 0, 0)
    try {
      val memoryOutputStream = new ByteArrayOutputStream()
      val memoryLength = copyStream(stream, memoryOutputStream, MAX_MEMORY_BUFFER_BYTES)
      val rawData = memoryOutputStream.toByteArray()

      if (memoryLength == -1) {
        var diskLength: Int = 0
        val tempFile: Path = Files.createTempFile(TEMP_FILE_PREFIX, ".tmp")
        try {
          // Java try-with-resources
          Using.resource(Files.newOutputStream(tempFile)) { diskOutputStream =>
            diskOutputStream.write(rawData)
            diskLength = copyStream(stream, diskOutputStream, Integer.MAX_VALUE - rawData.length)
            if (diskLength == -1) {
              throw new PSQLException(
                GT.tr("Object is too large to send over the protocol."),
                PSQLState.NUMERIC_CONSTANT_OUT_OF_RANGE
              )
            }
          }
        } catch {
          case e @ (_: RuntimeException | _: Error | _: PSQLException) =>
            try {
              tempFile.toFile().delete()
            } catch {
              case ignore: Throwable =>
              // If the temporary file can't be deleted, we can't do much about it
            }
            throw e
        }
        // The finalize action is not created if the above code throws
        this.offset = 0
        this.length = rawData.length + diskLength
        this.rawData = null
        this.stream = null // The stream is opened on demand
        val tempFileHolder = new TempFileHolder(tempFile)
        this.tempFileHolder = tempFileHolder
        cleaner = LazyCleanerImpl.getInstance().register(leakHandle, tempFileHolder)
      } else {
        this.rawData = rawData
        this.stream = null
        this.offset = 0
        this.length = rawData.length
      }
    } catch {
      case e: IOException =>
        throw new PSQLException(
          GT.tr("An I/O error occurred while sending to the backend."),
          PSQLState.IO_ERROR,
          e
        )
    }
  }

  @throws[IOException]
  def getStream(): InputStream = {
    if (stream != null) {
      return stream.asInstanceOf[InputStream]
    }
    val finalizeAction = this.tempFileHolder
    if (finalizeAction != null) {
      return finalizeAction.getStream()
    }

    new ByteArrayInputStream(castNonNull(rawData).asInstanceOf[Array[Byte]], offset, length)
  }

  @throws[IOException]
  override def close(): Unit = {
    if (cleaner != null) {
      cleaner.asInstanceOf[LazyCleaner.Cleanable[IOException]].clean()
    }
  }

  def getLength(): Int = {
    length
  }

  def getOffset(): Int = {
    offset
  }

  def getBytes(): Array[Byte] | Null = {
    rawData
  }

  override def toString(): String = {
    "<stream of " + length + " bytes>"
  }
}

object StreamWrapper {

  private val MAX_MEMORY_BUFFER_BYTES = 51200

  private val TEMP_FILE_PREFIX = "postgres-pgjdbc-stream"

  @throws[IOException]
  private def copyStream(inputStream: InputStream, outputStream: OutputStream, limit: Int): Int = {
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
