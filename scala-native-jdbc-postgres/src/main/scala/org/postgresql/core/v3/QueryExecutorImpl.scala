/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

package org.postgresql.core.v3

import libpq.aliases.Oid as LibpqOid
import libpq.enumerations.{ExecStatusType, PGTransactionStatusType}
import libpq.functions.*
import libpq.structs.{PGconn, PGnotify, PGresult}

import org.postgresql.PGProperty
import org.postgresql.copy.CopyOperation
import org.postgresql.core.{
  CachedQuery,
  Encoding,
  Field,
  NativeQuery,
  Notification,
  PGStream,
  ParameterList,
  Parser,
  ProtocolVersion,
  Query,
  QueryExecutor,
  QueryExecutorBase,
  ReplicationProtocol,
  ResultCursor,
  ResultHandler,
  ResultHandlerBase,
  Tuple,
  TransactionState
}
import org.postgresql.core.v3.adaptivefetch.AdaptiveFetchCache
import org.postgresql.core.v3.replication.V3ReplicationProtocol
import org.postgresql.jdbc.{AutoSave, BatchResultHandler, PreferQueryMode}
import org.postgresql.util.{
  ByteStreamWriter,
  GT,
  PSQLException,
  PSQLState,
  ServerErrorMessage
}

import java.io.{ByteArrayOutputStream, IOException, OutputStream}
import java.nio.charset.StandardCharsets
import java.sql.{SQLException, SQLWarning}
import java.util.{
  ArrayList,
  Collections,
  List as JList,
  Properties,
  Set as JSet,
  TimeZone
}
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.{Level, Logger}

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** QueryExecutor implementation for the V3 protocol.
  *
  * In the libpq-backed driver, the actual wire protocol communication is
  * handled by libpq. This class orchestrates query execution, copy operations,
  * and state management by delegating to libpq through PGStream.
  */
class QueryExecutorImpl(
    pgStream: PGStream,
    cancelSignalTimeout: Int,
    info: Properties
) extends QueryExecutorBase(pgStream, cancelSignalTimeout, info) {

  private val allowEncodingChanges: Boolean =
    PGProperty.ALLOW_ENCODING_CHANGES.getBoolean(info)
  private val cleanupSavePoints: Boolean =
    PGProperty.CLEANUP_SAVEPOINTS.getBoolean(info)
  private val adaptiveFetchCache: AdaptiveFetchCache =
    new AdaptiveFetchCache(pgStream.getMaxResultBuffer(), info)
  private val replicationProtocol0: ReplicationProtocol =
    new V3ReplicationProtocol(this, pgStream)

  private var timeZone0: TimeZone | Null = null
  private var applicationName0: String | Null = null
  private var integerDateTimes0: Boolean = false

  /** OID sets for binary transfer. */
  private val useBinaryReceiveForOids = new java.util.HashSet[Integer]()
  private val useBinarySendForOids = new java.util.HashSet[Integer]()

  /** Connection lock for multi-step protocols (COPY, etc). */
  @volatile private var lockedFor: AnyRef | Null = null
  private val processingCopyResults = new AtomicBoolean(false)

  private var deallocateEpoch: Short = 0
  private var lastSetSearchPathQuery: String | Null = null
  private var transactionFailCause: SQLException | Null = null

  /** Auto-save queries. */
  private lazy val autoSaveQuery: SimpleQuery =
    createQuery("SAVEPOINT PGJDBC_AUTOSAVE", false, true).query
      .asInstanceOf[SimpleQuery]
  private lazy val releaseAutoSave: SimpleQuery =
    createQuery("RELEASE SAVEPOINT PGJDBC_AUTOSAVE", false, true).query
      .asInstanceOf[SimpleQuery]
  private lazy val restoreToAutoSave: SimpleQuery =
    createQuery("ROLLBACK TO SAVEPOINT PGJDBC_AUTOSAVE", false, true).query
      .asInstanceOf[SimpleQuery]
  private lazy val beginTransactionQuery: SimpleQuery =
    createQuery("BEGIN", false, true).query.asInstanceOf[SimpleQuery]
  private lazy val beginReadOnlyTransactionQuery: SimpleQuery =
    createQuery("BEGIN READ ONLY", false, true).query.asInstanceOf[SimpleQuery]

  // Read startup messages from the server (parameter status, backend key data, etc.)
  readStartupMessages()

  override def getProtocolVersion(): ProtocolVersion = protocolVersion

  // ----- Lock management -----

  private[v3] def hasLockOn(holder: AnyRef | Null): Boolean =
    lockedFor eq holder

  private def waitOnLock(): Unit = {
    while (lockedFor != null) {
      val ignore = lock.obtain()
      try {
        lockCondition.await(500, TimeUnit.MILLISECONDS)
      } catch {
        case _: InterruptedException =>
          Thread.currentThread().interrupt()
      } finally {
        ignore.close()
      }
    }
  }

  private def lockFor(holder: AnyRef): Unit = {
    lockedFor = holder
  }

  private def unlock(holder: AnyRef): Unit = {
    if (lockedFor eq holder) {
      lockedFor = null
      val ignore = lock.obtain()
      try {
        lockCondition.signal()
      } finally {
        ignore.close()
      }
    }
  }

  // ----- Query creation -----

  @throws[SQLException]
  override def createSimpleQuery(sql: String): Query = {
    val queries = Parser.parseJdbcSql(
      sql,
      getStandardConformingStrings(),
      false,
      true,
      true,
      getQuoteReturningIdentifiers()
    )
    wrap(queries)
  }

  override def wrap(queries: JList[NativeQuery]): Query = {
    if (queries.size() == 1) {
      new SimpleQuery(queries.get(0), this, isColumnSanitiserDisabled())
    } else {
      val subqueries = new Array[SimpleQuery](queries.size())
      val offsets = new Array[Int](queries.size())
      var offset = 0
      var i = 0
      while (i < queries.size()) {
        subqueries(i) =
          new SimpleQuery(queries.get(i), this, isColumnSanitiserDisabled())
        offsets(i) = offset
        offset += subqueries(i)
          .createParameterList()
          .asInstanceOf[SimpleParameterList]
          .getInParameterCount()
        i += 1
      }
      new CompositeQuery(subqueries, offsets)
    }
  }

  // ----- Execute -----

  @throws[SQLException]
  override def execute(
      query: Query,
      parameters: ParameterList | Null,
      handler: ResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int
  ): Unit = {
    execute(query, parameters, handler, maxRows, fetchSize, flags, false)
  }

  @throws[SQLException]
  override def execute(
      query: Query,
      parameters: ParameterList | Null,
      handler: ResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int,
      adaptiveFetch: Boolean
  ): Unit = {
    waitOnLock()
    val ignore = lock.obtain()
    try {
      executeInternal(
        query,
        parameters,
        handler,
        maxRows,
        fetchSize,
        flags,
        adaptiveFetch
      )
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  private def executeInternal(
      query: Query,
      parameters: ParameterList | Null,
      handler: ResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int,
      adaptiveFetch: Boolean
  ): Unit = {
    val conn = pgStream.getConn()
    val sql = query.getNativeSql()
    if (sql.isEmpty()) {
      handler.handleCommandStatus("", 0, 0)
      return
    }

    val res: Ptr[PGresult] = Zone { z ?=>
      execViaLibpq(conn, sql, parameters)
    }
    if (res == null) {
      handler.handleError(
        new PSQLException(
          GT.tr("libpq returned null PGresult ({0}).", readErrorMessage(conn)),
          PSQLState.CONNECTION_FAILURE
        )
      )
      updateTransactionStateFromConn(conn)
      return
    }

    try {
      val status = PQresultStatus(res)
      dispatchResult(query, res, status, handler, flags)
    } finally {
      PQclear(res)
      updateTransactionStateFromConn(conn)
    }
  }

  // ----- libpq execution helpers -----

  @throws[SQLException]
  private def execViaLibpq(
      conn: Ptr[PGconn],
      sql: String,
      parameters: ParameterList | Null
  )(using Zone): Ptr[PGresult] = {
    val cSql = toCString(sql)
    if (parameters == null || parameters.getParameterCount() == 0) {
      PQexec(conn, cSql)
    } else {
      val spl = parameters.asInstanceOf[SimpleParameterList]
      spl.checkAllParametersSet()
      val n = spl.getParameterCount()
      val types = alloc[LibpqOid](n.toUInt)
      val values = alloc[CString](n.toUInt)
      val lengths = alloc[CInt](n.toUInt)
      val formats = alloc[CInt](n.toUInt)
      val rawValues = spl.getValues()
      val paramTypeOids = spl.getTypeOIDs()
      var i = 0
      while (i < n) {
        types(i) = LibpqOid(paramTypeOids(i).toUInt)
        val binary = spl.isBinary(i + 1)
        formats(i) = if (binary) 1 else 0
        if (spl.isNull(i + 1)) {
          values(i) = null.asInstanceOf[CString]
          lengths(i) = 0
        } else {
          val bytes: Array[Byte] = rawValues.nn(i) match {
            case s: String              => s.getBytes(StandardCharsets.UTF_8)
            case b: Array[Byte]         => b
            case other if other != null =>
              other.toString.getBytes(StandardCharsets.UTF_8)
            case _ => Array.emptyByteArray
          }
          val len = bytes.length
          val buf = alloc[Byte]((len + 1).toUInt)
          var k = 0
          while (k < len) {
            buf(k) = bytes(k)
            k += 1
          }
          buf(len) = 0.toByte
          values(i) = buf
          lengths(i) = len
        }
        i += 1
      }
      PQexecParams(conn, cSql, n, types, values, lengths, formats, 0)
    }
  }

  @throws[SQLException]
  private def dispatchResult(
      query: Query,
      res: Ptr[PGresult],
      status: ExecStatusType,
      handler: ResultHandler,
      flags: Int
  ): Unit = {
    status match {
      case ExecStatusType.PGRES_TUPLES_OK | ExecStatusType.PGRES_SINGLE_TUPLE =>
        if ((flags & QueryExecutor.QUERY_NO_RESULTS) == 0) {
          val fields = buildFields(res)
          query match {
            case sq: SimpleQuery => sq.setFields(fields)
            case _               => // no-op
          }
          val tuples = buildTuples(res, fields.length)
            handler.handleResultRows(query, fields, tuples, null)
        } else {
          val updateCount = parseCmdTuples(res)
          handler.handleCommandStatus(
            readCString(PQcmdStatus(res)),
            updateCount,
            0L
          )
        }

      case ExecStatusType.PGRES_COMMAND_OK =>
        val status = readCString(PQcmdStatus(res))
        val updateCount = parseCmdTuples(res)
        val oid = PQoidValue(res).value.toLong
        handler.handleCommandStatus(status, updateCount, oid)

      case ExecStatusType.PGRES_EMPTY_QUERY =>
        handler.handleCommandStatus("", 0L, 0L)

      case ExecStatusType.PGRES_COPY_IN | ExecStatusType.PGRES_COPY_OUT |
          ExecStatusType.PGRES_COPY_BOTH =>
        // COPY should be driven through startCopy, not execute(). Surface as error so
        // callers don't silently leave the connection in copy state.
        handler.handleError(
          new PSQLException(
            GT.tr(
              "Unexpected COPY result from plain execute; use startCopy instead."
            ),
            PSQLState.PROTOCOL_VIOLATION
          )
        )

      case ExecStatusType.PGRES_BAD_RESPONSE |
          ExecStatusType.PGRES_FATAL_ERROR |
          ExecStatusType.PGRES_NONFATAL_ERROR =>
        handler.handleError(buildError(res))

      case _ =>
        handler.handleError(
          new PSQLException(
            GT.tr(
              "Unexpected libpq result status: {0}",
              ExecStatusType.getName(status).getOrElse("<unknown>")
            ),
            PSQLState.PROTOCOL_VIOLATION
          )
        )
    }
  }

  private def buildFields(res: Ptr[PGresult]): Array[Field] = {
    val n = PQnfields(res)
    val out = new Array[Field](n)
    var i = 0
    while (i < n) {
      val name = readCString(PQfname(res, i))
      val oid = PQftype(res, i).value.toInt
      val length = PQfsize(res, i)
      val mod = PQfmod(res, i)
      val tableOid = PQftable(res, i).value.toInt
      val colPos = PQftablecol(res, i)
      out(i) = new Field(name, oid, length, mod, tableOid, colPos)
      i += 1
    }
    out
  }

  private def buildTuples(res: Ptr[PGresult], nFields: Int): JList[Tuple] = {
    val nRows = PQntuples(res)
    val out = new ArrayList[Tuple](nRows)
    var r = 0
    while (r < nRows) {
      val data = new Array[Array[Byte] | Null](nFields)
      var c = 0
      while (c < nFields) {
        if (PQgetisnull(res, r, c) != 0) {
          data(c) = null
        } else {
          val len = PQgetlength(res, r, c)
          val src = PQgetvalue(res, r, c)
          val bytes = new Array[Byte](len)
          var k = 0
          while (k < len) {
            bytes(k) = src(k)
            k += 1
          }
          data(c) = bytes
        }
        c += 1
      }
      out.add(new Tuple(data))
      r += 1
    }
    out
  }

  private def parseCmdTuples(res: Ptr[PGresult]): Long = {
    val cs = PQcmdTuples(res)
    if (cs == null) return 0L
    val s = fromCString(cs)
    if (s.isEmpty()) 0L
    else
      try java.lang.Long.parseLong(s)
      catch { case _: NumberFormatException => 0L }
  }

  private def buildError(res: Ptr[PGresult]): PSQLException = {
    // Build the wire-format serialized error representation that ServerErrorMessage
    // knows how to parse: for each known diagnostic field, append the field code
    // byte, the value, and a NUL terminator.
    val sb = new StringBuilder
    val codes: Array[Int] = Array(
      'S', 'V', 'C', 'M', 'D', 'H', 'P', 'p', 'q', 'W', 's', 't', 'c', 'd', 'n',
      'F', 'L', 'R'
    )
    var i = 0
    while (i < codes.length) {
      val code = codes(i)
      val v = PQresultErrorField(res, code)
      if (v != null) {
        sb.append(code.toChar)
        sb.append(fromCString(v))
        sb.append('\u0000')
      }
      i += 1
    }
    val sem = new ServerErrorMessage(sb.toString())
    new PSQLException(sem, logServerErrorDetail)
  }

  private def readCString(ptr: CString): String =
    if (ptr == null) "" else fromCString(ptr)

  private def readErrorMessage(conn: Ptr[PGconn]): String = {
    val p = PQerrorMessage(conn)
    if (p == null) "" else fromCString(p).trim()
  }

  private def updateTransactionStateFromConn(conn: Ptr[PGconn]): Unit = {
    val ts = PQtransactionStatus(conn)
    val state =
      if (ts == PGTransactionStatusType.PQTRANS_IDLE) TransactionState.IDLE
      else if (ts == PGTransactionStatusType.PQTRANS_INERROR)
        TransactionState.FAILED
      else if (ts == PGTransactionStatusType.PQTRANS_INTRANS)
        TransactionState.OPEN
      else TransactionState.IDLE
    setTransactionState(state)
  }

  @throws[SQLException]
  override def execute(
      queries: Array[Query],
      parameterLists: Array[ParameterList | Null],
      handler: BatchResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int
  ): Unit = {
    execute(queries, parameterLists, handler, maxRows, fetchSize, flags, false)
  }

  @throws[SQLException]
  override def execute(
      queries: Array[Query],
      parameterLists: Array[ParameterList | Null],
      handler: BatchResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int,
      adaptiveFetch: Boolean
  ): Unit = {
    waitOnLock()
    val ignore = lock.obtain()
    try {
      var i = 0
      while (i < queries.length) {
        executeInternal(
          queries(i),
          parameterLists(i),
          handler,
          maxRows,
          fetchSize,
          flags,
          adaptiveFetch
        )
        if (handler.getException() != null) return
        i += 1
      }
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def fetch(
      cursor: ResultCursor,
      handler: ResultHandler,
      fetchSize: Int,
      adaptiveFetch: Boolean
  ): Unit = {
    waitOnLock()
    val ignore = lock.obtain()
    try {
      // TODO: In libpq-backed driver, cursor fetch will delegate to libpq
      throw new PSQLException(
        GT.tr("Cursor fetch not yet implemented in libpq-backed driver."),
        PSQLState.NOT_IMPLEMENTED
      )
    } finally {
      ignore.close()
    }
  }

  // ----- Copy operations -----

  @throws[SQLException]
  override def startCopy(sql: String, suppressBegin: Boolean): CopyOperation = {
    waitOnLock()
    val ignore = lock.obtain()
    try {
      val conn = pgStream.getConn()
      val res: Ptr[PGresult] = Zone { z ?=>
        PQexec(conn, toCString(sql))
      }
      if (res == null) {
        throw new PSQLException(
          GT.tr(
            "libpq returned null PGresult for COPY ({0}).",
            readErrorMessage(conn)
          ),
          PSQLState.CONNECTION_FAILURE
        )
      }
      val status = PQresultStatus(res)
      try {
        status match {
          case ExecStatusType.PGRES_COPY_IN =>
            val op = new CopyInImpl()
            initCopy(op, res)
            lockFor(op)
            op

          case ExecStatusType.PGRES_COPY_OUT =>
            val op = new CopyOutImpl()
            initCopy(op, res)
            lockFor(op)
            op

          case ExecStatusType.PGRES_BAD_RESPONSE |
              ExecStatusType.PGRES_FATAL_ERROR |
              ExecStatusType.PGRES_NONFATAL_ERROR =>
            throw buildError(res)

          case _ =>
            throw new PSQLException(
              GT.tr(
                "Expected COPY response but got: {0}",
                ExecStatusType.getName(status).getOrElse("<unknown>")
              ),
              PSQLState.PROTOCOL_VIOLATION
            )
        }
      } finally {
        PQclear(res)
        updateTransactionStateFromConn(conn)
      }
    } finally {
      ignore.close()
    }
  }

  private def initCopy(op: CopyOperationImpl, res: Ptr[PGresult]): Unit = {
    val rowFormat = PQbinaryTuples(res)
    val n = PQnfields(res)
    val fieldFormats = new Array[Int](n)
    var i = 0
    while (i < n) {
      fieldFormats(i) = PQfformat(res, i)
      i += 1
    }
    op.init(this, rowFormat, fieldFormats)
  }

  @throws[SQLException]
  def cancelCopy(op: CopyOperationImpl): Unit = {
    if (!hasLockOn(op)) {
      throw new PSQLException(
        GT.tr("Tried to cancel an inactive copy operation"),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }
    val conn = pgStream.getConn()
    try {
      val rc = Zone { z ?=>
        PQputCopyEnd(conn, toCString("cancelled by caller"))
      }
      if (rc < 0) {
        throw new PSQLException(
          GT.tr("COPY cancel failed: {0}", readErrorMessage(conn)),
          PSQLState.CONNECTION_FAILURE
        )
      }
      drainResults(conn, op)
    } finally {
      unlock(op)
    }
  }

  @throws[SQLException]
  def endCopy(op: CopyOperationImpl): Long = {
    if (!hasLockOn(op)) {
      throw new PSQLException(
        GT.tr("Tried to end inactive copy"),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }
    val conn = pgStream.getConn()
    try {
      val rc = PQputCopyEnd(conn, null.asInstanceOf[CString])
      if (rc < 0) {
        throw new PSQLException(
          GT.tr("COPY end failed: {0}", readErrorMessage(conn)),
          PSQLState.CONNECTION_FAILURE
        )
      }
      drainResults(conn, op)
      op.getHandledRowCount()
    } finally {
      unlock(op)
    }
  }

  @throws[SQLException]
  def writeToCopy(
      op: CopyOperationImpl,
      data: Array[Byte],
      off: Int,
      siz: Int
  ): Unit = {
    if (!hasLockOn(op)) {
      throw new PSQLException(
        GT.tr("Tried to write to an inactive copy operation"),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }
    if (siz <= 0) return
    val conn = pgStream.getConn()
    val rc = Zone { z ?=>
      val buf = alloc[Byte](siz.toUInt)
      var i = 0
      while (i < siz) {
        buf(i) = data(off + i)
        i += 1
      }
      PQputCopyData(conn, buf, siz)
    }
    if (rc < 0) {
      throw new PSQLException(
        GT.tr("COPY write failed: {0}", readErrorMessage(conn)),
        PSQLState.CONNECTION_FAILURE
      )
    }
  }

  @throws[SQLException]
  def writeToCopy(op: CopyOperationImpl, from: ByteStreamWriter): Unit = {
    val baos = new ByteArrayOutputStream(Math.max(64, from.getLength()))
    val target = new ByteStreamWriter.ByteStreamTarget {
      override def getOutputStream(): OutputStream = baos
    }
    try from.writeTo(target)
    catch {
      case e: IOException =>
        throw new PSQLException(
          GT.tr("Failed to read bytes for COPY"),
          PSQLState.COMMUNICATION_ERROR,
          e
        )
    }
    val bytes = baos.toByteArray()
    writeToCopy(op, bytes, 0, bytes.length)
  }

  @throws[SQLException]
  def flushCopy(op: CopyOperationImpl): Unit = {
    if (!hasLockOn(op)) return
    val conn = pgStream.getConn()
    if (PQflush(conn) < 0) {
      throw new PSQLException(
        GT.tr("COPY flush failed: {0}", readErrorMessage(conn)),
        PSQLState.CONNECTION_FAILURE
      )
    }
  }

  @throws[SQLException]
  def readFromCopy(op: CopyOperationImpl, block: Boolean): Unit = {
    if (!hasLockOn(op)) {
      throw new PSQLException(
        GT.tr("Tried to read from inactive copy"),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }
    val conn = pgStream.getConn()
    val bufHolder = stackalloc[CString](1.toUInt)
    !bufHolder = null.asInstanceOf[CString]
    val async = if (block) 0 else 1
    val rc = PQgetCopyData(conn, bufHolder, async)
    if (rc > 0) {
      val src = !bufHolder
      val data = new Array[Byte](rc)
      var i = 0
      while (i < rc) {
        data(i) = src(i)
        i += 1
      }
      PQfreemem(src.asInstanceOf[Ptr[Byte]])
      op match {
        case out: CopyOutImpl => copyOutHandleData(out, data)
        case _ => // CopyIn shouldn't receive data — handleCopydata would throw
      }
    } else if (rc == 0) {
      // async non-blocking: no data yet — leave currentDataRow null
    } else if (rc == -1) {
      // end of COPY data: drain to CommandComplete and record row count
      drainResults(conn, op)
      unlock(op)
    } else {
      throw new PSQLException(
        GT.tr("COPY read failed: {0}", readErrorMessage(conn)),
        PSQLState.CONNECTION_FAILURE
      )
    }
  }

  // CopyOutImpl.handleCopydata is protected — reach it via a shim that sets currentDataRow.
  private def copyOutHandleData(out: CopyOutImpl, data: Array[Byte]): Unit = {
    // CopyOutImpl's handleCopydata is protected within its package; since we're in
    // the same package, call it via a private helper by invoking readFromCopy's own
    // path. Easiest: store through reflection-free method we add to CopyOutImpl.
    out.acceptCopyData(data)
  }

  /** Consume pending results after a COPY sub-protocol ends, forwarding command
    * status to op.
    */
  @throws[SQLException]
  private def drainResults(conn: Ptr[PGconn], op: CopyOperationImpl): Unit = {
    var r = PQgetResult(conn)
    var err: PSQLException | Null = null
    while (r != null) {
      val status = PQresultStatus(r)
      try {
        status match {
          case ExecStatusType.PGRES_COMMAND_OK =>
            op.handleCommandStatus(readCString(PQcmdStatus(r)))
          case ExecStatusType.PGRES_BAD_RESPONSE |
              ExecStatusType.PGRES_FATAL_ERROR |
              ExecStatusType.PGRES_NONFATAL_ERROR =>
            if (err == null) err = buildError(r)
          case _ => // ignore copy in/out status
        }
      } finally {
        PQclear(r)
      }
      r = PQgetResult(conn)
    }
    updateTransactionStateFromConn(conn)
    if (err != null) throw err.nn
  }

  // ----- Fastpath (deprecated) -----

  @deprecated("use prepared statements instead", "")
  override def createFastpathParameters(count: Int): ParameterList = {
    new SimpleParameterList(count, this)
  }

  @deprecated("use prepared statements instead", "")
  @throws[SQLException]
  override def fastpathCall(
      fnid: Int,
      params: ParameterList,
      suppressBegin: Boolean
  ): Array[Byte] | Null = {
    throw new PSQLException(
      GT.tr("Fastpath is not supported in the libpq-backed driver."),
      PSQLState.NOT_IMPLEMENTED
    )
  }

  // ----- Notifications -----

  @throws[SQLException]
  override def processNotifies(): Unit = processNotifies(-1)

  @throws[SQLException]
  override def processNotifies(timeoutMillis: Int): Unit = {
    waitOnLock()
    val ignore = lock.obtain()
    try {
      val conn = pgStream.getConn()
      val deadline =
        if (timeoutMillis > 0) System.currentTimeMillis() + timeoutMillis
        else 0L

      // Pull anything already buffered in libpq first.
      drainNotifications(conn)

      // If a positive timeout is specified and we still have nothing, wait on the socket
      // for new input. A zero/negative timeout means "return immediately after draining".
      if (timeoutMillis > 0 && !hasNotifications()) {
        val sock = PQsocket(conn)
        if (sock >= 0) {
          var remaining = timeoutMillis.toLong
          while (remaining > 0 && !hasNotifications()) {
            val waited = waitForReadable(sock, Math.min(remaining, 500L))
            if (PQconsumeInput(conn) == 0) {
              throw new PSQLException(
                GT.tr(
                  "Failed to consume input from libpq: {0}",
                  readErrorMessage(conn)
                ),
                PSQLState.CONNECTION_FAILURE
              )
            }
            drainNotifications(conn)
            if (deadline != 0L)
              remaining = deadline - System.currentTimeMillis()
            else remaining = 0
          }
        }
      }
    } finally {
      ignore.close()
    }
  }

  private def drainNotifications(conn: Ptr[PGconn]): Unit = {
    if (PQconsumeInput(conn) == 0) {
      throw new PSQLException(
        GT.tr(
          "Failed to consume input from libpq: {0}",
          readErrorMessage(conn)
        ),
        PSQLState.CONNECTION_FAILURE
      )
    }
    var n = PQnotifies(conn)
    while (n != null) {
      val rel = readCString((!n).relname)
      val pid = (!n).be_pid
      val extra = readCString((!n).extra)
      addNotification(new Notification(rel, pid, extra))
      PQfreemem(n.asInstanceOf[Ptr[Byte]])
      n = PQnotifies(conn)
    }
  }

  /** Best-effort wait-for-readable on the libpq socket. Scala Native does not
    * expose select/poll in a portable way here, so we fall back to a short
    * sleep and let the outer loop re-poll via PQconsumeInput. Returns the
    * approximate time waited in ms.
    */
  private def waitForReadable(socket: Int, millis: Long): Long = {
    if (millis <= 0) return 0L
    try {
      val sleepFor = Math.min(millis, 50L)
      Thread.sleep(sleepFor)
      sleepFor
    } catch {
      case _: InterruptedException =>
        Thread.currentThread().interrupt()
        millis
    }
  }

  // ----- Server parameter status -----

  override def getTimeZone(): TimeZone | Null = timeZone0

  def setTimeZone(timeZone: TimeZone): Unit = {
    this.timeZone0 = timeZone
  }

  override def getApplicationName(): String = {
    val name = applicationName0
    if (name != null) name else ""
  }

  def setApplicationName(applicationName: String): Unit = {
    this.applicationName0 = applicationName
  }

  override def getIntegerDateTimes(): Boolean = integerDateTimes0

  override def getReplicationProtocol(): ReplicationProtocol =
    replicationProtocol0

  // ----- Binary transfer OID management -----

  override def addBinaryReceiveOid(oid: Int): Unit = synchronized {
    useBinaryReceiveForOids.add(oid)
  }

  override def removeBinaryReceiveOid(oid: Int): Unit = synchronized {
    useBinaryReceiveForOids.remove(oid)
  }

  @deprecated("", "")
  override def getBinaryReceiveOids(): JSet[_ <: Integer] = synchronized {
    Collections.unmodifiableSet(new java.util.HashSet(useBinaryReceiveForOids))
  }

  override def useBinaryForReceive(oid: Int): Boolean = synchronized {
    useBinaryReceiveForOids.contains(oid)
  }

  override def setBinaryReceiveOids(oids: JSet[Integer]): Unit = synchronized {
    useBinaryReceiveForOids.clear()
    useBinaryReceiveForOids.addAll(oids)
  }

  override def addBinarySendOid(oid: Int): Unit = synchronized {
    useBinarySendForOids.add(oid)
  }

  override def removeBinarySendOid(oid: Int): Unit = synchronized {
    useBinarySendForOids.remove(oid)
  }

  @deprecated("", "")
  override def getBinarySendOids(): JSet[_ <: Integer] = synchronized {
    Collections.unmodifiableSet(new java.util.HashSet(useBinarySendForOids))
  }

  override def useBinaryForSend(oid: Int): Boolean = synchronized {
    useBinarySendForOids.contains(oid)
  }

  override def setBinarySendOids(oids: JSet[Integer]): Unit = synchronized {
    useBinarySendForOids.clear()
    useBinarySendForOids.addAll(oids)
  }

  // ----- Adaptive fetch -----

  override def getAdaptiveFetchSize(
      adaptiveFetch: Boolean,
      cursor: ResultCursor
  ): Int = {
    cursor match {
      case portal: Portal =>
        val q = portal.getQuery()
        if (q != null) adaptiveFetchCache.getFetchSizeForQuery(adaptiveFetch, q)
        else 0
      case _ => 0
    }
  }

  override def getAdaptiveFetch(): Boolean =
    adaptiveFetchCache.getAdaptiveFetch()

  override def setAdaptiveFetch(adaptiveFetch: Boolean): Unit = {
    adaptiveFetchCache.setAdaptiveFetch(adaptiveFetch)
  }

  override def addQueryToAdaptiveFetchCache(
      adaptiveFetch: Boolean,
      cursor: ResultCursor
  ): Unit = {
    cursor match {
      case portal: Portal =>
        val q = portal.getQuery()
        if (q != null) adaptiveFetchCache.addNewQuery(adaptiveFetch, q)
      case _ => // no-op
    }
  }

  override def removeQueryFromAdaptiveFetchCache(
      adaptiveFetch: Boolean,
      cursor: ResultCursor
  ): Unit = {
    cursor match {
      case portal: Portal =>
        val q = portal.getQuery()
        if (q != null) adaptiveFetchCache.removeQuery(adaptiveFetch, q)
      case _ => // no-op
    }
  }

  // ----- Startup message handling -----

  @throws[IOException]
  @throws[SQLException]
  def readStartupMessages(): Unit = {
    // In the libpq-backed driver, startup messages (ParameterStatus, BackendKeyData, etc.)
    // are already processed by libpq during connection establishment. Pull the values
    // libpq stashed and seed our connection state so the rest of the driver can rely on
    // getServerVersion(), getStandardConformingStrings(), etc.
    val conn = pgStream.getConn()

    // server_version (string) and server_version_num (int from libpq).
    val sv = readLibpqParameter(conn, "server_version")
    if (sv != null) {
      setServerVersion(sv.nn)
      onParameterStatus("server_version", sv.nn)
    }
    val svn = PQserverVersion(conn)
    if (svn != 0) {
      setServerVersionNum(svn)
      onParameterStatus("server_version_num", svn.toString)
    }

    // standard_conforming_strings — modern Postgres always reports "on", but be safe.
    val scs = readLibpqParameter(conn, "standard_conforming_strings")
    if (scs != null) {
      setStandardConformingStrings("on" == scs)
      onParameterStatus("standard_conforming_strings", scs.nn)
    }

    // TimeZone — best-effort mapping to java.util.TimeZone.
    //
    // Scala Native's java.time.ZoneId.of rejects a handful of IDs the JVM
    // silently resolves (e.g. `Etc/UTC`), and `TimeZone.getTimeZone` just
    // rethrows instead of falling back to GMT like the spec says. Normalize
    // a couple of common aliases so the startup handshake doesn't blow up.
    val tz = readLibpqParameter(conn, "TimeZone")
    if (tz != null) {
      val raw = tz.nn
      val normalized = raw match {
        case "Etc/UTC" | "Etc/UCT" | "Etc/Universal" | "Etc/Zulu" => "UTC"
        case "Etc/GMT" | "Etc/GMT+0" | "Etc/GMT-0" | "Etc/GMT0"   => "GMT"
        case other                                                => other
      }
      val resolved =
        try TimeZone.getTimeZone(normalized)
        catch { case _: Throwable => TimeZone.getTimeZone("GMT") }
      setTimeZone(resolved)
      onParameterStatus("TimeZone", raw)
    }

    // integer_datetimes — always "on" since PG 10.
    val idt = readLibpqParameter(conn, "integer_datetimes")
    if (idt != null) {
      this.integerDateTimes0 = "on" == idt
      onParameterStatus("integer_datetimes", idt.nn)
    }

    // application_name (may be empty if not set).
    val appName = readLibpqParameter(conn, "application_name")
    if (appName != null) {
      setApplicationName(appName.nn)
      onParameterStatus("application_name", appName.nn)
    }

    // client_encoding — surface in the parameter map for getParameterStatus(...).
    val clientEncoding = readLibpqParameter(conn, "client_encoding")
    if (clientEncoding != null) {
      onParameterStatus("client_encoding", clientEncoding.nn)
    }

    // Backend PID — libpq doesn't expose the cancel key (it manages cancellation
    // internally via PQcancel), so seed an empty key.
    val pid = PQbackendPID(conn)
    setBackendKeyData(pid, Array.emptyByteArray)
  }

  /** Read a libpq parameter status by name, returning null if libpq has no
    * value for it.
    */
  private def readLibpqParameter(conn: Ptr[PGconn], name: String): String |
    Null = Zone { z ?=>
    val ptr = PQparameterStatus(conn, toCString(name))
    if (ptr == null) null else fromCString(ptr)
  }

  @throws[IOException]
  @throws[SQLException]
  def receiveParameterStatus(): Unit = {
    // In the libpq-backed driver, parameter status is managed by libpq.
  }

  @deprecated("", "")
  @throws[IOException]
  override protected def sendCloseMessage(): Unit = {
    // In libpq-backed driver, close is handled via PGStream
  }

  def doSubprotocolBegin(): Unit = {
    // no-op in libpq-backed driver — transactions are managed through query execution
  }
}

object QueryExecutorImpl {
  private val LOGGER = Logger.getLogger(classOf[QueryExecutorImpl].getName)
  private val NO_FIELDS: Array[Field] = new Array[Field](0)

  // Canonicalize commonly seen strings
  Encoding.canonicalize("application_name")
  Encoding.canonicalize("client_encoding")
  Encoding.canonicalize("DateStyle")
  Encoding.canonicalize("integer_datetimes")
  Encoding.canonicalize("off")
  Encoding.canonicalize("on")
  Encoding.canonicalize("server_encoding")
  Encoding.canonicalize("server_version")
  Encoding.canonicalize("server_version_num")
  Encoding.canonicalize("standard_conforming_strings")
  Encoding.canonicalize("TimeZone")
  Encoding.canonicalize("UTF8")
  Encoding.canonicalize("UTF-8")
  Encoding.canonicalize("in_hot_standby")
}
