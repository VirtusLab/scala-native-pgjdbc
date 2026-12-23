/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.xml.transform.stream

import java.io.{File, InputStream, OutputStream, Reader, Writer}

import javax.xml.transform.{Source, Result}

/** Holder of an XML source, member for member as in the JDK. It parses nothing. */
class StreamSource extends Source {
  private var publicId: String = null
  private var systemId: String = null
  private var inputStream: InputStream = null
  private var reader: Reader = null

  def this(inputStream: InputStream) = {
    this()
    setInputStream(inputStream)
  }

  def this(inputStream: InputStream, systemId: String) = {
    this()
    setInputStream(inputStream)
    setSystemId(systemId)
  }

  def this(reader: Reader) = {
    this()
    setReader(reader)
  }

  def this(reader: Reader, systemId: String) = {
    this()
    setReader(reader)
    setSystemId(systemId)
  }

  def this(systemId: String) = {
    this()
    this.systemId = systemId
  }

  def this(f: File) = {
    this()
    setSystemId(f)
  }

  def setInputStream(inputStream: InputStream): Unit = this.inputStream = inputStream
  def getInputStream(): InputStream = inputStream
  def setReader(reader: Reader): Unit = this.reader = reader
  def getReader(): Reader = reader
  def setPublicId(publicId: String): Unit = this.publicId = publicId
  def getPublicId(): String = publicId
  override def setSystemId(systemId: String): Unit = this.systemId = systemId
  def setSystemId(f: File): Unit = this.systemId = f.toURI().toASCIIString()
  override def getSystemId(): String = systemId

  // The JDK also looks into the streams and answers true when they have no content.
  override def isEmpty(): Boolean =
    publicId == null && systemId == null && streamEmpty()

  private def streamEmpty(): Boolean =
    try {
      if (inputStream != null) {
        inputStream.reset()
        inputStream.available() <= 0
      } else if (reader != null) {
        reader.reset()
        val c = reader.read()
        reader.reset()
        c == -1
      } else true
    } catch {
      case _: java.io.IOException => false // As in the JDK: "Consider not empty when an exception occurs"
    }
}

/** Holder of an XML output target, member for member as in the JDK. */
class StreamResult extends Result {
  private var systemId: String = null
  private var outputStream: OutputStream = null
  private var writer: Writer = null

  def this(outputStream: OutputStream) = {
    this()
    setOutputStream(outputStream)
  }

  def this(writer: Writer) = {
    this()
    setWriter(writer)
  }

  def this(systemId: String) = {
    this()
    this.systemId = systemId
  }

  def this(f: File) = {
    this()
    setSystemId(f)
  }

  def setOutputStream(outputStream: OutputStream): Unit = this.outputStream = outputStream
  def getOutputStream(): OutputStream = outputStream
  def setWriter(writer: Writer): Unit = this.writer = writer
  def getWriter(): Writer = writer
  override def setSystemId(systemId: String): Unit = this.systemId = systemId
  def setSystemId(f: File): Unit = this.systemId = f.toURI().toASCIIString()
  override def getSystemId(): String = systemId
}

object StreamSource {
  final val FEATURE = "http://javax.xml.transform.stream.StreamSource/feature"
}

object StreamResult {
  final val FEATURE = "http://javax.xml.transform.stream.StreamResult/feature"
}
