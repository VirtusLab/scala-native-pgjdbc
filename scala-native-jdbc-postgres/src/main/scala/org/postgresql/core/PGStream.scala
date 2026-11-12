/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import libpq.enumerations.*
import libpq.functions.*
import libpq.structs.PGconn

import org.postgresql.PGProperty
import org.postgresql.util.{
  ByteStreamWriter,
  GT,
  HostSpec,
  PGPropertyMaxResultBufferParser,
  PSQLException,
  PSQLState
}

import java.io.{Closeable, Flushable, InputStream, Writer}
import java.sql.SQLException
import java.util.Properties

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** libpq-backed connection wrapper.
  *
  * In pgjdbc, `PGStream` is the raw TCP socket plus v3 protocol framing layer.
  * In this reimplementation, libpq handles the wire protocol entirely —
  * `PGStream` instead owns a `Ptr[PGconn]` and carries connection-level state
  * (encoding, protocol version, network timeout, etc.) on behalf of
  * `QueryExecutorImpl`.
  *
  * Any methods that correspond to raw byte-level I/O (sendInteger4,
  * receiveTupleV3, …) remain as throwing stubs so that accidental use of the
  * old wire-level API is surfaced loudly instead of silently misbehaving.
  */
class PGStream private (
    @volatile private var conn: Ptr[PGconn],
    private val hostSpec: HostSpec
) extends Closeable
    with Flushable {

  private var encoding: Encoding = Encoding.getDatabaseEncoding("UTF8")
  private var protocolVersion: ProtocolVersion = ProtocolVersion.v3_0
  private var networkTimeout: Int = 0
  private var maxResultBuffer: Long = -1L
  private var maxRowSizeBytes: Int = 0
  @volatile private var closed: Boolean = false

  /** Returns the raw libpq connection pointer. The caller MUST NOT call
    * `PQfinish` on it; ownership stays with this `PGStream`. Use [[close]]
    * instead.
    */
  def getConn(): Ptr[PGconn] = {
    if (closed)
      throw new PSQLException(
        GT.tr("This connection has been closed."),
        PSQLState.CONNECTION_DOES_NOT_EXIST
      )
    conn
  }

  def getHostSpec(): HostSpec = hostSpec

  def getEncoding(): Encoding = encoding

  /** Change the client encoding. Best-effort: attempts to push the equivalent
    * PostgreSQL encoding name to libpq via PQsetClientEncoding. Falls back
    * silently if libpq rejects the name — the Scala-side `Encoding` object is
    * always updated so subsequent decoding uses it.
    */
  def setEncoding(encoding: Encoding): Unit = {
    if (!closed && conn != null) {
      val pgName = PGStream.javaToPgEncoding(encoding.name())
      Zone { z ?=>
        val cname = toCString(pgName)
        PQsetClientEncoding(conn, cname)
      }
    }
    this.encoding = encoding
  }

  def getEncodingWriter(): Writer = stubWire("getEncodingWriter")

  def getProtocolVersion(): ProtocolVersion = protocolVersion
  def setProtocolVersion(protocolVersion: ProtocolVersion): Unit = {
    this.protocolVersion = protocolVersion
  }

  /** Stored locally. libpq has no post-connect setSoTimeout equivalent; a real
    * implementation would use PQsocket() + setsockopt(SO_RCVTIMEO).
    */
  def setNetworkTimeout(milliseconds: Int): Unit = {
    this.networkTimeout = milliseconds
  }
  def getNetworkTimeout(): Int = networkTimeout

  def setMaxResultBuffer(value: String | Null): Unit = {
    maxResultBuffer = PGPropertyMaxResultBufferParser.parseProperty(value)
  }
  def getMaxResultBuffer(): Long = maxResultBuffer

  def setMaxRowSizeBytes(rowSizeBytes: Int): Unit = {
    maxRowSizeBytes = rowSizeBytes
  }
  def getMaxRowSizeBytes(): Int = maxRowSizeBytes
  def clearMaxRowSizeBytes(): Unit = { maxRowSizeBytes = 0 }
  def clearResultBufferCount(): Unit = ()

  def isGssEncrypted(): Boolean = false

  def isClosed(): Boolean = closed

  def hasMessagePending(): Boolean = {
    if (closed || conn == null) return false
    // Drive libpq's input buffer and ask whether anything is waiting via PQnotifies —
    // callers use this primarily to poll for async NOTIFY; a fuller impl would also
    // check PQisBusy, but notifications are the only practical use here.
    PQconsumeInput(conn)
    val n = PQnotifies(conn)
    if (n != null) {
      // Don't consume — callers expect to read via their own path. We only free the
      // duplicate handle to avoid leaking: there is no non-destructive peek in libpq,
      // so the honest answer is "maybe" — we return true and let the caller re-poll.
      PQfreemem(n.asInstanceOf[Ptr[Byte]])
      true
    } else {
      false
    }
  }

  def setMinStreamAvailableCheckDelay(delay: Int): Unit = ()

  override def flush(): Unit = {
    if (closed || conn == null) return
    // Returns 0 on success, 1 if output buffer non-empty, -1 on error. We don't surface
    // partial-flush details here — callers in the libpq-backed path rely on PQexec*
    // which flushes internally.
    PQflush(conn)
    ()
  }

  override def close(): Unit = {
    if (closed) return
    closed = true
    val c = conn
    if (c != null) {
      conn = null
      PQfinish(c)
    }
  }

  // ----- Wire-level primitives (retained as throwing stubs) ------------------------------
  //
  // In pgjdbc these perform raw v3 protocol I/O. In this driver, libpq handles all wire
  // I/O so these should never be reached. They remain to catch accidental misuse loudly.

  private def stubWire(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"PGStream.$method is a raw wire-protocol operation — libpq handles wire I/O directly. " +
        "Route query work through QueryExecutorImpl or the libpq bindings instead."
    )

  def sendChar(value: Int): Unit = stubWire("sendChar")
  def sendInteger4(value: Int): Unit = stubWire("sendInteger4")
  def sendInteger2(value: Int): Unit = stubWire("sendInteger2")
  def send(buf: Array[Byte]): Unit = stubWire("send")
  def send(buf: Array[Byte], siz: Int): Unit = stubWire("send")
  def send(buf: Array[Byte], off: Int, siz: Int): Unit = stubWire("send")
  def send(writer: ByteStreamWriter): Unit = stubWire("send")
  def sendStream(inStream: InputStream, remaining: Int): Unit = stubWire(
    "sendStream"
  )
  def sendZeros(length: Int): Unit = stubWire("sendZeros")

  def peekChar(): Int = stubWire("peekChar")
  def receiveChar(): Int = stubWire("receiveChar")
  def receiveInteger4(): Int = stubWire("receiveInteger4")
  def receiveInteger2(): Int = stubWire("receiveInteger2")
  def receiveString(len: Int): String = stubWire("receiveString")
  def receiveString(): String = stubWire("receiveString")
  def receiveCanonicalString(): String = stubWire("receiveCanonicalString")
  def receiveCanonicalStringIfPresent(): String = stubWire(
    "receiveCanonicalStringIfPresent"
  )
  def receiveErrorString(len: Int): EncodingPredictor.DecodeResult = stubWire(
    "receiveErrorString"
  )
  def receiveTupleV3(): Tuple = stubWire("receiveTupleV3")
  def receive(siz: Int): Array[Byte] = stubWire("receive")
  def receive(buf: Array[Byte], off: Int, siz: Int): Unit = stubWire("receive")
  def skip(size: Int): Unit = stubWire("skip")
}

object PGStream {

  /** Open a libpq connection using pgjdbc-style properties and wrap it in a
    * `PGStream`.
    *
    * Translates the relevant `PGProperty` values into PQconnectdbParams
    * keyword/value pairs. On failure, any partially-initialised libpq handle is
    * PQfinish'd and a `PSQLException` is thrown.
    */
  @throws[SQLException]
  def connect(hostSpec: HostSpec, info: Properties): PGStream = {
    val user = PGProperty.USER.getOrDefault(info)
    val database = PGProperty.PG_DBNAME.getOrDefault(info)

    if (user == null) {
      throw new PSQLException(
        GT.tr("User cannot be null"),
        PSQLState.INVALID_NAME
      )
    }
    if (database == null) {
      throw new PSQLException(
        GT.tr("Database cannot be null"),
        PSQLState.INVALID_NAME
      )
    }

    val params = new java.util.ArrayList[Array[String]]()
    def add(k: String, v: String): Unit = params.add(Array(k, v))

    add("host", hostSpec.getHost())
    add("port", String.valueOf(hostSpec.getPort()))
    add("dbname", database.nn)
    add("user", user.nn)

    val password = PGProperty.PASSWORD.getOrDefault(info)
    if (password != null) add("password", password.nn)

    val connectTimeout = PGProperty.CONNECT_TIMEOUT.getInt(info)
    if (connectTimeout > 0)
      add("connect_timeout", String.valueOf(connectTimeout))

    val appName = PGProperty.APPLICATION_NAME.getOrDefault(info)
    if (appName != null && appName.nn.nonEmpty)
      add("application_name", appName.nn)

    add("client_encoding", "UTF8")

    val options = PGProperty.OPTIONS.getOrDefault(info)
    if (options != null) add("options", options.nn)

    val connPtr: Ptr[PGconn] = Zone { z ?=>
      val n = params.size()
      val keywords = alloc[CString]((n + 1).toUInt)
      val values = alloc[CString]((n + 1).toUInt)
      var i = 0
      while (i < n) {
        val kv = params.get(i)
        keywords(i) = toCString(kv(0))
        values(i) = toCString(kv(1))
        i += 1
      }
      keywords(n) = null.asInstanceOf[CString]
      values(n) = null.asInstanceOf[CString]

      val c = PQconnectdbParams(keywords, values, 0)
      if (c == null) {
        throw new PSQLException(
          GT.tr("libpq PQconnectdbParams returned null (out of memory?)."),
          PSQLState.CONNECTION_UNABLE_TO_CONNECT
        )
      }
      if (PQstatus(c) != ConnStatusType.CONNECTION_OK) {
        val errPtr = PQerrorMessage(c)
        val msg = if (errPtr == null) "" else fromCString(errPtr).trim()
        PQfinish(c)
        throw new PSQLException(
          GT.tr("Connection to {0} failed: {1}", hostSpec, msg),
          PSQLState.CONNECTION_UNABLE_TO_CONNECT
        )
      }
      c
    }

    new PGStream(connPtr, hostSpec)
  }

  /** Map a Java charset name (as returned by `Encoding.name()`) to the
    * corresponding PostgreSQL client_encoding name. Only covers the common
    * cases; unknown values pass through unchanged — libpq will reject them via
    * PQsetClientEncoding.
    */
  private def javaToPgEncoding(javaName: String): String = javaName match {
    case "UTF-8"                   => "UTF8"
    case "US-ASCII"                => "SQL_ASCII"
    case "ISO-8859-1"              => "LATIN1"
    case "ISO-8859-2"              => "LATIN2"
    case "ISO-8859-15"             => "LATIN9"
    case "windows-1252" | "Cp1252" => "WIN1252"
    case "windows-1251" | "Cp1251" => "WIN1251"
    case other                     => other
  }
}
