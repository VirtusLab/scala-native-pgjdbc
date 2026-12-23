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
import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.Reader
import java.io.StringReader
import java.io.StringWriter
import java.io.Writer
import java.sql.SQLException
import java.sql.SQLFeatureNotSupportedException
import java.sql.SQLXML

import javax.xml.transform.Result
import javax.xml.transform.Source
import javax.xml.transform.dom.DOMResult
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.sax.SAXResult
import javax.xml.transform.sax.SAXSource
import javax.xml.transform.stax.StAXResult
import javax.xml.transform.stax.StAXSource
import javax.xml.transform.stream.StreamResult
import javax.xml.transform.stream.StreamSource

// Scala Native: there is no XML parser or transformer (javax.xml.parsers, javax.xml.stream), so the DOM, SAX and
// StAX sources and results throw SQLFeatureNotSupportedException. Everything else is as in pgjdbc.
class PgSQLXML private (
    private val conn: BaseConnection,
    private var data: String | Null, // The actual data contained.
    private var initialized: Boolean // Has someone assigned the data for this object?
) extends SQLXML {

  private val lock: ResourceLock = new ResourceLock()
  private var active: Boolean = false // Is anyone in the process of loading data into us?
  private var freed: Boolean = false

  private var byteArrayOutputStream: ByteArrayOutputStream | Null = null
  private var stringWriter: StringWriter | Null = null

  def this(conn: BaseConnection) = this(conn, null, false)

  def this(conn: BaseConnection, data: String | Null) = this(conn, data, true)

  override def free(): Unit = {
    val ignore = lock.obtain()
    try {
      freed = true
      data = null
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def getBinaryStream(): InputStream | Null = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      ensureInitialized()

      if (data == null) {
        null
      } else {
        try {
          new ByteArrayInputStream(conn.getEncoding().encode(data))
        } catch {
          case ioe: IOException =>
            // This should be a can't happen exception. We just
            // decoded this data, so it would be surprising that
            // we couldn't encode it.
            // For this reason don't make it translatable.
            throw new PSQLException("Failed to re-encode xml data.", PSQLState.DATA_ERROR, ioe)
        }
      }
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def getCharacterStream(): Reader | Null = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      ensureInitialized()

      if (data == null) null else new StringReader(data)
    } finally {
      ignore.close()
    }
  }

  // We must implement this unsafely because that's what the
  // interface requires. Because it says we're returning T
  // which is unknown, none of the return values can satisfy it
  // as Java isn't going to understand the if statements that
  // ensure they are the same.
  //
  @throws[SQLException]
  override def getSource[T <: Source](sourceClass: Class[T]): T = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      ensureInitialized()

      val data = this.data
      if (data == null) {
        null.asInstanceOf[T]
      } else if (sourceClass == null || classOf[DOMSource].equals(sourceClass)) {
        throw parserRequired("DOMSource")
      } else if (classOf[SAXSource].equals(sourceClass)) {
        throw parserRequired("SAXSource")
      } else if (classOf[StreamSource].equals(sourceClass)) {
        sourceClass.cast(new StreamSource(new StringReader(data)))
      } else if (classOf[StAXSource].equals(sourceClass)) {
        throw parserRequired("StAXSource")
      } else {
        throw new PSQLException(
          GT.tr("Unknown XML Source class: {0}", sourceClass),
          PSQLState.INVALID_PARAMETER_TYPE
        )
      }
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def getString(): String | Null = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      ensureInitialized()
      data
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def setBinaryStream(): OutputStream = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      initialize()
      active = true
      val byteArrayOutputStream = new ByteArrayOutputStream()
      this.byteArrayOutputStream = byteArrayOutputStream
      byteArrayOutputStream
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def setCharacterStream(): Writer = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      initialize()
      active = true
      val stringWriter = new StringWriter()
      this.stringWriter = stringWriter
      stringWriter
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def setResult[T <: Result](resultClass: Class[T]): T = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      initialize()

      if (resultClass == null || classOf[DOMResult].equals(resultClass)) {
        throw parserRequired("DOMResult")
      } else if (classOf[SAXResult].equals(resultClass)) {
        throw parserRequired("SAXResult")
      } else if (classOf[StreamResult].equals(resultClass)) {
        val stringWriter = new StringWriter()
        this.stringWriter = stringWriter
        active = true
        resultClass.cast(new StreamResult(stringWriter))
      } else if (classOf[StAXResult].equals(resultClass)) {
        throw parserRequired("StAXResult")
      } else {
        throw new PSQLException(
          GT.tr("Unknown XML Result class: {0}", resultClass),
          PSQLState.INVALID_PARAMETER_TYPE
        )
      }
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def setString(value: String | Null): Unit = {
    val ignore = lock.obtain()
    try {
      checkFreed()
      initialize()
      data = value
    } finally {
      ignore.close()
    }
  }

  // Scala Native: see the comment on the class
  private def parserRequired(className: String): SQLException =
    new SQLFeatureNotSupportedException(
      GT.tr(
        "{0} is not supported on Scala Native, which has no XML parser. Use the string, the streams, StreamSource or StreamResult.",
        className
      ),
      PSQLState.NOT_IMPLEMENTED.getState()
    )

  @throws[SQLException]
  private def checkFreed(): Unit = {
    if (freed) {
      throw new PSQLException(
        GT.tr("This SQLXML object has already been freed."),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }
  }

  @throws[SQLException]
  private def ensureInitialized(): Unit = {
    if (!initialized) {
      throw new PSQLException(
        GT.tr("This SQLXML object has not been initialized, so you cannot retrieve data from it."),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }

    // Is anyone loading data into us at the moment?
    if (active) {
      val byteArrayOutputStream = this.byteArrayOutputStream
      val stringWriter = this.stringWriter
      if (byteArrayOutputStream != null) {
        try {
          data = conn.getEncoding().decode(byteArrayOutputStream.toByteArray())
        } catch {
          case ioe: IOException =>
            throw new PSQLException(
              GT.tr("Failed to convert binary xml data to encoding: {0}.", conn.getEncoding().name()),
              PSQLState.DATA_ERROR,
              ioe
            )
        } finally {
          this.byteArrayOutputStream = null
          active = false
        }
      } else if (stringWriter != null) {
        // This is also handling the work for Stream Results
        // as they will use the same underlying stringwriter variable.
        //
        data = stringWriter.toString()
        this.stringWriter = null
        active = false
      }
      // Scala Native: pgjdbc converts a DOMResult to a string here; setResult never creates one
    }
  }

  @throws[SQLException]
  private def initialize(): Unit = {
    if (initialized) {
      throw new PSQLException(
        GT.tr("This SQLXML object has already been initialized, so you cannot manipulate it further."),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }
    initialized = true
  }
}
