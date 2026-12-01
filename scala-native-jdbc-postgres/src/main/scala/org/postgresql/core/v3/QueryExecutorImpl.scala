/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

/*
 * STATE MACHINES IN QueryExecutorImpl
 * ====================================
 *
 * This class implements several interconnected state machines for managing PostgreSQL V3 protocol communication:
 *
 * 1. TRANSACTION STATE MACHINE
 *    Tracks the current transaction state via TransactionState enum:
 *    - IDLE: No active transaction (server sends 'I' in ReadyForQuery)
 *    - OPEN: Transaction in progress (server sends 'T' in ReadyForQuery)
 *    - FAILED: Transaction failed, requires rollback (server sends 'E' in ReadyForQuery)
 *    Transitions occur in receiveRFQ() based on server's ReadyForQuery response.
 *
 * 2. QUERY EXECUTION STATE MACHINE (Extended Query Protocol)
 *    Manages the lifecycle of prepared statement execution through pending queues:
 *    - pendingParseQueue: Tracks Parse messages awaiting ParseComplete
 *    - pendingBindQueue: Tracks Bind messages awaiting BindComplete
 *    - pendingDescribeStatementQueue: Tracks Describe(Statement) awaiting ParameterDescription
 *    - pendingDescribePortalQueue: Tracks Describe(Portal) awaiting RowDescription/NoData
 *    - pendingExecuteQueue: Tracks Execute messages awaiting DataRow /CommandComplete
  *    Flow: Parse - Bind - Describe - Execute - Sync - ReadyForQuery
  *
  * 3. MESSAGE PROCESSING STATE MACHINE
  *    Core loop in processResults() that processes backend responses:
  *    - Reads message type character from stream
  *    - Dispatches to appropriate handler based on message type
  *    - Updates pending queues as responses arrive
  *    - Continues until ReadyForQuery (endQuery = true)
  *
  * 4. COPY PROTOCOL STATE MACHINE
  *    Managed by processCopyResults() for COPY operations:
  *    - CopyInResponse -> CopyData* -> CopyDone -> CommandComplete (COPY FROM STDIN)
  *    - CopyOutResponse -> CopyData* -> CopyDone -> CommandComplete (COPY TO STDOUT)
  *    - CopyBothResponse -> bidirectional CopyData (replication protocol)
  *    Connection is locked during COPY via lock()/unlock() to prevent concurrent access.
  *
  * 5. CONNECTION LOCK STATE MACHINE
  *    Prevents concurrent operations during multi-step protocols:
  *    - Unlocked: lockedFor == null, connection available
  *    - Locked: lockedFor != null, held by specific operation (e.g., CopyOperation)
  *    Methods: lock(), unlock(), waitOnLock(), hasLock()
  *
  * 6. AUTOSAVE STATE MACHINE
  *    When AutoSave is enabled, wraps queries in savepoints:
  *    - Send SAVEPOINT PGJDBC_AUTOSAVE before query
  *    - Execute query
  *    - On success: RELEASE SAVEPOINT (if cleanupSavePoints enabled)
  *    - On failure: ROLLBACK TO SAVEPOINT PGJDBC_AUTOSAVE
  *
  * 7. DEADLOCK PREVENTION STATE MACHINE
  *    Prevents client/server deadlock via buffer management:
  *    - Tracks estimatedReceiveBufferBytes (accumulated response size)
  *    - When exceeds MAX_BUFFERED_RECV_BYTES (64KB), forces Sync and processes results
  *    - Resets counter after consuming server responses
  *    - Ensures server doesn't block on write while client blocks on write
  */

package org.postgresql.core.v3

import org.postgresql.PGProperty
import org.postgresql.copy.{CopyIn, CopyOperation, CopyOut}
import org.postgresql.core.{
  CommandCompleteParser,
  Encoding,
  EncodingPredictor,
  Field,
  NativeQuery,
  Notification,
  Oid,
  PGBindException,
  PGStream,
  ParameterList,
  Parser,
  PgMessageType,
  ProtocolVersion,
  Query,
  QueryExecutor,
  QueryExecutorBase,
  ReplicationProtocol,
  ResultCursor,
  ResultHandler,
  ResultHandlerBase,
  ResultHandlerDelegate,
  SqlCommand,
  SqlCommandType,
  TransactionState,
  Tuple
}
import org.postgresql.core.v3.adaptivefetch.AdaptiveFetchCache
import org.postgresql.core.v3.replication.V3ReplicationProtocol
import org.postgresql.jdbc.{
  AutoSave,
  BatchResultHandler,
  PreferQueryMode,
  ResourceLock,
  TimestampUtils
}
import org.postgresql.util.{
  ByteStreamWriter,
  GT,
  PSQLException,
  PSQLState,
  PSQLWarning,
  ServerErrorMessage
}
import org.postgresql.util.internal.{IntSet, SourceStreamIOException}
import org.postgresql.util.internal.Nullness.castNonNull

import java.io.IOException
import java.lang.ref.{Reference, ReferenceQueue, WeakReference}
import java.net.{Socket, SocketException, SocketTimeoutException}
import java.nio.charset.StandardCharsets
import java.sql.{SQLException, SQLWarning}
import java.util.{
  ArrayDeque,
  ArrayList,
  Collections,
  Deque,
  HashMap,
  List as JList,
  Locale,
  Objects,
  Properties,
  Set as JSet,
  TimeZone
}
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.{Level, Logger}

import scala.util.boundary
import scala.util.boundary.break

/** QueryExecutor implementation for the V3 protocol.
  */
class QueryExecutorImpl(
    pgStream: PGStream,
    cancelSignalTimeout: Int,
    info: Properties
) extends QueryExecutorBase(pgStream, cancelSignalTimeout, info) {
  import QueryExecutorImpl.*
  import QueryExecutor.*

  // Scala Native: Java runs the static initializer (which canonicalizes the common parameter names)
  // before the first instance is built; a Scala companion is initialized only when first referenced,
  // which here would be after the first ParameterStatus strings were read. Touch it first.
  QueryExecutorImpl.ensureInitialized()

  /** TimeZone of the current connection (TimeZone backend parameter).
    */
  private var timeZone: TimeZone | Null = null

  /** application_name connection property.
    */
  private var applicationName: String | Null = null

  /** True if server uses integers for date and time fields. False if server
    * uses double.
    */
  private var integerDateTimes: Boolean = false

  /** Bit set that has a bit set for each oid which should be received using
    * binary format.
    */
  private val useBinaryReceiveForOids: IntSet = new IntSet()

  /** Bit set that has a bit set for each oid which should be sent using binary
    * format.
    */
  private val useBinarySendForOids: IntSet = new IntSet()

  /** This is a fake query object so processResults can distinguish
    * "ReadyForQuery" messages from Sync messages vs from simple execute (aka
    * 'Q').
    */
  private val sync: SimpleQuery =
    createQuery("SYNC", false, true).query.asInstanceOf[SimpleQuery]

  private var deallocateEpoch: Short = 0

  /** This caches the latest observed {@code set search_path} query so the
    * reset of prepared statement cache can be skipped if using repeated calls
    * for the same {@code set search_path} value.
    */
  private var lastSetSearchPathQuery: String | Null = null

  /** The exception that caused the last transaction to fail.
    */
  private var transactionFailCause: SQLException | Null = null

  /** {@code CommandComplete(B)} messages are quite common, so we reuse instance
    * to parse those
    */
  private val commandCompleteParser: CommandCompleteParser =
    new CommandCompleteParser()

  // Constructor body of pgjdbc (statements before readStartupMessages()).
  // readStartupMessages() itself is invoked as the last statement of this
  // class body, so that every field initializer has run first, as in Java.
  private val adaptiveFetchCache: AdaptiveFetchCache = {
    val maxResultBuffer = pgStream.getMaxResultBuffer()
    new AdaptiveFetchCache(maxResultBuffer, info)
  }

  private val allowEncodingChanges: Boolean =
    PGProperty.ALLOW_ENCODING_CHANGES.getBoolean(info)
  private val cleanupSavePoints: Boolean =
    PGProperty.CLEANUP_SAVEPOINTS.getBoolean(info)
  // assignment, argument
  private val replicationProtocol: ReplicationProtocol =
    new V3ReplicationProtocol(this, pgStream)

  override def getProtocolVersion(): ProtocolVersion = protocolVersion

  /** Supplement to synchronization of public methods on current QueryExecutor.
    *
    * <p>Necessary for keeping the connection intact between calls to public
    * methods sharing a state such as COPY subprotocol. waitOnLock() must be
    * called at beginning of each connection access point.</p>
    *
    * <p>Public methods sharing that state must then be synchronized among
    * themselves. Normal method synchronization typically suffices for
    * that.</p>
    *
    * <p>See notes on related methods as well as currentCopy() below.</p>
    */
  private var lockedFor: AnyRef | Null = null

  /** Obtain lock over this connection for given object, blocking to wait if
    * necessary.
    *
    * @param obtainer
    *   object that gets the lock. Normally current thread.
    * @throws PSQLException
    *   when already holding the lock or getting interrupted.
    */
  @throws[PSQLException]
  private def lock(obtainer: AnyRef): Unit = {
    if (lockedFor eq obtainer) {
      throw new PSQLException(
        GT.tr("Tried to obtain lock while already holding it"),
        PSQLState.OBJECT_NOT_IN_STATE
      )

    }
    waitOnLock()
    lockedFor = obtainer
  }

  /** Release lock on this connection presumably held by given object.
    *
    * @param holder
    *   object that holds the lock. Normally current thread.
    * @throws PSQLException
    *   when this thread does not hold the lock
    */
  @throws[PSQLException]
  private def unlock(holder: AnyRef): Unit = {
    if (lockedFor ne holder) {
      throw new PSQLException(
        GT.tr("Tried to break lock on database connection"),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }
    lockedFor = null
    lockCondition.signal()
  }

  /** Wait until our lock is released. Execution of a single synchronized method
    * can then continue without further ado. Must be called at beginning of
    * each synchronized public method.
    */
  @throws[PSQLException]
  private def waitOnLock(): Unit = {
    while (lockedFor != null) {
      try {
        lockCondition.await()
      } catch {
        case ie: InterruptedException =>
          Thread.currentThread().interrupt()
          throw new PSQLException(
            GT.tr(
              "Interrupted while waiting to obtain lock on database connection"
            ),
            PSQLState.OBJECT_NOT_IN_STATE,
            ie
          )
      }
    }
  }

  /** @param holder
    *   object assumed to hold the lock
    * @return
    *   whether given object actually holds the lock
    */
  private[v3] def hasLockOn(holder: AnyRef | Null): Boolean = {
    val ignore = lock.obtain()
    try {
      lockedFor eq holder
    } finally {
      ignore.close()
    }
  }

  /** @param holder
    *   object assumed to hold the lock
    * @return
    *   whether given object actually holds the lock
    */
  private def hasLock(holder: AnyRef | Null): Boolean =
    lockedFor eq holder

  //
  // Query parsing
  //

  @throws[SQLException]
  override def createSimpleQuery(sql: String): Query = {
    val queries = Parser.parseJdbcSql(
      sql,
      getStandardConformingStrings(),
      false,
      true,
      isReWriteBatchedInsertsEnabled(),
      getQuoteReturningIdentifiers()
    )
    wrap(queries)
  }

  override def wrap(queries: JList[NativeQuery]): Query = boundary {
    if (queries.isEmpty()) {
      // Empty query
      break(emptyQuery)
    }
    if (queries.size() == 1) {
      val firstQuery = queries.get(0)
      if (
        isReWriteBatchedInsertsEnabled()
        && firstQuery.getCommand().isBatchedReWriteCompatible()
      ) {
        val valuesBraceOpenPosition =
          firstQuery.getCommand().getBatchRewriteValuesBraceOpenPosition()
        val valuesBraceClosePosition =
          firstQuery.getCommand().getBatchRewriteValuesBraceClosePosition()
        break(
          new BatchedQuery(
            firstQuery,
            this,
            valuesBraceOpenPosition,
            valuesBraceClosePosition,
            isColumnSanitiserDisabled()
          )
        )
      } else {
        break(new SimpleQuery(firstQuery, this, isColumnSanitiserDisabled()))
      }
    }

    // Multiple statements.
    val subqueries = new Array[SimpleQuery](queries.size())
    val offsets = new Array[Int](subqueries.length)
    var offset = 0
    var i = 0
    while (i < queries.size()) {
      val nativeQuery = queries.get(i)
      offsets(i) = offset
      subqueries(i) =
        new SimpleQuery(nativeQuery, this, isColumnSanitiserDisabled())
      offset += nativeQuery.bindPositions.length
      i += 1
    }

    new CompositeQuery(subqueries, offsets)
  }

  //
  // Query execution
  //

  private def updateQueryMode(flags: Int): Int =
    getPreferQueryMode() match {
      case PreferQueryMode.SIMPLE =>
        flags | QUERY_EXECUTE_AS_SIMPLE
      case _ =>
        flags
    }

  @throws[SQLException]
  override def execute(
      query: Query,
      parameters: ParameterList | Null,
      handler: ResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int
  ): Unit =
    execute(query, parameters, handler, maxRows, fetchSize, flags, false)

  @throws[SQLException]
  override def execute(
      query: Query,
      parameters0: ParameterList | Null,
      handler0: ResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags0: Int,
      adaptiveFetch: Boolean
  ): Unit = {
    var parameters = parameters0
    var handler = handler0
    var flags = flags0
    val ignore = lock.obtain()
    try {
      waitOnLock()
      if (LOGGER.isLoggable(Level.FINEST)) {
        LOGGER.log(
          Level.FINEST,
          "  simple execute, handler={0}, maxRows={1}, fetchSize={2}, flags={3}",
          Array[AnyRef](
            handler,
            Integer.valueOf(maxRows),
            Integer.valueOf(fetchSize),
            Integer.valueOf(flags)
          )
        )
      }

      if (parameters == null) {
        parameters = SimpleQuery.NO_PARAMETERS
      }

      flags = updateQueryMode(flags)

      val describeOnly = (QUERY_DESCRIBE_ONLY & flags) != 0

      parameters.asInstanceOf[V3ParameterList].convertFunctionOutParameters()

      // Check parameters are all set..
      if (!describeOnly) {
        parameters.asInstanceOf[V3ParameterList].checkAllParametersSet()
      }

      var autosave = false
      try {
        try {
          handler = sendQueryPreamble(handler, flags)
          autosave = sendAutomaticSavepoint(query, flags)
          sendQuery(
            query,
            parameters.asInstanceOf[V3ParameterList],
            maxRows,
            fetchSize,
            flags,
            handler,
            null,
            adaptiveFetch
          )
          if ((flags & QueryExecutor.QUERY_EXECUTE_AS_SIMPLE) != 0) {
            // Sync message is not required for 'Q' execution as 'Q' ends with ReadyForQuery message
            // on its own
          } else {
            sendSync()
          }
          processResults(handler, flags, adaptiveFetch)
          estimatedReceiveBufferBytes = 0
        } catch {
          case se: PGBindException =>
            // There are three causes of this error, an
            // invalid total Bind message length, a
            // BinaryStream that cannot provide the amount
            // of data claimed by the length argument, and
            // a BinaryStream that throws an Exception
            // when reading.
            //
            // We simply do not send the Execute message
            // so we can just continue on as if nothing
            // has happened. Perhaps we need to
            // introduce an error here to force the
            // caller to rollback if there is a
            // transaction in progress?
            //
            sendSync()
            processResults(handler, flags, adaptiveFetch)
            estimatedReceiveBufferBytes = 0
            handler
              .handleError(
                new PSQLException(
                  GT.tr("Unable to bind parameter values for statement."),
                  PSQLState.INVALID_PARAMETER_VALUE,
                  se.getIOException()
                )
              )
        }
      } catch {
        case e: IOException =>
          abort()
          handler.handleError(
            new PSQLException(
              GT.tr("An I/O error occurred while sending to the backend."),
              PSQLState.CONNECTION_FAILURE,
              e
            )
          )
      }

      try {
        handler.handleCompletion()
        if (cleanupSavePoints) {
          releaseSavePoint(autosave)
        }
      } catch {
        case e: SQLException =>
          rollbackIfRequired(autosave, e)
      }
    } finally {
      ignore.close()
    }
  }

  @throws[IOException]
  private def sendAutomaticSavepoint(query: Query, flags: Int): Boolean = {
    if (shouldCreateAutomaticSavepoint(query, flags)) {
      sendOneQuery(
        autoSaveQuery,
        SimpleQuery.NO_PARAMETERS,
        1,
        0,
        QUERY_NO_RESULTS | QUERY_NO_METADATA | QUERY_EXECUTE_AS_SIMPLE
      )
      true
    } else {
      false
    }
  }

  private def shouldCreateAutomaticSavepoint(query: Query, flags: Int): Boolean =
    boundary {
      if (getAutoSave() == AutoSave.NEVER) {
        break(false)
      }
      if (!isTransactionActive(flags)) {
        break(false)
      }
      if (isSpecialQuery(query)) {
        break(false)
      }
      getAutoSave() == AutoSave.ALWAYS || queryMightFail(query)
    }

  private def isTransactionActive(flags: Int): Boolean =
    (flags & QueryExecutor.QUERY_SUPPRESS_BEGIN) == 0 ||
      getTransactionState() == TransactionState.OPEN

  private def isSpecialQuery(query: Query): Boolean = boundary {
    if (query eq restoreToAutoSave) {
      break(true)
    }
    val sql = query.getNativeSql()
    // SET TRANSACTION ISOLATION LEVEL and SET SESSION CHARACTERISTICS cannot be called in subtransaction
    // SAVEPOINT commands cannot use autosave because:
    // - SAVEPOINT: releasing the autosave would destroy the user's savepoint (created after autosave)
    // - RELEASE SAVEPOINT: same issue, plus the released savepoint might no longer exist
    // - ROLLBACK TO SAVEPOINT: destroys savepoints created after the target, including autosave
    "COMMIT".equalsIgnoreCase(sql) ||
    startsWithIgnoreCase(sql, "SET TRANSACTION") ||
    startsWithIgnoreCase(sql, "SET SESSION CHARACTERISTICS") ||
    startsWithIgnoreCase(sql, "SAVEPOINT") ||
    startsWithIgnoreCase(sql, "RELEASE") ||
    startsWithIgnoreCase(sql, "ROLLBACK TO SAVEPOINT")
  }

  // If query has no resulting fields, it cannot fail with 'cached plan must not change result type'
  // thus no need to set a savepoint before such query
  private def queryMightFail(query: Query): Boolean =
    !query.isInstanceOf[SimpleQuery] ||
      query.asInstanceOf[SimpleQuery].getFields() != null

  @throws[SQLException]
  private def releaseSavePoint(autosave: Boolean): Unit = boundary {
    if (!shouldReleaseSavepoint(autosave)) {
      break()
    }
    try {
      sendOneQuery(
        releaseAutoSave,
        SimpleQuery.NO_PARAMETERS,
        1,
        0,
        QUERY_NO_RESULTS | QUERY_NO_METADATA | QUERY_EXECUTE_AS_SIMPLE
      )
    } catch {
      case ex: IOException =>
        throw new PSQLException(
          GT.tr("Error releasing savepoint"),
          PSQLState.IO_ERROR
        )
    }
  }

  private def shouldReleaseSavepoint(autosave: Boolean): Boolean =
    autosave &&
      getAutoSave() == AutoSave.ALWAYS &&
      getTransactionState() == TransactionState.OPEN

  @throws[SQLException]
  private def rollbackIfRequired(autosave: Boolean, e: SQLException): Unit = {
    if (shouldRollbackToSavepoint(autosave, e)) {
      try {
        // ROLLBACK and AUTOSAVE are executed as simple always to overcome "statement no longer exists S_xx"
        execute(
          restoreToAutoSave,
          SimpleQuery.NO_PARAMETERS,
          new ResultHandlerDelegate(null),
          1,
          0,
          QUERY_NO_RESULTS | QUERY_NO_METADATA | QUERY_EXECUTE_AS_SIMPLE
        )
      } catch {
        case e2: SQLException =>
          // That's O(N), sorry
          e.setNextException(e2)
      }
    }
    throw e
  }

  private def shouldRollbackToSavepoint(
      autosave: Boolean,
      e: SQLException
  ): Boolean =
    autosave &&
      getTransactionState() == TransactionState.FAILED &&
      (getAutoSave() == AutoSave.ALWAYS || willHealOnRetry(e))

  // Deadlock avoidance:
  //
  // It's possible for the send and receive streams to get "deadlocked" against each other since
  // we do not have a separate thread. The scenario is this: we have two streams:
  //
  // driver -> TCP buffering -> server
  // server -> TCP buffering -> driver
  //
  // The server behaviour is roughly:
  // while true:
  // read message
  // execute message
  // write results
  //
  // If the server -> driver stream has a full buffer, the write will block.
  // If the driver is still writing when this happens, and the driver -> server
  // stream also fills up, we deadlock: the driver is blocked on write() waiting
  // for the server to read some more data, and the server is blocked on write()
  // waiting for the driver to read some more data.
  //
  // To avoid this, we guess at how much response data we can request from the
  // server before the server -> driver stream's buffer is full (MAX_BUFFERED_RECV_BYTES).
  // This is the point where the server blocks on write and stops reading data. If we
  // reach this point, we force a Sync message and read pending data from the server
  // until ReadyForQuery, then go back to writing more queries unless we saw an error.
  //
  // This is not 100% reliable -- it's only done in the batch-query case and only
  // at a reasonably high level (per query, not per message), and it's only an estimate
  // -- so it might break. To do it correctly in all cases would seem to require a
  // separate send or receive thread as we can only do the Sync-and-read-results
  // operation at particular points, and also as we don't really know how much data
  // the server is sending.
  //
  // Our message size estimation is coarse, and disregards asynchronous
  // notifications, warnings/info/debug messages, etc, so the response size may be
  // quite different from the 250 bytes assumed here even for queries that don't
  // return data.
  //
  // See github issue #194 and #195 .
  //
  // Assume 64k server->client buffering, which is extremely conservative. A typical
  // system will have 200kb or more of buffers for its receive buffers, and the sending
  // system will typically have the same on the send side, giving us 400kb or to work
  // with. (We could check Java's receive buffer size, but prefer to assume a very
  // conservative buffer instead, and we don't know how big the server's send
  // buffer is.)
  //
  // (MAX_BUFFERED_RECV_BYTES and NODATA_QUERY_RESPONSE_SIZE_BYTES are in the companion object.)

  @throws[SQLException]
  override def execute(
      queries: Array[Query],
      parameterLists: Array[ParameterList | Null],
      batchHandler: BatchResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int
  ): Unit =
    execute(
      queries,
      parameterLists,
      batchHandler,
      maxRows,
      fetchSize,
      flags,
      false
    )

  @throws[SQLException]
  override def execute(
      queries: Array[Query],
      parameterLists: Array[ParameterList | Null],
      batchHandler: BatchResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags0: Int,
      adaptiveFetch: Boolean
  ): Unit = {
    var flags = flags0
    val ignore = lock.obtain()
    try {
      waitOnLock()
      if (LOGGER.isLoggable(Level.FINEST)) {
        LOGGER.log(
          Level.FINEST,
          "  batch execute {0} queries, handler={1}, maxRows={2}, fetchSize={3}, flags={4}",
          Array[AnyRef](
            Integer.valueOf(queries.length),
            batchHandler,
            Integer.valueOf(maxRows),
            Integer.valueOf(fetchSize),
            Integer.valueOf(flags)
          )
        )
      }

      flags = updateQueryMode(flags)

      val describeOnly = (QUERY_DESCRIBE_ONLY & flags) != 0
      // Check parameters and resolve OIDs.
      if (!describeOnly) {
        for (parameterList <- parameterLists) {
          if (parameterList != null) {
            parameterList.asInstanceOf[V3ParameterList].checkAllParametersSet()
          }
        }
      }

      var autosave = false
      var handler: ResultHandler = batchHandler
      try {
        handler = sendQueryPreamble(batchHandler, flags)
        autosave = sendAutomaticSavepoint(queries(0), flags)
        estimatedReceiveBufferBytes = 0

        boundary {
          var i = 0
          while (i < queries.length) {
            val query = queries(i)
            var parameters =
              parameterLists(i).asInstanceOf[V3ParameterList | Null]
            if (parameters == null) {
              parameters = SimpleQuery.NO_PARAMETERS
            }

            sendQuery(
              query,
              parameters,
              maxRows,
              fetchSize,
              flags,
              handler,
              batchHandler,
              adaptiveFetch
            )

            if (handler.getException() != null) {
              break()
            }
            i += 1
          }
        }

        if (handler.getException() == null) {
          if ((flags & QueryExecutor.QUERY_EXECUTE_AS_SIMPLE) != 0) {
            // Sync message is not required for 'Q' execution as 'Q' ends with ReadyForQuery message
            // on its own
          } else {
            sendSync()
          }
          processResults(handler, flags, adaptiveFetch)
          estimatedReceiveBufferBytes = 0
        }
      } catch {
        case e: IOException =>
          abort()
          handler.handleError(
            new PSQLException(
              GT.tr("An I/O error occurred while sending to the backend."),
              PSQLState.CONNECTION_FAILURE,
              e
            )
          )
      }

      try {
        handler.handleCompletion()
        if (cleanupSavePoints) {
          releaseSavePoint(autosave)
        }
      } catch {
        case e: SQLException =>
          rollbackIfRequired(autosave, e)
      }
    } finally {
      ignore.close()
    }
  }

  @throws[IOException]
  private def sendQueryPreamble(
      delegateHandler: ResultHandler,
      flags: Int
  ): ResultHandler = boundary {
    // First, send CloseStatements for finalized SimpleQueries that had statement names assigned.
    processDeadParsedQueries()
    processDeadPortals()

    // Send BEGIN on first statement in transaction.
    if (
      (flags & QueryExecutor.QUERY_SUPPRESS_BEGIN) != 0
      || getTransactionState() != TransactionState.IDLE
    ) {
      break(delegateHandler)
    }

    var beginFlags = QueryExecutor.QUERY_NO_METADATA
    if ((flags & QueryExecutor.QUERY_ONESHOT) != 0) {
      beginFlags |= QueryExecutor.QUERY_ONESHOT
    }

    beginFlags |= QueryExecutor.QUERY_EXECUTE_AS_SIMPLE

    beginFlags = updateQueryMode(beginFlags)

    val beginQuery: SimpleQuery =
      if ((flags & QueryExecutor.QUERY_READ_ONLY_HINT) == 0)
        beginTransactionQuery
      else beginReadOnlyTransactionQuery

    sendOneQuery(beginQuery, SimpleQuery.NO_PARAMETERS, 0, 0, beginFlags)

    // Insert a handler that intercepts the BEGIN.
    new ResultHandlerDelegate(delegateHandler) {
      private var sawBegin: Boolean = false

      override def handleResultRows(
          fromQuery: Query,
          fields: Array[Field],
          tuples: JList[Tuple],
          cursor: ResultCursor | Null
      ): Unit = {
        if (sawBegin) {
          super.handleResultRows(fromQuery, fields, tuples, cursor)
        }
      }

      override def handleCommandStatus(
          status: String,
          updateCount: Long,
          insertOID: Long
      ): Unit = {
        if (!sawBegin) {
          sawBegin = true
          if (!"BEGIN".equals(status)) {
            handleError(
              new PSQLException(
                GT.tr("Expected command status BEGIN, got {0}.", status),
                PSQLState.PROTOCOL_VIOLATION
              )
            )
          }
        } else {
          super.handleCommandStatus(status, updateCount, insertOID)
        }
      }
    }
  }

  //
  // Fastpath
  //

  @throws[SQLException]
  override def fastpathCall(
      fnid: Int,
      parameters: ParameterList,
      suppressBegin: Boolean
  ): Array[Byte] | Null = {
    val ignore = lock.obtain()
    try {
      waitOnLock()
      if (!suppressBegin) {
        doSubprotocolBegin()
      }
      try {
        // Process any pending responses from simple queries (e.g., RELEASE SAVEPOINT
        // from cleanupSavepoints). These responses would otherwise be misinterpreted
        // by receiveFastpathResult(). See https://github.com/pgjdbc/pgjdbc/issues/3910
        if (!pendingExecuteQueue.isEmpty()) {
          processResults(new ResultHandlerBase(), 0)
        }
        sendFastpathCall(fnid, parameters.asInstanceOf[SimpleParameterList])
        receiveFastpathResult()
      } catch {
        case ioe: IOException =>
          abort()
          throw new PSQLException(
            GT.tr("An I/O error occurred while sending to the backend."),
            PSQLState.CONNECTION_FAILURE,
            ioe
          )
      }
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  def doSubprotocolBegin(): Unit = {
    if (getTransactionState() == TransactionState.IDLE) {

      LOGGER.log(Level.FINEST, "Issuing BEGIN before fastpath or copy call.")

      val handler: ResultHandler = new ResultHandlerBase() {
        private var sawBegin: Boolean = false

        override def handleCommandStatus(
            status: String,
            updateCount: Long,
            insertOID: Long
        ): Unit = {
          if (!sawBegin) {
            if (!"BEGIN".equals(status)) {
              handleError(
                new PSQLException(
                  GT.tr("Expected command status BEGIN, got {0}.", status),
                  PSQLState.PROTOCOL_VIOLATION
                )
              )
            }
            sawBegin = true
          } else {
            handleError(
              new PSQLException(
                GT.tr("Unexpected command status: {0}.", status),
                PSQLState.PROTOCOL_VIOLATION
              )
            )
          }
        }

        override def handleWarning(warning: SQLWarning): Unit = {
          // we don't want to ignore warnings and it would be tricky
          // to chain them back to the connection, so since we don't
          // expect to get them in the first place, we just consider
          // them errors.
          handleError(warning)
        }
      }

      try {
        /* Send BEGIN with simple protocol preferred */
        var beginFlags = QueryExecutor.QUERY_NO_METADATA |
          QueryExecutor.QUERY_ONESHOT |
          QueryExecutor.QUERY_EXECUTE_AS_SIMPLE
        beginFlags = updateQueryMode(beginFlags)
        sendOneQuery(
          beginTransactionQuery,
          SimpleQuery.NO_PARAMETERS,
          0,
          0,
          beginFlags
        )
        sendSync()
        processResults(handler, 0)
        estimatedReceiveBufferBytes = 0
      } catch {
        case ioe: IOException =>
          throw new PSQLException(
            GT.tr("An I/O error occurred while sending to the backend."),
            PSQLState.CONNECTION_FAILURE,
            ioe
          )
      }
    }

  }

  override def createFastpathParameters(count: Int): ParameterList =
    new SimpleParameterList(count, this)

  @throws[SQLException]
  @throws[IOException]
  private def sendFastpathCall(fnid: Int, params: SimpleParameterList): Unit = {
    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(
        Level.FINEST,
        " FE=> FunctionCall({0}, {1} params)",
        Array[AnyRef](
          Integer.valueOf(fnid),
          Integer.valueOf(params.getParameterCount())
        )
      )
    }

    //
    // Total size = 4 (length)
    // + 4 (function OID)
    // + 2 (format code count) + N * 2 (format codes)
    // + 2 (parameter count) + encodedSize (parameters)
    // + 2 (result format)

    val paramCount = params.getParameterCount()
    var encodedSize = 0
    var i = 1
    while (i <= paramCount) {
      if (params.isNull(i)) {
        encodedSize += 4
      } else {
        encodedSize += 4 + params.getV3Length(i)
      }
      i += 1
    }

    pgStream.sendChar(PgMessageType.FUNCTION_CALL_REQ)
    pgStream.sendInteger4(4 + 4 + 2 + 2 * paramCount + 2 + encodedSize + 2)
    pgStream.sendInteger4(fnid)
    pgStream.sendInteger2(paramCount)
    i = 1
    while (i <= paramCount) {
      pgStream.sendInteger2(if (params.isBinary(i)) 1 else 0)
      i += 1
    }
    pgStream.sendInteger2(paramCount)
    i = 1
    while (i <= paramCount) {
      if (params.isNull(i)) {
        pgStream.sendInteger4(-1)
      } else {
        pgStream.sendInteger4(params.getV3Length(i)) // Parameter size
        params.writeV3Value(i, pgStream)
      }
      i += 1
    }
    pgStream.sendInteger2(1) // Binary result format
    pgStream.flush()
  }

  // Just for API compatibility with previous versions.
  @throws[SQLException]
  override def processNotifies(): Unit =
    processNotifies(-1)

  /** @param timeoutMillis
    *   when &gt; 0, block for this time when =0, block forever when &lt; 0,
    *   don't block
    */
  @throws[SQLException]
  override def processNotifies(timeoutMillis0: Int): Unit = {
    var timeoutMillis = timeoutMillis0
    val ignore = lock.obtain()
    try {
      boundary {
        waitOnLock()
        // Asynchronous notifies only arrive when we are not in a transaction
        if (getTransactionState() != TransactionState.IDLE) {
          break()
        }

        if (hasNotifications()) {
          // No need to timeout when there are already notifications. We just check for more in this case.
          timeoutMillis = -1
        }

        val useTimeout = timeoutMillis > 0
        var startTime = 0L
        var oldTimeout = 0
        if (useTimeout) {
          startTime = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
          try {
            oldTimeout = pgStream.getSocket().getSoTimeout()
          } catch {
            case e: SocketException =>
              throw new PSQLException(
                GT.tr(
                  "An error occurred while trying to get the socket "
                    + "timeout."
                ),
                PSQLState.CONNECTION_FAILURE,
                e
              )
          }
        }

        try {
          while (timeoutMillis >= 0 || pgStream.hasMessagePending()) {
            if (useTimeout && timeoutMillis >= 0) {
              setSocketTimeout(timeoutMillis)
            }
            val c = pgStream.receiveChar()
            if (useTimeout && timeoutMillis >= 0) {
              setSocketTimeout(0) // Don't timeout after first char
            }
            c match {
              case 'A' => // Asynchronous Notify
                receiveAsyncNotify()
                timeoutMillis = -1
              // continue (the Java `continue` here is the last statement of the loop body)
              case 'E' =>
                // Error Response (response to pretty much everything; backend then skips until Sync)
                throw receiveErrorResponse()
              case 'N' => // Notice Response (warnings / info)
                val warning = receiveNoticeResponse()
                addWarning(warning)
                if (useTimeout) {
                  val newTimeMillis =
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
                  timeoutMillis += (startTime - newTimeMillis).toInt // Overflows after 49 days, ignore that
                  startTime = newTimeMillis
                  if (timeoutMillis == 0) {
                    timeoutMillis = -1 // Don't accidentally wait forever
                  }
                }
              case _ =>
                throw new PSQLException(
                  GT.tr(
                    "Unknown Response Type {0}.",
                    Character.valueOf(c.toChar)
                  ),
                  PSQLState.CONNECTION_FAILURE
                )
            }
          }
        } catch {
          case ioe: SocketTimeoutException =>
          // No notifications this time...
          case ioe: IOException =>
            throw new PSQLException(
              GT.tr("An I/O error occurred while sending to the backend."),
              PSQLState.CONNECTION_FAILURE,
              ioe
            )
        } finally {
          if (useTimeout) {
            setSocketTimeout(oldTimeout)
          }
        }
      }
    } finally {
      ignore.close()
    }
  }

  @throws[PSQLException]
  private def setSocketTimeout(millis: Int): Unit = {
    try {
      val s: Socket = pgStream.getSocket()
      if (!s.isClosed()) { // Is this check required?
        pgStream.setNetworkTimeout(millis)
      }
    } catch {
      case e: IOException =>
        throw new PSQLException(
          GT.tr("An error occurred while trying to reset the socket timeout."),
          PSQLState.CONNECTION_FAILURE,
          e
        )
    }
  }

  @throws[IOException]
  @throws[SQLException]
  private def receiveFastpathResult(): Array[Byte] | Null = {
    var endQuery = false
    var error: SQLException | Null = null
    var returnValue: Array[Byte] | Null = null

    while (!endQuery) {
      val c = pgStream.receiveChar()
      c match {
        case PgMessageType.ASYNCHRONOUS_NOTICE =>
          receiveAsyncNotify()

        case PgMessageType.ERROR_RESPONSE =>
          // response to pretty much everything; backend then skips until Sync
          val newError = receiveErrorResponse()
          if (error == null) {
            error = newError
          } else {
            error.setNextException(newError)
          }
        // keep processing

        case PgMessageType.NOTICE_RESPONSE => // warnings / info
          val warning = receiveNoticeResponse()
          addWarning(warning)

        case PgMessageType.READY_FOR_QUERY_RESPONSE => // eventual response to Sync
          receiveRFQ()
          endQuery = true

        case PgMessageType.FUNCTION_CALL_RESPONSE =>
          // @SuppressWarnings("unused")
          val msgLen = pgStream.receiveInteger4()
          val valueLen = pgStream.receiveInteger4()

          LOGGER.log(
            Level.FINEST,
            " <=BE FunctionCallResponse({0} bytes)",
            Integer.valueOf(valueLen)
          )

          if (valueLen != -1) {
            val buf = new Array[Byte](valueLen)
            pgStream.receive(buf, 0, valueLen)
            returnValue = buf
          }

        case PgMessageType.PARAMETER_STATUS_RESPONSE => // Parameter Status
          try {
            receiveParameterStatus()
          } catch {
            case e: SQLException =>
              if (error == null) {
                error = e
              } else {
                error.setNextException(e)
              }
              endQuery = true
          }

        case _ =>
          throw new PSQLException(
            GT.tr("Unknown Response Type {0}.", Character.valueOf(c.toChar)),
            PSQLState.CONNECTION_FAILURE
          )
      }

    }

    // did we get an error during this query?
    if (error != null) {
      throw error
    }

    returnValue
  }

  //
  // Copy subprotocol implementation
  //

  /** Sends given query to BE to start, initialize and lock connection for a
    * CopyOperation.
    *
    * @param sql
    *   COPY FROM STDIN / COPY TO STDOUT statement
    * @return
    *   CopyIn or CopyOut operation object
    * @throws SQLException
    *   on failure
    */
  @throws[SQLException]
  override def startCopy(sql: String, suppressBegin: Boolean): CopyOperation = {
    val ignore = lock.obtain()
    try {
      waitOnLock()
      if (!suppressBegin) {
        doSubprotocolBegin()
      }
      val buf = sql.getBytes(StandardCharsets.UTF_8)

      try {
        // Process any pending responses from simple queries (e.g., RELEASE SAVEPOINT
        // from cleanupSavepoints). These responses would otherwise be misinterpreted
        // by processCopyResults(). See https://github.com/pgjdbc/pgjdbc/issues/3910
        if (!pendingExecuteQueue.isEmpty()) {
          processResults(new ResultHandlerBase(), 0)
        }
        LOGGER.log(Level.FINEST, " FE=> Query(CopyStart)")

        pgStream.sendChar(PgMessageType.QUERY_REQUEST)
        pgStream.sendInteger4(buf.length + 4 + 1)
        pgStream.send(buf)
        pgStream.sendChar(0)
        pgStream.flush()

        castNonNull(processCopyResults(null, true)).asInstanceOf[CopyOperation]
        // expect a CopyInResponse or CopyOutResponse to our query above
      } catch {
        case ioe: IOException =>
          throw new PSQLException(
            GT.tr("Database connection failed when starting copy"),
            PSQLState.CONNECTION_FAILURE,
            ioe
          )
      }
    } finally {
      ignore.close()
    }
  }

  /** Locks connection and calls initializer for a new CopyOperation Called via
    * startCopy -> processCopyResults.
    *
    * @param op
    *   an uninitialized CopyOperation
    * @throws SQLException
    *   on locking failure
    * @throws IOException
    *   on database connection failure
    */
  @throws[SQLException]
  @throws[IOException]
  private def initCopy(op: CopyOperationImpl): Unit = {
    val ignore = lock.obtain()
    try {
      pgStream.receiveInteger4() // length not used
      val rowFormat = pgStream.receiveChar()
      val numFields = pgStream.receiveInteger2()
      val fieldFormats = new Array[Int](numFields)

      var i = 0
      while (i < numFields) {
        fieldFormats(i) = pgStream.receiveInteger2()
        i += 1
      }

      lock(op)
      op.init(this, rowFormat, fieldFormats)
    } finally {
      ignore.close()
    }
  }

  /** Finishes a copy operation and unlocks connection discarding any exchanged
    * data.
    *
    * @param op
    *   the copy operation presumably currently holding lock on this connection
    * @throws SQLException
    *   on any additional failure
    */
  @throws[SQLException]
  def cancelCopy(op: CopyOperationImpl): Unit = {
    if (!hasLock(op)) {
      throw new PSQLException(
        GT.tr("Tried to cancel an inactive copy operation"),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }

    var error: SQLException | Null = null
    var errors = 0

    try {
      if (op.isInstanceOf[CopyIn]) {
        val ignore = lock.obtain()
        try {
          LOGGER.log(Level.FINEST, "FE => CopyFail")
          val msg = "Copy cancel requested".getBytes(StandardCharsets.US_ASCII)
          pgStream.sendChar(PgMessageType.COPY_FAIL) // CopyFail
          pgStream.sendInteger4(5 + msg.length)
          pgStream.send(msg)
          pgStream.sendChar(0)
          pgStream.flush()
          while ({
            try {
              processCopyResults(op, true) // discard rest of input
            } catch {
              case se: SQLException => // expected error response to failing copy
                errors += 1
                if (error != null) {
                  var e: SQLException = se
                  var next: SQLException | Null = e.getNextException()
                  while (next != null) {
                    e = next
                    next = e.getNextException()
                  }
                  e.setNextException(error)
                }
                error = se
            }
            hasLock(op)
          }) ()
        } finally {
          ignore.close()
        }
      } else if (op.isInstanceOf[CopyOut]) {
        sendQueryCancel()
      }

    } catch {
      case ioe: IOException =>
        throw new PSQLException(
          GT.tr("Database connection failed when canceling copy operation"),
          PSQLState.CONNECTION_FAILURE,
          ioe
        )
    } finally {
      // Need to ensure the lock isn't held anymore, or else
      // future operations, rather than failing due to the
      // broken connection, will simply hang waiting for this
      // lock.
      val ignore = lock.obtain()
      try {
        if (hasLock(op)) {
          unlock(op)
        }
      } finally {
        ignore.close()
      }
    }

    if (op.isInstanceOf[CopyIn]) {
      if (errors < 1) {
        throw new PSQLException(
          GT.tr("Missing expected error response to copy cancel request"),
          PSQLState.COMMUNICATION_ERROR
        )
      } else if (errors > 1) {
        throw new PSQLException(
          GT.tr(
            "Got {0} error responses to single copy cancel request",
            String.valueOf(errors)
          ),
          PSQLState.COMMUNICATION_ERROR,
          error
        )
      }
    }
  }

  /** Finishes writing to copy and unlocks connection.
    *
    * @param op
    *   the copy operation presumably currently holding lock on this connection
    * @return
    *   number of rows updated for server versions 8.2 or newer
    * @throws SQLException
    *   on failure
    */
  @throws[SQLException]
  def endCopy(op: CopyOperationImpl): Long = {
    val ignore = lock.obtain()
    try {
      if (!hasLock(op)) {
        throw new PSQLException(
          GT.tr("Tried to end inactive copy"),
          PSQLState.OBJECT_NOT_IN_STATE
        )
      }

      try {
        LOGGER.log(Level.FINEST, " FE=> CopyDone")

        pgStream.sendChar(PgMessageType.COPY_DONE) // CopyDone
        pgStream.sendInteger4(4)
        pgStream.flush()

        while ({
          processCopyResults(op, true)
          hasLock(op)
        }) ()
        op.getHandledRowCount()
      } catch {
        case ioe: IOException =>
          throw new PSQLException(
            GT.tr("Database connection failed when ending copy"),
            PSQLState.CONNECTION_FAILURE,
            ioe
          )
      }
    } finally {
      ignore.close()
    }
  }

  /** Sends data during a live COPY IN operation. Only unlocks the connection if
    * server suddenly returns CommandComplete, which should not happen
    *
    * @param op
    *   the CopyIn operation presumably currently holding lock on this
    *   connection
    * @param data
    *   bytes to send
    * @param off
    *   index of first byte to send (usually 0)
    * @param siz
    *   number of bytes to send (usually data.length)
    * @throws SQLException
    *   on failure
    */
  @throws[SQLException]
  def writeToCopy(
      op: CopyOperationImpl,
      data: Array[Byte],
      off: Int,
      siz: Int
  ): Unit = {
    val ignore = lock.obtain()
    try {
      if (!hasLock(op)) {
        throw new PSQLException(
          GT.tr("Tried to write to an inactive copy operation"),
          PSQLState.OBJECT_NOT_IN_STATE
        )
      }

      LOGGER.log(Level.FINEST, " FE=> CopyData({0})", Integer.valueOf(siz))

      try {
        pgStream.sendChar(PgMessageType.COPY_DATA)
        pgStream.sendInteger4(siz + 4)
        pgStream.send(data, off, siz)
      } catch {
        case ioe: IOException =>
          throw new PSQLException(
            GT.tr("Database connection failed when writing to copy"),
            PSQLState.CONNECTION_FAILURE,
            ioe
          )
      }
    } finally {
      ignore.close()
    }
  }

  /** Sends data during a live COPY IN operation. Only unlocks the connection if
    * server suddenly returns CommandComplete, which should not happen
    *
    * @param op
    *   the CopyIn operation presumably currently holding lock on this
    *   connection
    * @param from
    *   the source of bytes, e.g. a ByteBufferByteStreamWriter
    * @throws SQLException
    *   on failure
    */
  @throws[SQLException]
  def writeToCopy(op: CopyOperationImpl, from: ByteStreamWriter): Unit = {
    val ignore = lock.obtain()
    try {
      if (!hasLock(op)) {
        throw new PSQLException(
          GT.tr("Tried to write to an inactive copy operation"),
          PSQLState.OBJECT_NOT_IN_STATE
        )
      }

      val siz = from.getLength()
      LOGGER.log(Level.FINEST, " FE=> CopyData({0})", Integer.valueOf(siz))

      try {
        pgStream.sendChar(PgMessageType.COPY_DATA)
        pgStream.sendInteger4(siz + 4)
        pgStream.send(from)
      } catch {
        case ioe: IOException =>
          throw new PSQLException(
            GT.tr("Database connection failed when writing to copy"),
            PSQLState.CONNECTION_FAILURE,
            ioe
          )
      }
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  def flushCopy(op: CopyOperationImpl): Unit = {
    val ignore = lock.obtain()
    try {
      if (!hasLock(op)) {
        throw new PSQLException(
          GT.tr("Tried to write to an inactive copy operation"),
          PSQLState.OBJECT_NOT_IN_STATE
        )
      }

      try {
        pgStream.flush()
      } catch {
        case ioe: IOException =>
          throw new PSQLException(
            GT.tr("Database connection failed when writing to copy"),
            PSQLState.CONNECTION_FAILURE,
            ioe
          )
      }
    } finally {
      ignore.close()
    }
  }

  /** Wait for a row of data to be received from server on an active copy
    * operation Connection gets unlocked by processCopyResults() at end of
    * operation.
    *
    * @param op
    *   the copy operation presumably currently holding lock on this connection
    * @param block
    *   whether to block waiting for input
    * @throws SQLException
    *   on any failure
    */
  @throws[SQLException]
  private[v3] def readFromCopy(op: CopyOperationImpl, block: Boolean): Unit = {
    val ignore = lock.obtain()
    try {
      if (!hasLock(op)) {
        throw new PSQLException(
          GT.tr("Tried to read from inactive copy"),
          PSQLState.OBJECT_NOT_IN_STATE
        )
      }

      try {
        processCopyResults(op, block) // expect a call to handleCopydata() to store the data
      } catch {
        case ioe: IOException =>
          throw new PSQLException(
            GT.tr("Database connection failed when reading from copy"),
            PSQLState.CONNECTION_FAILURE,
            ioe
          )
      }
    } finally {
      ignore.close()
    }
  }

  private[v3] var processingCopyResults: AtomicBoolean = new AtomicBoolean(
    false
  )

  /** Handles copy sub protocol responses from server. Unlocks at end of sub
    * protocol, so operations on pgStream or QueryExecutor are not allowed in a
    * method after calling this!
    *
    * @param block
    *   whether to block waiting for input
    * @return
    *   CopyIn when COPY FROM STDIN starts; CopyOut when COPY TO STDOUT starts;
    *   null when copy ends; otherwise, the operation given as parameter.
    * @throws SQLException
    *   in case of misuse
    * @throws IOException
    *   from the underlying connection
    */
  @throws[SQLException]
  @throws[IOException]
  private[v3] def processCopyResults(
      op0: CopyOperationImpl | Null,
      block0: Boolean
  ): CopyOperationImpl | Null = {
    var op = op0
    var block = block0

    /*
     * fixes issue #1592 where one thread closes the stream and another is reading it
     */
    if (pgStream.isClosed()) {
      throw new PSQLException(
        GT.tr("PGStream is closed"),
        PSQLState.CONNECTION_DOES_NOT_EXIST
      )
    }
    /*
     *  This is a hack as we should not end up here, but sometimes do with large copy operations.
     */
    if (!processingCopyResults.compareAndSet(false, true)) {
      LOGGER.log(
        Level.INFO,
        "Ignoring request to process copy results, already processing"
      )
      null
    } else {
      // Scala Native: `return null` above became if/else, so the method has no boundary and the loop's
      // boundary below is not nested in another. With nested boundaries every break throws boundary.Break,
      // and on Native a throw runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
      // put this all in a try, finally block and reset the processingCopyResults in the finally clause
      try {
        var endReceiving = false
        var error: SQLException | Null = null
        var errors: SQLException | Null = null
        var len = 0

        boundary { // labeled-break target for the `break` out of the while loop below
          while (!endReceiving && (block || pgStream.hasMessagePending())) {

            // There is a bug in the server's implementation of the copy
            // protocol. It returns command complete immediately upon
            // receiving the EOF marker in the binary protocol,
            // potentially before we've issued CopyDone. When we are not
            // blocking, we don't think we are done, so we hold off on
            // processing command complete and any subsequent messages
            // until we actually are done with the copy.
            //
            if (!block) {
              val c = pgStream.peekChar()
              if (c == PgMessageType.COMMAND_COMPLETE_RESPONSE) {
                LOGGER.log(
                  Level.FINEST,
                  " <=BE CommandStatus, Ignored until CopyDone"
                )
                break()
              }
            }

            val c = pgStream.receiveChar()
            c match {

              case PgMessageType.ASYNCHRONOUS_NOTICE =>
                LOGGER.log(
                  Level.FINEST,
                  " <=BE Asynchronous Notification while copying"
                )

                receiveAsyncNotify()

              case PgMessageType.NOTICE_RESPONSE =>
                LOGGER.log(Level.FINEST, " <=BE Notification while copying")

                addWarning(receiveNoticeResponse())

              case PgMessageType.COMMAND_COMPLETE_RESPONSE => // Command Complete

                val status = receiveCommandStatus()

                try {
                  if (op == null) {
                    throw new PSQLException(
                      GT.tr(
                        "Received CommandComplete ''{0}'' without an active copy operation",
                        status
                      ),
                      PSQLState.OBJECT_NOT_IN_STATE
                    )
                  }
                  op.handleCommandStatus(status)
                } catch {
                  case se: SQLException =>
                    error = se
                }

                block = true

              case PgMessageType.ERROR_RESPONSE => // ErrorMessage (expected response to CopyFail)

                error = receiveErrorResponse()
                // We've received the error and we now expect to receive
                // Ready for query, but we must block because it might still be
                // on the wire and not here yet.
                block = true

              case PgMessageType.COPY_IN_RESPONSE => // CopyInResponse

                LOGGER.log(Level.FINEST, " <=BE CopyInResponse")

                if (op != null) {
                  error = new PSQLException(
                    GT.tr(
                      "Got CopyInResponse from server during an active {0}",
                      op.getClass().getName()
                    ),
                    PSQLState.OBJECT_NOT_IN_STATE
                  )
                }

                val newOp = new CopyInImpl()
                op = newOp
                initCopy(newOp)
                endReceiving = true

              case PgMessageType.COPY_OUT_RESPONSE => // CopyOutResponse

                LOGGER.log(Level.FINEST, " <=BE CopyOutResponse")

                if (op != null) {
                  error = new PSQLException(
                    GT.tr(
                      "Got CopyOutResponse from server during an active {0}",
                      op.getClass().getName()
                    ),
                    PSQLState.OBJECT_NOT_IN_STATE
                  )
                }

                val newOp = new CopyOutImpl()
                op = newOp
                initCopy(newOp)
                endReceiving = true

              case PgMessageType.COPY_BOTH_RESPONSE => // CopyBothResponse

                LOGGER.log(Level.FINEST, " <=BE CopyBothResponse")

                if (op != null) {
                  error = new PSQLException(
                    GT.tr(
                      "Got CopyBothResponse from server during an active {0}",
                      op.getClass().getName()
                    ),
                    PSQLState.OBJECT_NOT_IN_STATE
                  )
                }

                val newOp = new CopyDualImpl()
                op = newOp
                initCopy(newOp)
                endReceiving = true

              case PgMessageType.COPY_DATA => // CopyData

                LOGGER.log(Level.FINEST, " <=BE CopyData")

                len = pgStream.receiveInteger4() - 4

                // Java assert (disabled by default, no -ea), not executed:
                // assert len > 0 : "Copy Data length must be greater than 4";

                val buf = pgStream.receive(len)
                if (op == null) {
                  error = new PSQLException(
                    GT.tr("Got CopyData without an active copy operation"),
                    PSQLState.OBJECT_NOT_IN_STATE
                  )
                } else if (!op.isInstanceOf[CopyOut]) {
                  error = new PSQLException(
                    GT.tr(
                      "Unexpected copydata from server for {0}",
                      op.getClass().getName()
                    ),
                    PSQLState.COMMUNICATION_ERROR
                  )
                } else {
                  op.handleCopydata(buf)
                }
                endReceiving = true

              case PgMessageType.COPY_DONE => // CopyDone (expected after all copydata received)

                LOGGER.log(Level.FINEST, " <=BE CopyDone")

                len = pgStream.receiveInteger4() - 4
                if (len > 0) {
                  pgStream.receive(len) // not in specification; should never appear
                }

                if (!op.isInstanceOf[CopyOut]) {
                  error = new PSQLException(
                    "Got CopyDone while not copying from server",
                    PSQLState.OBJECT_NOT_IN_STATE
                  )
                }

                // keep receiving since we expect a CommandComplete
                block = true
              case PgMessageType.PARAMETER_STATUS_RESPONSE => // Parameter Status
                try {
                  receiveParameterStatus()
                } catch {
                  case e: SQLException =>
                    error = e
                    endReceiving = true
                }

              case PgMessageType.READY_FOR_QUERY_RESPONSE => // ReadyForQuery: After FE:CopyDone => BE:CommandComplete

                receiveRFQ()
                if (op != null && hasLock(op)) {
                  unlock(op)
                }
                op = null
                endReceiving = true

              // If the user sends a non-copy query, we've got to handle some additional things.
              //
              case PgMessageType.ROW_DESCRIPTION_RESPONSE => // Row Description (response to Describe)
                LOGGER.log(
                  Level.FINEST,
                  " <=BE RowDescription (during copy ignored)"
                )

                skipMessage()

              case PgMessageType.DATA_ROW_RESPONSE => // DataRow
                LOGGER.log(Level.FINEST, " <=BE DataRow (during copy ignored)")

                skipMessage()

              case _ =>
                throw new IOException(
                  GT.tr(
                    "Unexpected packet type during copy: {0}",
                    Integer.toString(c)
                  )
                )
            }

            // Collect errors into a neat chain for completeness
            if (error != null) {
              if (errors != null) {
                error.setNextException(errors)
              }
              errors = error
              error = null
            }
          }
        }

        if (errors != null) {
          throw errors
        }
        op

      } finally {
        /*
        reset here in the finally block to make sure it really is cleared
         */
        processingCopyResults.set(false)
      }
    }
  }

  /*
   * To prevent client/server protocol deadlocks, we try to manage the estimated recv buffer size
   * and force a sync +flush and process results if we think it might be getting too full.
   *
   * See the comments above MAX_BUFFERED_RECV_BYTES's declaration for details.
   */
  @throws[IOException]
  private def flushIfDeadlockRisk(
      query: Query,
      disallowBatching0: Boolean,
      resultHandler: ResultHandler,
      batchHandler: BatchResultHandler | Null,
      flags: Int
  ): Unit = {
    var disallowBatching = disallowBatching0
    // Assume all statements need at least this much reply buffer space,
    // plus params
    estimatedReceiveBufferBytes += NODATA_QUERY_RESPONSE_SIZE_BYTES

    val sq = query.asInstanceOf[SimpleQuery]
    if (sq.isStatementDescribed()) {
      /*
       * Estimate the response size of the fields and add it to the expected response size.
       *
       * It's impossible for us to estimate the rowcount. We'll assume one row, as that's the common
       * case for batches and we're leaving plenty of breathing room in this approach. It's still
       * not deadlock-proof though; see pgjdbc github issues #194 and #195.
       */
      val maxResultRowSize = sq.getMaxResultRowSize()
      if (maxResultRowSize >= 0) {
        estimatedReceiveBufferBytes += maxResultRowSize
      } else {
        LOGGER.log(
          Level.FINEST,
          "Couldn't estimate result size or result size unbounded, "
            + "disabling batching for this query."
        )
        disallowBatching = true
      }
    } else {
      /*
       * We only describe a statement if we're expecting results from it, so it's legal to batch
       * unprepared statements. We'll abort later if we get any uresults from them where none are
       * expected. For now all we can do is hope the user told us the truth and assume that
       * NODATA_QUERY_RESPONSE_SIZE_BYTES is enough to cover it.
       */
    }

    if (
      disallowBatching || estimatedReceiveBufferBytes >= MAX_BUFFERED_RECV_BYTES
    ) {
      LOGGER.log(
        Level.FINEST,
        "Forcing Sync, receive buffer full or batching disallowed"
      )
      sendSync()
      processResults(resultHandler, flags)
      estimatedReceiveBufferBytes = 0
      if (batchHandler != null) {
        batchHandler.secureProgress()
      }
    }

  }

  /*
   * Send a query to the backend.
   */
  @throws[IOException]
  @throws[SQLException]
  private def sendQuery(
      query: Query,
      parameters: V3ParameterList,
      maxRows: Int,
      fetchSize: Int,
      flags: Int,
      resultHandler: ResultHandler,
      batchHandler: BatchResultHandler | Null,
      adaptiveFetch: Boolean
  ): Unit = {
    // Now the query itself.
    val subqueries = query.getSubqueries()
    val subparams = parameters.getSubparams()

    // We know this is deprecated, but still respect it in case anyone's using it.
    // PgJDBC its self no longer does.
    // @SuppressWarnings("deprecation")
    val disallowBatching =
      (flags & QueryExecutor.QUERY_DISALLOW_BATCHING) != 0

    if (subqueries == null) {
      flushIfDeadlockRisk(
        query,
        disallowBatching,
        resultHandler,
        batchHandler,
        flags
      )

      // If we saw errors, don't send anything more.
      if (resultHandler.getException() == null) {
        if (fetchSize != 0) {
          adaptiveFetchCache.addNewQuery(adaptiveFetch, query)
        }
        sendOneQuery(
          query.asInstanceOf[SimpleQuery],
          parameters.asInstanceOf[SimpleParameterList],
          maxRows,
          fetchSize,
          flags
        )
      }
    } else {
      boundary {
        var i = 0
        while (i < subqueries.length) {
          val subquery = subqueries(i)
          flushIfDeadlockRisk(
            subquery,
            disallowBatching,
            resultHandler,
            batchHandler,
            flags
          )

          // If we saw errors, don't send anything more.
          if (resultHandler.getException() != null) {
            break()
          }

          // In the situation where parameters is already
          // NO_PARAMETERS it cannot know the correct
          // number of array elements to return in the
          // above call to getSubparams(), so it must
          // return null which we check for here.
          //
          var subparam = SimpleQuery.NO_PARAMETERS
          if (subparams != null) {
            subparam = subparams(i)
          }
          if (fetchSize != 0) {
            adaptiveFetchCache.addNewQuery(adaptiveFetch, subquery)
          }
          sendOneQuery(
            subquery.asInstanceOf[SimpleQuery],
            subparam,
            maxRows,
            fetchSize,
            flags
          )
          i += 1
        }
      }
    }
  }

  //
  // Message sending
  //

  @throws[IOException]
  private def sendSync(): Unit = {
    LOGGER.log(Level.FINEST, " FE=> Sync")

    pgStream.sendChar(PgMessageType.SYNC_REQUEST) // Sync
    pgStream.sendInteger4(4) // Length
    pgStream.flush()
    // Below "add queues" are likely not required at all
    pendingExecuteQueue.add(new ExecuteRequest(sync, null, true))
    pendingDescribePortalQueue.add(sync)
  }

  @throws[IOException]
  private def sendParse(
      query: SimpleQuery,
      params: SimpleParameterList,
      oneShot: Boolean
  ): Unit = boundary {
    // Already parsed, or we have a Parse pending and the types are right?
    val typeOIDs = params.getTypeOIDs()
    if (query.isPreparedFor(typeOIDs, deallocateEpoch)) {
      break()
    }

    // Clean up any existing statement, as we can't use it.
    query.unprepare()
    processDeadParsedQueries()

    // Remove any cached Field values. The re-parsed query might report different
    // fields because input parameter types may result in different type inferences
    // for unspecified types.
    query.setFields(null)

    var statementName: String | Null = null
    if (!oneShot) {
      // Generate a statement name to use.
      val newStatementName = "S_" + nextUniqueID
      nextUniqueID += 1
      statementName = newStatementName

      // And prepare the new statement.
      // NB: Must clone the OID array, as it's a direct reference to
      // the SimpleParameterList's internal array that might be modified
      // under us.
      query.setStatementName(newStatementName, deallocateEpoch)
      query.setPrepareTypes(typeOIDs)
      registerParsedQuery(query, newStatementName)
    }

    val encodedStatementName = query.getEncodedStatementName()
    val nativeSql = query.getNativeSql()

    if (LOGGER.isLoggable(Level.FINEST)) {
      val sbuf = new java.lang.StringBuilder(
        " FE=> Parse(stmt=" + statementName + ",query=\""
      )
      sbuf.append(nativeSql)
      sbuf.append("\",oids={")
      var i = 1
      while (i <= params.getParameterCount()) {
        if (i != 1) {
          sbuf.append(",")
        }
        sbuf.append(params.getTypeOID(i))
        i += 1
      }
      sbuf.append("})")
      LOGGER.log(Level.FINEST, sbuf.toString())
    }

    //
    // Send Parse.
    //

    val queryUtf8 = nativeSql.getBytes(StandardCharsets.UTF_8)

    // Total size = 4 (size field)
    // + N + 1 (statement name, zero-terminated)
    // + N + 1 (query, zero terminated)
    // + 2 (parameter count) + N * 4 (parameter types)
    val encodedSize = 4 +
      (if (encodedStatementName == null) 0 else encodedStatementName.length) + 1 +
      queryUtf8.length + 1 +
      2 + 4 * params.getParameterCount()

    pgStream.sendChar(PgMessageType.PARSE_REQUEST) // Parse
    pgStream.sendInteger4(encodedSize)
    if (encodedStatementName != null) {
      pgStream.send(encodedStatementName)
    }
    pgStream.sendChar(0) // End of statement name
    pgStream.send(queryUtf8) // Query string
    pgStream.sendChar(0) // End of query string.
    pgStream.sendInteger2(params.getParameterCount()) // # of parameter types specified
    var i = 1
    while (i <= params.getParameterCount()) {
      pgStream.sendInteger4(params.getTypeOID(i))
      i += 1
    }

    pendingParseQueue.add(query)
  }

  @throws[IOException]
  private def sendBind(
      query: SimpleQuery,
      params: SimpleParameterList,
      portal: Portal | Null,
      noBinaryTransfer: Boolean
  ): Unit = {
    //
    // Send Bind.
    //

    val statementName = query.getStatementName()
    val encodedStatementName = query.getEncodedStatementName()
    val encodedPortalName: Array[Byte] | Null =
      if (portal == null) null else portal.getEncodedPortalName()

    if (LOGGER.isLoggable(Level.FINEST)) {
      val sbuf = new java.lang.StringBuilder(
        " FE=> Bind(stmt=" + statementName + ",portal=" + portal
      )
      var i = 1
      while (i <= params.getParameterCount()) {
        sbuf
          .append(",$")
          .append(i)
          .append("=<")
          .append(params.toString(i, getStandardConformingStrings()))
          .append(">,type=")
          .append(Oid.toString(params.getTypeOID(i)))
        i += 1
      }
      sbuf.append(")")
      LOGGER.log(Level.FINEST, sbuf.toString())
    }

    // Total size = 4 (size field) + N + 1 (destination portal)
    // + N + 1 (statement name)
    // + 2 (param format code count) + N * 2 (format codes)
    // + 2 (param value count) + N (encoded param value size)
    // + 2 (result format code count, 0)
    var encodedSize = 0L
    var i = 1
    while (i <= params.getParameterCount()) {
      if (params.isNull(i)) {
        encodedSize += 4
      } else {
        encodedSize += 4L + params.getV3Length(i)
      }
      i += 1
    }

    val fields = query.getFields()
    if (!noBinaryTransfer && query.needUpdateFieldFormats() && fields != null) {
      for (field <- fields) {
        if (useBinary(field)) {
          field.setFormat(Field.BINARY_FORMAT)
          query.setHasBinaryFields(true)
        }
      }
    }
    // If text-only results are required (e.g. updateable resultset), and the query has binary columns,
    // flip to text format.
    if (noBinaryTransfer && query.hasBinaryFields() && fields != null) {
      for (field <- fields) {
        if (field.getFormat() != Field.TEXT_FORMAT) {
          field.setFormat(Field.TEXT_FORMAT)
        }
      }
      query.resetNeedUpdateFieldFormats()
      query.setHasBinaryFields(false)
    }

    // This is not the number of binary fields, but the total number
    // of fields if any of them are binary or zero if all of them
    // are text.
    val numBinaryFields =
      if (!noBinaryTransfer && query.hasBinaryFields() && fields != null)
        fields.length
      else 0

    encodedSize = 4 +
      (if (encodedPortalName == null) 0 else encodedPortalName.length) + 1 +
      (if (encodedStatementName == null) 0 else encodedStatementName.length) + 1 +
      2 + params.getParameterCount() * 2L +
      2 + encodedSize +
      2 + numBinaryFields * 2L

    // backend's MaxAllocSize is the largest message that can
    // be received from a client. If we have a bigger value
    // from either very large parameters or incorrect length
    // descriptions of setXXXStream we do not send the bind
    // message.
    //
    if (encodedSize > 0x3fffffff) {
      throw new PGBindException(
        new IOException(
          GT.tr(
            "Bind message length {0} too long.  This can be caused by very large or incorrect length specifications on InputStream parameters.",
            java.lang.Long.valueOf(encodedSize)
          )
        )
      )
    }

    pgStream.sendChar(PgMessageType.BIND) // Bind
    pgStream.sendInteger4(encodedSize.toInt) // Message size
    if (encodedPortalName != null) {
      pgStream.send(encodedPortalName) // Destination portal name.
    }
    pgStream.sendChar(0) // End of portal name.
    if (encodedStatementName != null) {
      pgStream.send(encodedStatementName) // Source statement name.
    }
    pgStream.sendChar(0) // End of statement name.

    pgStream.sendInteger2(params.getParameterCount()) // # of parameter format codes
    i = 1
    while (i <= params.getParameterCount()) {
      pgStream.sendInteger2(if (params.isBinary(i)) 1 else 0) // Parameter format code
      i += 1
    }

    pgStream.sendInteger2(params.getParameterCount()) // # of parameter values

    // If an error occurs when reading a stream we have to
    // continue pumping out data to match the length we
    // said we would. Once we've done that we throw
    // this exception. Multiple exceptions can occur and
    // it really doesn't matter which one is reported back
    // to the caller.
    //
    var bindException: PGBindException | Null = null

    i = 1
    while (i <= params.getParameterCount()) {
      if (params.isNull(i)) {
        pgStream.sendInteger4(-1) // Magic size of -1 means NULL
      } else {
        pgStream.sendInteger4(params.getV3Length(i)) // Parameter size
        try {
          params.writeV3Value(i, pgStream) // Parameter value
        } catch {
          case sse: SourceStreamIOException =>
            // Remember the error for rethrow later
            if (bindException == null) {
              bindException = new PGBindException(sse.getCause())
            } else {
              bindException.addSuppressed(sse.getCause())
            }
            // Write out the missing bytes so the stream does not corrupt
            pgStream.sendZeros(sse.getBytesRemaining())
        }
      }
      i += 1
    }

    pgStream.sendInteger2(numBinaryFields) // # of result format codes
    i = 0
    while (fields != null && i < numBinaryFields) {
      pgStream.sendInteger2(fields(i).getFormat())
      i += 1
    }

    pendingBindQueue.add(if (portal == null) UNNAMED_PORTAL else portal)

    if (bindException != null) {
      throw bindException
    }
  }

  /** Returns true if the specified field should be retrieved using binary
    * encoding.
    *
    * @param field
    *   The field whose Oid type to analyse.
    * @return
    *   True if {@link Field#BINARY_FORMAT} should be used, false if
    *   {@link Field#BINARY_FORMAT}.
    */
  private def useBinary(field: Field): Boolean = {
    val oid = field.getOID()
    useBinaryForReceive(oid)
  }

  @throws[IOException]
  private def sendDescribePortal(
      query: SimpleQuery,
      portal: Portal | Null
  ): Unit = {
    //
    // Send Describe.
    //

    LOGGER.log(Level.FINEST, " FE=> Describe(portal={0})", portal)

    val encodedPortalName: Array[Byte] | Null =
      if (portal == null) null else portal.getEncodedPortalName()

    // Total size = 4 (size field) + 1 (describe type, 'P') + N + 1 (portal name)
    val encodedSize = 4 + 1 +
      (if (encodedPortalName == null) 0 else encodedPortalName.length) + 1

    pgStream.sendChar(PgMessageType.DESCRIBE_REQUEST) // Describe
    pgStream.sendInteger4(encodedSize) // message size
    pgStream.sendChar(PgMessageType.PORTAL) // Describe (Portal)
    if (encodedPortalName != null) {
      pgStream.send(encodedPortalName) // portal name to close
    }
    pgStream.sendChar(0) // end of portal name

    pendingDescribePortalQueue.add(query)
    query.setPortalDescribed(true)
  }

  @throws[IOException]
  private def sendDescribeStatement(
      query: SimpleQuery,
      params: SimpleParameterList,
      describeOnly: Boolean
  ): Unit = {
    // Send Statement Describe

    LOGGER.log(
      Level.FINEST,
      " FE=> Describe(statement={0})",
      query.getStatementName()
    )

    val encodedStatementName = query.getEncodedStatementName()

    // Total size = 4 (size field) + 1 (describe type, 'S') + N + 1 (portal name)
    val encodedSize = 4 + 1 +
      (if (encodedStatementName == null) 0 else encodedStatementName.length) + 1

    pgStream.sendChar(PgMessageType.DESCRIBE_REQUEST) // Describe
    pgStream.sendInteger4(encodedSize) // Message size
    pgStream.sendChar(PgMessageType.STATEMENT) // Describe (Statement);
    if (encodedStatementName != null) {
      pgStream.send(encodedStatementName) // Statement name
    }
    pgStream.sendChar(0) // end message

    // Note: statement name can change over time for the same query object
    // Thus we take a snapshot of the query name
    pendingDescribeStatementQueue.add(
      new DescribeRequest(query, params, describeOnly, query.getStatementName())
    )
    pendingDescribePortalQueue.add(query)
    query.setStatementDescribed(true)
    query.setPortalDescribed(true)
  }

  @throws[IOException]
  private def sendExecute(
      query: SimpleQuery,
      portal: Portal | Null,
      limit: Int
  ): Unit = {
    //
    // Send Execute.
    //
    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(
        Level.FINEST,
        " FE=> Execute(portal={0},limit={1})",
        Array[AnyRef](portal, Integer.valueOf(limit))
      )
    }

    val encodedPortalName: Array[Byte] | Null =
      if (portal == null) null else portal.getEncodedPortalName()
    val encodedSize =
      if (encodedPortalName == null) 0 else encodedPortalName.length

    // Total size = 4 (size field) + 1 + N (source portal) + 4 (max rows)
    pgStream.sendChar(PgMessageType.EXECUTE_REQUEST) // Execute
    pgStream.sendInteger4(4 + 1 + encodedSize + 4) // message size
    if (encodedPortalName != null) {
      pgStream.send(encodedPortalName) // portal name
    }
    pgStream.sendChar(0) // portal name terminator
    pgStream.sendInteger4(limit) // row limit

    pendingExecuteQueue.add(new ExecuteRequest(query, portal, false))
  }

  @throws[IOException]
  private def sendClosePortal(portalName: String | Null): Unit = {
    //
    // Send Close.
    //

    LOGGER.log(Level.FINEST, " FE=> ClosePortal({0})", portalName)

    val encodedPortalName: Array[Byte] | Null =
      if (portalName == null) null
      else portalName.getBytes(StandardCharsets.UTF_8)
    val encodedSize =
      if (encodedPortalName == null) 0 else encodedPortalName.length

    // Total size = 4 (size field) + 1 (close type, 'P') + 1 + N (portal name)
    pgStream.sendChar(PgMessageType.CLOSE_REQUEST) // Close
    pgStream.sendInteger4(4 + 1 + 1 + encodedSize) // message size
    pgStream.sendChar(PgMessageType.PORTAL) // Close (Portal)
    if (encodedPortalName != null) {
      pgStream.send(encodedPortalName)
    }
    pgStream.sendChar(0) // unnamed portal
  }

  @throws[IOException]
  private def sendCloseStatement(statementName: String): Unit = {
    //
    // Send Close.
    //

    LOGGER.log(Level.FINEST, " FE=> CloseStatement({0})", statementName)

    val encodedStatementName = statementName.getBytes(StandardCharsets.UTF_8)

    // Total size = 4 (size field) + 1 (close type, 'S') + N + 1 (statement name)
    pgStream.sendChar(PgMessageType.CLOSE_REQUEST) // Close
    pgStream.sendInteger4(4 + 1 + encodedStatementName.length + 1) // message size
    pgStream.sendChar(PgMessageType.STATEMENT) // Close (Statement)
    pgStream.send(encodedStatementName) // statement to close
    pgStream.sendChar(0) // statement name terminator
  }

  /** Sends a single query using the extended query protocol.
    *
    * <p>sendOneQuery sends a single statement via the extended query protocol.
    * Per the FE/BE docs this is essentially the same as how a simple query
    * runs (except that it generates some extra acknowledgement messages, and
    * we can send several queries before doing the Sync)
    *
    * <p>Parse S_n from "query string with parameter placeholders"; skipped if
    * already done previously or if oneshot Bind C_n from S_n plus parameters
    * (or from unnamed statement for oneshot queries) Describe C_n; skipped if
    * caller doesn't want metadata Execute C_n with maxRows limit; maxRows = 1
    * if caller doesn't want results (above repeats once per call to
    * sendOneQuery) Sync (sent by caller)
    *
    * <p>STATE MACHINE POSITION: Building messages for Query Execution State
    * Machine (State #2). This method constructs the message sequence that will
    * be sent to the server and adds corresponding entries to pending queues
    * for response tracking.</p>
    *
    * <p>EXTENDED QUERY PROTOCOL FLOW: 1. Parse - Create/reuse prepared
    * statement (adds to pendingParseQueue) 2. Bind - Bind parameters to
    * statement (adds to pendingBindQueue) 3. Describe - Request result
    * metadata (adds to pendingDescribePortalQueue) 4. Execute - Execute bound
    * statement (adds to pendingExecuteQueue) 5. Sync - Sent by caller after
    * this method returns 6. ReadyForQuery - Server signals completion
    * (processed in processResults)</p>
    *
    * <p>WHAT HAPPENS NEXT: After this method returns, the caller sends Sync and
    * invokes processResults() which enters the Message Processing State
    * Machine (State #3) to consume server responses and update pending
    * queues.</p>
    */
  @throws[IOException]
  private def sendOneQuery(
      query: SimpleQuery,
      params: SimpleParameterList,
      maxRows: Int,
      fetchSize: Int,
      flags: Int
  ): Unit = boundary {
    val asSimple = (flags & QueryExecutor.QUERY_EXECUTE_AS_SIMPLE) != 0
    if (asSimple) {
      // Java assert (disabled by default, no -ea), not executed:
      // assert (flags & QueryExecutor.QUERY_DESCRIBE_ONLY) == 0
      //     : "Simple mode does not support describe requests. sql = " + query.getNativeSql()
      //     + ", flags = " + flags;
      sendSimpleQuery(query, params)
      break()
    }

    // Java assert (disabled by default, no -ea), not executed:
    // assert !query.getNativeQuery().multiStatement
    //     : "Queries that might contain ; must be executed with QueryExecutor.QUERY_EXECUTE_AS_SIMPLE mode. "
    //     + "Given query is " + query.getNativeSql();

    // Per https://www.postgresql.org/docs/current/static/protocol-flow.html#PROTOCOL-FLOW-EXT-QUERY
    // A Bind message can use the unnamed prepared statement to create a named portal.
    // If the Bind is successful, an Execute message can reference that named portal until either
    //      the end of the current transaction
    //   or the named portal is explicitly destroyed

    val noResults = (flags & QueryExecutor.QUERY_NO_RESULTS) != 0
    val noMeta = (flags & QueryExecutor.QUERY_NO_METADATA) != 0
    val describeOnly = (flags & QueryExecutor.QUERY_DESCRIBE_ONLY) != 0
    // extended queries always use a portal
    // the usePortal flag controls whether we use a *named* portal
    val usePortal =
      (flags & QueryExecutor.QUERY_FORWARD_CURSOR) != 0 && !noResults && !noMeta &&
        fetchSize > 0 && !describeOnly
    val oneShot = (flags & QueryExecutor.QUERY_ONESHOT) != 0
    val noBinaryTransfer = (flags & QUERY_NO_BINARY_TRANSFER) != 0
    val forceDescribePortal = (flags & QUERY_FORCE_DESCRIBE_PORTAL) != 0

    val rows = calculateRowsToFetch(noResults, usePortal, maxRows, fetchSize)

    // STATE: Send Parse message (or skip if already parsed)
    // NEXT: Server will respond with ParseComplete (or skip if cached)
    sendParse(query, params, oneShot)

    val queryHasUnknown = query.hasUnresolvedTypes()
    val paramsHasUnknown = params.hasUnresolvedTypes()

    val describeStatement = shouldDescribeStatement(
      describeOnly,
      oneShot,
      queryHasUnknown,
      paramsHasUnknown,
      query
    )

    if (!describeStatement && paramsHasUnknown && !queryHasUnknown) {
      resolveParameterTypes(query, params)
    }

    if (describeStatement) {
      // STATE: Send Describe(Statement) to get parameter types
      // NEXT: Server responds with ParameterDescription
      sendDescribeStatement(query, params, describeOnly)
      if (describeOnly) {
        break()
      }
    }

    // Construct a new portal if needed.
    var portal: Portal | Null = null
    if (usePortal) {
      val portalName = "C_" + nextUniqueID
      nextUniqueID += 1
      portal = new Portal(query, portalName)
    }

    // STATE: Send Bind message to bind parameters to statement
    // NEXT: Server responds with BindComplete
    sendBind(query, params, portal, noBinaryTransfer)

    // A statement describe will also output a RowDescription,
    // so don't reissue it here if we've already done so.
    //
    if (!noMeta && !describeStatement) {
      /*
       * don't send describe if we already have cached the row description from previous executions
       *
       * XXX Clearing the fields / unpreparing the query (in sendParse) is incorrect, see bug #267.
       * We might clear the cached fields in a later execution of this query if the bind parameter
       * types change, but we're assuming here that they'll still be valid when we come to process
       * the results of this query, so we don't send a new describe here. We re-describe after the
       * fields are cleared, but the result of that gets processed after processing the results from
       * earlier executions that we didn't describe because we didn't think we had to.
       *
       * To work around this, force a Describe at each execution in batches where this can be a
       * problem. It won't cause more round trips so the performance impact is low, and it'll ensure
       * that the field information available when we decoded the results. This is undeniably a
       * hack, but there aren't many good alternatives.
       */
      if (!query.isPortalDescribed() || forceDescribePortal) {
        // STATE: Send Describe(Portal) to get result metadata
        // NEXT: Server responds with RowDescription or NoData
        sendDescribePortal(query, portal)
      }
    }

    // STATE: Send Execute message to run the query
    // NEXT: Server responds with DataRow* followed by CommandComplete or PortalSuspended
    sendExecute(query, portal, rows)
    // After this method returns, caller sends Sync and processes all responses via processResults()
  }

  private def calculateRowsToFetch(
      noResults: Boolean,
      usePortal: Boolean,
      maxRows: Int,
      fetchSize: Int
  ): Int = boundary {
    if (noResults) {
      break(1)
    }
    if (!usePortal) {
      break(maxRows)
    }
    if (maxRows != 0 && fetchSize > maxRows) {
      break(maxRows)
    }
    fetchSize
  }

  private def shouldDescribeStatement(
      describeOnly: Boolean,
      oneShot: Boolean,
      queryHasUnknown: Boolean,
      paramsHasUnknown: Boolean,
      query: SimpleQuery
  ): Boolean =
    describeOnly ||
      (!oneShot && paramsHasUnknown && queryHasUnknown && !query
        .isStatementDescribed())

  private def resolveParameterTypes(
      query: SimpleQuery,
      params: SimpleParameterList
  ): Unit = {
    val queryOIDs = castNonNull(query.getPrepareTypes())
    val paramOIDs = params.getTypeOIDs()
    var i = 0
    while (i < paramOIDs.length) {
      if (paramOIDs(i) == Oid.UNSPECIFIED) {
        params.setResolvedType(i + 1, queryOIDs(i))
      }
      i += 1
    }
  }

  @throws[IOException]
  private def sendSimpleQuery(
      query: SimpleQuery,
      params: SimpleParameterList
  ): Unit = {
    val nativeSql = query.toString(
      params,
      SqlSerializationContext.of(getStandardConformingStrings(), false)
    )

    LOGGER.log(Level.FINEST, " FE=> SimpleQuery(query=\"{0}\")", nativeSql)
    val encoding = pgStream.getEncoding()

    val encoded = encoding.encode(nativeSql)
    pgStream.sendChar(PgMessageType.QUERY_REQUEST)
    pgStream.sendInteger4(encoded.length + 4 + 1)
    pgStream.send(encoded)
    pgStream.sendChar(0)
    pgStream.flush()
    pendingExecuteQueue.add(new ExecuteRequest(query, null, true))
    pendingDescribePortalQueue.add(query)
  }

  //
  // Garbage collection of parsed statements.
  //
  // When a statement is successfully parsed, registerParsedQuery is called.
  // This creates a PhantomReference referring to the "owner" of the statement
  // (the originating Query object) and inserts that reference as a key in
  // parsedQueryMap. The values of parsedQueryMap are the corresponding allocated
  // statement names. The originating Query object also holds a reference to the
  // PhantomReference.
  //
  // When the owning Query object is closed, it enqueues and clears the associated
  // PhantomReference.
  //
  // If the owning Query object becomes unreachable (see java.lang.ref javadoc) before
  // being closed, the corresponding PhantomReference is enqueued on
  // parsedQueryCleanupQueue. In the Sun JVM, phantom references are only enqueued
  // when a GC occurs, so this is not necessarily prompt but should eventually happen.
  //
  // Periodically (currently, just before query execution), the parsedQueryCleanupQueue
  // is polled. For each enqueued PhantomReference we find, we remove the corresponding
  // entry from parsedQueryMap, obtaining the name of the underlying statement in the
  // process. Then we send a message to the backend to deallocate that statement.
  //
  // Scala Native: PhantomReference is never enqueued by the 0.5.x GC, so a
  // WeakReference subclass (CleanupReference, see the companion object) is used
  // instead; it also restores the JDK's "enqueued at most once" rule.
  // TODO: fix upstream when proven correct

  private val parsedQueryMap: HashMap[CleanupReference[SimpleQuery], String] =
    new HashMap[CleanupReference[SimpleQuery], String]()
  private val parsedQueryCleanupQueue: ReferenceQueue[SimpleQuery] =
    new ReferenceQueue[SimpleQuery]()

  private def registerParsedQuery(
      query: SimpleQuery,
      statementName: String | Null
  ): Unit = boundary {
    if (statementName == null) {
      break()
    }

    val cleanupRef: CleanupReference[SimpleQuery] =
      new CleanupReference[SimpleQuery](query, parsedQueryCleanupQueue)
    parsedQueryMap.put(cleanupRef, statementName)
    query.setCleanupRef(cleanupRef)
  }

  @throws[IOException]
  private def processDeadParsedQueries(): Unit = {
    var deadQuery: Reference[? <: SimpleQuery] | Null =
      parsedQueryCleanupQueue.poll()
    while (deadQuery != null) {
      val statementName = castNonNull(parsedQueryMap.remove(deadQuery))
      sendCloseStatement(statementName)
      deadQuery.clear()
      deadQuery = parsedQueryCleanupQueue.poll()
    }
  }

  //
  // Essentially the same strategy is used for the cleanup of portals.
  // Note that each Portal holds a reference to the corresponding Query
  // that generated it, so the Query won't be collected (and the statement
  // closed) until all the Portals are, too. This is required by the mechanics
  // of the backend protocol: when a statement is closed, all dependent portals
  // are also closed.
  //

  private val openPortalMap: HashMap[CleanupReference[Portal], String] =
    new HashMap[CleanupReference[Portal], String]()
  private val openPortalCleanupQueue: ReferenceQueue[Portal] =
    new ReferenceQueue[Portal]()

  private def registerOpenPortal(portal: Portal): Unit = boundary {
    if (portal eq UNNAMED_PORTAL) {
      break() // Using the unnamed portal.
    }

    val portalName = portal.getPortalName()
    val cleanupRef: CleanupReference[Portal] =
      new CleanupReference[Portal](portal, openPortalCleanupQueue)
    openPortalMap.put(cleanupRef, portalName)
    portal.setCleanupRef(cleanupRef)
  }

  @throws[IOException]
  private def processDeadPortals(): Unit = {
    var deadPortal: Reference[? <: Portal] | Null =
      openPortalCleanupQueue.poll()
    while (deadPortal != null) {
      val portalName = castNonNull(openPortalMap.remove(deadPortal))
      sendClosePortal(portalName)
      deadPortal.clear()
      deadPortal = openPortalCleanupQueue.poll()
    }
  }

  @throws[IOException]
  protected def processResults(handler: ResultHandler, flags: Int): Unit =
    processResults(handler, flags, false)

  @throws[IOException]
  protected def processResults(
      handler: ResultHandler,
      flags: Int,
      adaptiveFetch: Boolean
  ): Unit = {
    val noResults = (flags & QueryExecutor.QUERY_NO_RESULTS) != 0
    val bothRowsAndStatus =
      (flags & QueryExecutor.QUERY_BOTH_ROWS_AND_STATUS) != 0

    var tuples: JList[Tuple] | Null = null

    var c = 0
    var endQuery = false

    // At the end of a command execution we have the CommandComplete
    // message to tell us we're done, but with a describeOnly command
    // we have no real flag to let us know we're done. We've got to
    // look for the next RowDescription or NoData message and return
    // from there.
    var doneAfterRowDescNoData = false

    while (!endQuery) {
      c = pgStream.receiveChar()
      c match {
        case 'A' => // Asynchronous Notify
          receiveAsyncNotify()

        case PgMessageType.PARSE_COMPLETE_RESPONSE => // Parse Complete (response to Parse)
          pgStream.receiveInteger4() // len, discarded

          val parsedQuery = pendingParseQueue.removeFirst()
          val parsedStatementName = parsedQuery.getStatementName()

          LOGGER.log(
            Level.FINEST,
            " <=BE ParseComplete [{0}]",
            parsedStatementName
          )

        case PgMessageType.PARAMETER_DESCRIPTION_RESPONSE =>
          pgStream.receiveInteger4() // len, discarded

          LOGGER.log(Level.FINEST, " <=BE ParameterDescription")

          val describeData = pendingDescribeStatementQueue.getFirst()
          val query = describeData.query
          val params = describeData.parameterList
          val describeOnly = describeData.describeOnly
          // This might differ from query.getStatementName if the query was re-prepared
          val origStatementName = describeData.statementName

          val numParams = pgStream.receiveInteger2()

          var i = 1
          while (i <= numParams) {
            val typeOid = pgStream.receiveInteger4()
            params.setResolvedType(i, typeOid)
            i += 1
          }

          // Since we can issue multiple Parse and DescribeStatement
          // messages in a single network trip, we need to make
          // sure the describe results we requested are still
          // applicable to the latest parsed query.
          //
          if (
            (origStatementName == null && query.getStatementName() == null)
            || (origStatementName != null
              && origStatementName.equals(query.getStatementName()))
          ) {
            query.setPrepareTypes(params.getTypeOIDs())
          }

          if (describeOnly) {
            doneAfterRowDescNoData = true
          } else {
            pendingDescribeStatementQueue.removeFirst()
          }

        case PgMessageType.BIND_COMPLETE_RESPONSE => // (response to Bind)
          pgStream.receiveInteger4() // len, discarded

          val boundPortal = pendingBindQueue.removeFirst()
          LOGGER.log(Level.FINEST, " <=BE BindComplete [{0}]", boundPortal)

          registerOpenPortal(boundPortal)

        case PgMessageType.CLOSE_COMPLETE_RESPONSE => // response to Close
          pgStream.receiveInteger4() // len, discarded
          LOGGER.log(Level.FINEST, " <=BE CloseComplete")

        case PgMessageType.NO_DATA_RESPONSE => // response to Describe
          pgStream.receiveInteger4() // len, discarded
          LOGGER.log(Level.FINEST, " <=BE NoData")

          pendingDescribePortalQueue.removeFirst()

          if (doneAfterRowDescNoData) {
            val describeData = pendingDescribeStatementQueue.removeFirst()
            val currentQuery = describeData.query

            val fields = currentQuery.getFields()

            if (fields != null) { // There was a resultset.
              val newTuples = new ArrayList[Tuple]()
              tuples = newTuples
              handler.handleResultRows(currentQuery, fields, newTuples, null)
              tuples = null
            }
          }

        case PgMessageType.PORTAL_SUSPENDED_RESPONSE => // end of Execute
          // nb: this appears *instead* of CommandStatus.
          // Must be a SELECT if we suspended, so don't worry about it.

          pgStream.receiveInteger4() // len, discarded
          LOGGER.log(Level.FINEST, " <=BE PortalSuspended")

          val executeData = pendingExecuteQueue.removeFirst()
          val currentQuery = executeData.query
          val currentPortal = executeData.portal

          if (currentPortal != null) {
            // Existence of portal defines if query was using fetching.
            adaptiveFetchCache
              .updateQueryFetchSize(
                adaptiveFetch,
                currentQuery,
                pgStream.getMaxRowSizeBytes()
              )
          }
          pgStream.clearMaxRowSizeBytes()

          val fields = currentQuery.getFields()
          if (fields != null && tuples == null) {
            // When no results expected, pretend an empty resultset was returned
            // Not sure if new ArrayList can be always replaced with emptyList
            tuples =
              if (noResults) Collections.emptyList[Tuple]()
              else new ArrayList[Tuple]()
          }

          if (fields != null && tuples != null) {
            handler.handleResultRows(currentQuery, fields, tuples, currentPortal)
          }
          tuples = null

        case PgMessageType.COMMAND_COMPLETE_RESPONSE => // end of Execute
          boundary { // target of the Java `break` out of this case
            // Handle status.
            val status = receiveCommandStatus()
            if (
              isFlushCacheOnDeallocate()
              && (status.startsWith("DEALLOCATE ALL") || status.startsWith(
                "DISCARD ALL"
              ))
            ) {
              deallocateEpoch = (deallocateEpoch + 1).toShort
            }

            doneAfterRowDescNoData = false

            val executeData = castNonNull(pendingExecuteQueue.peekFirst())
            val currentQuery = executeData.query
            val currentPortal = executeData.portal

            if (currentPortal != null) {
              // Existence of portal defines if query was using fetching.

              // Command executed, adaptive fetch size can be removed for this query, max row size can be cleared
              adaptiveFetchCache.removeQuery(adaptiveFetch, currentQuery)
              // Update to change fetch size for other fetch portals of this query
              adaptiveFetchCache
                .updateQueryFetchSize(
                  adaptiveFetch,
                  currentQuery,
                  pgStream.getMaxRowSizeBytes()
                )
            }
            pgStream.clearMaxRowSizeBytes()

            if (status.startsWith("SET")) {
              val nativeSql = currentQuery.getNativeQuery().nativeSql
              // Scan only the first 1024 characters to
              // avoid big overhead for long queries.
              if (
                nativeSql.lastIndexOf("search_path", 1024) != -1
                && !nativeSql.equals(lastSetSearchPathQuery)
              ) {
                // Search path was changed, invalidate prepared statement cache
                lastSetSearchPathQuery = nativeSql
                deallocateEpoch = (deallocateEpoch + 1).toShort
              }
            }

            if (!executeData.asSimple) {
              pendingExecuteQueue.removeFirst()
            } else {
              // For simple 'Q' queries, executeQueue is cleared via ReadyForQuery message
            }

            // we want to make sure we do not add any results from these queries to the result set
            if (
              (currentQuery eq autoSaveQuery)
              || (currentQuery eq releaseAutoSave)
            ) {
              // ignore "SAVEPOINT" or RELEASE SAVEPOINT status from autosave query
              break()
            }

            val fields = currentQuery.getFields()
            if (fields != null && tuples == null) {
              // When no results expected, pretend an empty resultset was returned
              // Not sure if new ArrayList can be always replaced with emptyList
              tuples =
                if (noResults) Collections.emptyList[Tuple]()
                else new ArrayList[Tuple]()
            }

            // If we received tuples we must know the structure of the
            // resultset, otherwise we won't be able to fetch columns
            // from it, etc, later.
            if (fields == null && tuples != null) {
              throw new IllegalStateException(
                "Received resultset tuples, but no field structure for them"
              )
            }

            if (fields != null && tuples != null) {
              // There was a resultset.
              handler.handleResultRows(currentQuery, fields, tuples, null)
              tuples = null

              if (bothRowsAndStatus) {
                interpretCommandStatus(status, handler)
              }
            } else {
              interpretCommandStatus(status, handler)
            }

            if (executeData.asSimple) {
              // Simple queries might return several resultsets, thus we clear
              // fields, so queries like "select 1;update; select2" will properly
              // identify that "update" did not return any results
              currentQuery.setFields(null)
            }

            if (currentPortal != null) {
              currentPortal.close()
            }
          }

        case PgMessageType.DATA_ROW_RESPONSE => // Data Transfer (ongoing Execute response)
          var tuple: Tuple | Null = null
          try {
            tuple = pgStream.receiveTupleV3()
          } catch {
            case oome: OutOfMemoryError =>
              if (!noResults) {
                handler.handleError(
                  new PSQLException(
                    GT.tr("Ran out of memory retrieving query results."),
                    PSQLState.OUT_OF_MEMORY,
                    oome
                  )
                )
              }
            case e: SQLException =>
              handler.handleError(e)
          }
          if (!noResults) {
            if (tuples == null) {
              tuples = new ArrayList[Tuple]()
            }
            if (tuple != null) {
              tuples.add(tuple)
            }
          }

          if (LOGGER.isLoggable(Level.FINEST)) {
            var length = 0
            if (tuple == null) {
              length = -1
            } else {
              length = tuple.length()
            }
            LOGGER.log(
              Level.FINEST,
              " <=BE DataRow(len={0})",
              Integer.valueOf(length)
            )
          }

        case PgMessageType.ERROR_RESPONSE =>
          // Error Response (response to pretty much everything; backend then skips until Sync)
          val error = receiveErrorResponse()
          handler.handleError(error)
          if (willHealViaReparse(error)) {
            // prepared statement ... is not valid kind of error
            // Technically speaking, the error is unexpected, thus we invalidate other
            // server-prepared statements just in case.
            deallocateEpoch = (deallocateEpoch + 1).toShort
            if (LOGGER.isLoggable(Level.FINEST)) {
              LOGGER.log(
                Level.FINEST,
                " FE: received {0}, will invalidate statements. deallocateEpoch is now {1}",
                Array[AnyRef](
                  error.getSQLState(),
                  java.lang.Short.valueOf(deallocateEpoch)
                )
              )
            }
          }
        // keep processing

        case PgMessageType.EMPTY_QUERY_RESPONSE => // Empty Query (end of Execute)
          pgStream.receiveInteger4()

          LOGGER.log(Level.FINEST, " <=BE EmptyQuery")

          val executeData = pendingExecuteQueue.removeFirst()
          val currentPortal = executeData.portal
          handler.handleCommandStatus("EMPTY", 0, 0)
          if (currentPortal != null) {
            currentPortal.close()
          }

        case PgMessageType.NOTICE_RESPONSE =>
          val warning = receiveNoticeResponse()
          handler.handleWarning(warning)

        case PgMessageType.PARAMETER_STATUS_RESPONSE =>
          try {
            receiveParameterStatus()
          } catch {
            case e: SQLException =>
              handler.handleError(e)
              endQuery = true
          }

        case PgMessageType.ROW_DESCRIPTION_RESPONSE => // response to Describe
          val fields = receiveFields()
          val newTuples = new ArrayList[Tuple]()
          tuples = newTuples

          val query = castNonNull(pendingDescribePortalQueue.peekFirst())
          if (
            !pendingExecuteQueue.isEmpty()
            && !castNonNull(pendingExecuteQueue.peekFirst()).asSimple
          ) {
            pendingDescribePortalQueue.removeFirst()
          }
          query.setFields(fields)

          if (doneAfterRowDescNoData) {
            val describeData = pendingDescribeStatementQueue.removeFirst()
            val currentQuery = describeData.query
            currentQuery.setFields(fields)

            // We do not need creating resultset here, however, it is actually used
            // in PgPreparedStatement#getMetaData()
            handler.handleResultRows(currentQuery, fields, newTuples, null)
            tuples = null
          }

        case PgMessageType.READY_FOR_QUERY_RESPONSE => // eventual response to Sync
          boundary { // target of the Java `break` out of this case
            receiveRFQ()
            if (
              !pendingExecuteQueue.isEmpty()
              && castNonNull(pendingExecuteQueue.peekFirst()).asSimple
            ) {
              tuples = null
              pgStream.clearResultBufferCount()

              val executeRequest = pendingExecuteQueue.removeFirst()
              // Simple queries might return several resultsets, thus we clear
              // fields, so queries like "select 1;update; select2" will properly
              // identify that "update" did not return any results
              executeRequest.query.setFields(null)

              pendingDescribePortalQueue.removeFirst()
              if (!pendingExecuteQueue.isEmpty()) {
                if (getTransactionState() == TransactionState.IDLE) {
                  handler.secureProgress()
                }
                // process subsequent results (e.g. for cases like batched execution of simple 'Q' queries)
                break()
              }
            }
            endQuery = true

            // Reset the statement name of Parses that failed.
            while (!pendingParseQueue.isEmpty()) {
              val failedQuery = pendingParseQueue.removeFirst()
              failedQuery.unprepare()
            }

            pendingParseQueue.clear() // No more ParseComplete messages expected.
            // Pending "describe" requests might be there in case of error
            // If that is the case, reset "described" status, so the statement is properly
            // described on next execution
            while (!pendingDescribeStatementQueue.isEmpty()) {
              val request = pendingDescribeStatementQueue.removeFirst()
              LOGGER.log(
                Level.FINEST,
                " FE marking setStatementDescribed(false) for query {0}",
                request.query
              )
              request.query.setStatementDescribed(false)
            }
            while (!pendingDescribePortalQueue.isEmpty()) {
              val describePortalQuery = pendingDescribePortalQueue.removeFirst()
              LOGGER.log(
                Level.FINEST,
                " FE marking setPortalDescribed(false) for query {0}",
                describePortalQuery
              )
              describePortalQuery.setPortalDescribed(false)
            }
            pendingBindQueue.clear() // No more BindComplete messages expected.
            pendingExecuteQueue.clear() // No more query executions expected.
          }

        case PgMessageType.COPY_IN_RESPONSE =>
          LOGGER.log(Level.FINEST, " <=BE CopyInResponse")
          LOGGER.log(Level.FINEST, " FE=> CopyFail")

          // COPY sub-protocol is not implemented yet
          // We'll send a CopyFail message for COPY FROM STDIN so that
          // server does not wait for the data.

          val buf =
            "COPY commands are only supported using the CopyManager API."
              .getBytes(StandardCharsets.US_ASCII)
          pgStream.sendChar(PgMessageType.COPY_FAIL)
          pgStream.sendInteger4(buf.length + 4 + 1)
          pgStream.send(buf)
          pgStream.sendChar(0)
          pgStream.flush()
          sendSync() // send sync message
          skipMessage() // skip the response message

        case PgMessageType.COPY_OUT_RESPONSE =>
          LOGGER.log(Level.FINEST, " <=BE CopyOutResponse")

          skipMessage()
          // In case of CopyOutResponse, we cannot abort data transfer,
          // so just throw an error and ignore CopyData messages
          handler.handleError(
            new PSQLException(
              GT.tr(
                "COPY commands are only supported using the CopyManager API."
              ),
              PSQLState.NOT_IMPLEMENTED
            )
          )

        case PgMessageType.COPY_DONE =>
          skipMessage()
          LOGGER.log(Level.FINEST, " <=BE CopyDone")

        case PgMessageType.COPY_DATA =>
          skipMessage()
          LOGGER.log(Level.FINEST, " <=BE CopyData")

        case _ =>
          throw new IOException("Unexpected packet type: " + c)
      }

    }
  }

  /** Ignore the response message by reading the message length and skipping
    * over those bytes in the communication stream.
    */
  @throws[IOException]
  private def skipMessage(): Unit = {
    val len = pgStream.receiveInteger4()

    // Java assert (disabled by default, no -ea), not executed:
    // assert len >= 4 : "Length from skip message must be at least 4 ";

    // skip len-4 (length includes the 4 bytes for message length itself
    pgStream.skip(len - 4)
  }

  @throws[SQLException]
  override def fetch(
      cursor: ResultCursor,
      handler0: ResultHandler,
      fetchSize: Int,
      adaptiveFetch: Boolean
  ): Unit = {
    var handler = handler0
    val ignore = lock.obtain()
    try {
      waitOnLock()
      val portal = cursor.asInstanceOf[Portal]

      // Insert a ResultHandler that turns bare command statuses into empty datasets
      // (if the fetch returns no rows, we see just a CommandStatus..)
      val delegateHandler = handler
      val query = castNonNull(portal.getQuery())
      handler = new ResultHandlerDelegate(delegateHandler) {
        override def handleCommandStatus(
            status: String,
            updateCount: Long,
            insertOID: Long
        ): Unit = {
          handleResultRows(query, NO_FIELDS, new ArrayList[Tuple](), null)
        }
      }

      // Now actually run it.

      try {
        processDeadParsedQueries()
        processDeadPortals()

        sendExecute(query, portal, fetchSize)
        sendSync()

        processResults(handler, 0, adaptiveFetch)
        estimatedReceiveBufferBytes = 0
      } catch {
        case e: IOException =>
          abort()
          handler.handleError(
            new PSQLException(
              GT.tr("An I/O error occurred while sending to the backend."),
              PSQLState.CONNECTION_FAILURE,
              e
            )
          )
      }

      handler.handleCompletion()
    } finally {
      ignore.close()
    }
  }

  override def getAdaptiveFetchSize(
      adaptiveFetch: Boolean,
      cursor: ResultCursor
  ): Int = boundary {
    if (cursor.isInstanceOf[Portal]) {
      val query: Query | Null = cursor.asInstanceOf[Portal].getQuery()
      if (Objects.nonNull(query)) {
        break(
          adaptiveFetchCache
            .getFetchSizeForQuery(adaptiveFetch, query.nn)
        )
      }
    }
    -1
  }

  override def setAdaptiveFetch(adaptiveFetch: Boolean): Unit =
    this.adaptiveFetchCache.setAdaptiveFetch(adaptiveFetch)

  override def getAdaptiveFetch(): Boolean =
    this.adaptiveFetchCache.getAdaptiveFetch()

  override def addQueryToAdaptiveFetchCache(
      adaptiveFetch: Boolean,
      cursor: ResultCursor
  ): Unit = {
    if (cursor.isInstanceOf[Portal]) {
      val query: Query | Null = cursor.asInstanceOf[Portal].getQuery()
      if (Objects.nonNull(query)) {
        adaptiveFetchCache.addNewQuery(adaptiveFetch, query.nn)
      }
    }
  }

  override def removeQueryFromAdaptiveFetchCache(
      adaptiveFetch: Boolean,
      cursor: ResultCursor
  ): Unit = {
    if (cursor.isInstanceOf[Portal]) {
      val query: Query | Null = cursor.asInstanceOf[Portal].getQuery()
      if (Objects.nonNull(query)) {
        adaptiveFetchCache.removeQuery(adaptiveFetch, query.nn)
      }
    }
  }

  /*
   * Receive the field descriptions from the back end.
   */
  @throws[IOException]
  private def receiveFields(): Array[Field] = {
    pgStream.receiveInteger4() // MESSAGE SIZE
    val size = pgStream.receiveInteger2()
    val fields = new Array[Field](size)

    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(Level.FINEST, " <=BE RowDescription({0})", Integer.valueOf(size))
    }

    var i = 0
    while (i < fields.length) {
      val columnLabel = pgStream.receiveCanonicalString()
      val tableOid = pgStream.receiveInteger4()
      val positionInTable: Short = pgStream.receiveInteger2().toShort
      val typeOid = pgStream.receiveInteger4()
      val typeLength = pgStream.receiveInteger2()
      val typeModifier = pgStream.receiveInteger4()
      val formatType = pgStream.receiveInteger2()
      fields(i) = new Field(
        columnLabel,
        typeOid,
        typeLength,
        typeModifier,
        tableOid,
        positionInTable
      )
      fields(i).setFormat(formatType)

      LOGGER.log(Level.FINEST, "        {0}", fields(i))
      i += 1
    }

    fields
  }

  @throws[IOException]
  private def receiveAsyncNotify(): Unit = {
    val len = pgStream.receiveInteger4() // MESSAGE SIZE
    // Java assert (disabled by default, no -ea), not executed:
    // assert len > 4 : "Length for AsyncNotify must be at least 4";

    val pid = pgStream.receiveInteger4()
    val msg = pgStream.receiveCanonicalString()
    val param = pgStream.receiveString()
    addNotification(new Notification(msg, pid, param))

    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(
        Level.FINEST,
        " <=BE AsyncNotify({0},{1},{2})",
        Array[AnyRef](Integer.valueOf(pid), msg, param)
      )
    }
  }

  @throws[IOException]
  private def receiveErrorResponse(): SQLException = {
    // it's possible to get more than one error message for a query
    // see libpq comments wrt backend closing a connection
    // so, append messages to a string buffer and keep processing
    // check at the bottom to see if we need to throw an exception

    val elen = pgStream.receiveInteger4()
    // Java assert (disabled by default, no -ea), not executed:
    // assert elen > 4 : "Error response length must be greater than 4";

    val totalMessage: EncodingPredictor.DecodeResult =
      pgStream.receiveErrorString(elen - 4)
    val errorMsg = new ServerErrorMessage(totalMessage)

    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(Level.FINEST, " <=BE ErrorMessage({0})", errorMsg.toString())
    }

    val error = new PSQLException(errorMsg, this.logServerErrorDetail)
    if (transactionFailCause == null) {
      transactionFailCause = error
    } else {
      error.initCause(transactionFailCause)
    }
    error
  }

  @throws[IOException]
  private def receiveNoticeResponse(): SQLWarning = {
    val nlen = pgStream.receiveInteger4()
    // Java assert (disabled by default, no -ea), not executed:
    // assert nlen > 4 : "Notice Response length must be greater than 4";

    val warnMsg = new ServerErrorMessage(pgStream.receiveString(nlen - 4))

    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(Level.FINEST, " <=BE NoticeResponse({0})", warnMsg.toString())
    }

    new PSQLWarning(warnMsg)
  }

  @throws[IOException]
  private def receiveCommandStatus(): String = {
    // TODO: better handle the msg len
    val len = pgStream.receiveInteger4()
    // read len -5 bytes (-4 for len and -1 for trailing \0)
    val status = pgStream.receiveString(len - 5)
    // now read and discard the trailing \0
    pgStream.receiveChar() // Receive(1) would allocate new byte[1], so avoid it

    LOGGER.log(Level.FINEST, " <=BE CommandStatus({0})", status)

    status
  }

  private def interpretCommandStatus(
      status: String,
      handler: ResultHandler
  ): Unit = {
    // Scala Native: `return` from the catch becomes a flag tested after it. A break inside `try` throws
    // boundary.Break, and on Native a throw runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
    var parsed = true
    try {
      commandCompleteParser.parse(status)
    } catch {
      case e: SQLException =>
        handler.handleError(e)
        parsed = false
    }
    if (parsed) {
      val oid = commandCompleteParser.getOid()
      val count = commandCompleteParser.getRows()

      handler.handleCommandStatus(status, count, oid)
    }
  }

  @throws[IOException]
  private def receiveRFQ(): Unit = {
    if (pgStream.receiveInteger4() != 5) {
      throw new IOException("unexpected length of ReadyForQuery message")
    }

    val tStatus = pgStream.receiveChar().toChar
    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(
        Level.FINEST,
        " <=BE ReadyForQuery({0})",
        Character.valueOf(tStatus)
      )
    }

    // Update connection state.
    tStatus match {
      case 'I' =>
        transactionFailCause = null
        setTransactionState(TransactionState.IDLE)
      case 'T' =>
        transactionFailCause = null
        setTransactionState(TransactionState.OPEN)
      case 'E' =>
        setTransactionState(TransactionState.FAILED)
      case _ =>
        throw new IOException(
          "unexpected transaction state in ReadyForQuery message: " + tStatus.toInt
        )
    }
  }

  @throws[IOException]
  override protected def sendCloseMessage(): Unit =
    closeAction.sendCloseMessage(pgStream)

  @throws[IOException]
  @throws[SQLException]
  def readStartupMessages(): Unit = boundary {
    var i = 0
    while (i < 1000) {
      val beresp = pgStream.receiveChar()
      beresp match {
        case PgMessageType.READY_FOR_QUERY_RESPONSE =>
          receiveRFQ()
          // Ready For Query; we're done.
          break()

        case PgMessageType.BACKEND_KEY_DATA_RESPONSE =>
          // BackendKeyData
          val msgLen = pgStream.receiveInteger4()
          val pid = pgStream.receiveInteger4()
          val keyLen = msgLen - 8
          var ckey: Array[Byte] = null
          if (ProtocolVersion.v3_0.equals(protocolVersion)) {
            if (keyLen != 4) {
              throw new PSQLException(
                GT.tr(
                  "Protocol error. Cancel Key should be 4 bytes for protocol version {0},"
                    + " but received {1} bytes. Session setup failed.",
                  ProtocolVersion.v3_0,
                  Integer.valueOf(keyLen)
                ),
                PSQLState.PROTOCOL_VIOLATION
              )
            }
          }
          if (ProtocolVersion.v3_2.equals(protocolVersion)) {
            if (keyLen > 256) {
              throw new PSQLException(
                GT.tr(
                  "Protocol error. Cancel Key cannot be greater than 256 for protocol version {0},"
                    + " but received {1} bytes. Session setup failed.",
                  ProtocolVersion.v3_2,
                  Integer.valueOf(keyLen)
                ),
                PSQLState.PROTOCOL_VIOLATION
              )
            }
          }
          ckey = pgStream.receive(keyLen)

          if (LOGGER.isLoggable(Level.FINEST)) {
            LOGGER.log(
              Level.FINEST,
              " <=BE BackendKeyData(pid={0},ckey={1})",
              Array[AnyRef](Integer.valueOf(pid), ckey)
            )
          }

          setBackendKeyData(pid, ckey)

        case PgMessageType.ERROR_RESPONSE =>
          // Error
          throw receiveErrorResponse()

        case PgMessageType.NOTICE_RESPONSE =>
          // Warning
          addWarning(receiveNoticeResponse())

        case PgMessageType.PARAMETER_STATUS_RESPONSE =>
          // ParameterStatus
          receiveParameterStatus()

        case _ =>
          if (LOGGER.isLoggable(Level.FINEST)) {
            LOGGER.log(
              Level.FINEST,
              "  invalid message type={0}",
              Character.valueOf(beresp.toChar)
            )
          }
          throw new PSQLException(
            GT.tr("Protocol error.  Session setup failed."),
            PSQLState.PROTOCOL_VIOLATION
          )
      }
      i += 1
    }
    throw new PSQLException(
      GT.tr("Protocol error.  Session setup failed."),
      PSQLState.PROTOCOL_VIOLATION
    )
  }

  @throws[IOException]
  @throws[SQLException]
  def receiveParameterStatus(): Unit = boundary {
    // ParameterStatus
    pgStream.receiveInteger4() // MESSAGE SIZE
    val name = pgStream.receiveCanonicalStringIfPresent()
    val value = pgStream.receiveCanonicalStringIfPresent()

    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(
        Level.FINEST,
        " <=BE ParameterStatus({0} = {1})",
        Array[AnyRef](name, value)
      )
    }

    // if the name is empty, there is nothing to do
    if (name.isEmpty()) {
      break()
    }

    // Update client-visible parameter status map for getParameterStatuses()
    onParameterStatus(name, value)

    if ("client_encoding".equals(name)) {
      if (allowEncodingChanges) {
        if (!"UTF8".equalsIgnoreCase(value) && !"UTF-8".equalsIgnoreCase(value)) {
          LOGGER.log(
            Level.FINE,
            "pgjdbc expects client_encoding to be UTF8 for proper operation. Actual encoding is {0}",
            value
          )
        }
        pgStream.setEncoding(Encoding.getDatabaseEncoding(value))
      } else if (
        !"UTF8".equalsIgnoreCase(value) && !"UTF-8".equalsIgnoreCase(value)
      ) {
        close() // we're screwed now; we can't trust any subsequent string.
        throw new PSQLException(
          GT.tr(
            "The server''s client_encoding parameter was changed to {0}. The JDBC driver requires client_encoding to be UTF8 for correct operation.",
            value
          ),
          PSQLState.CONNECTION_FAILURE
        )

      }
    }

    if (
      "DateStyle".equals(name) && !value.startsWith("ISO")
      && !value.toUpperCase(Locale.ROOT).startsWith("ISO")
    ) {
      close() // we're screwed now; we can't trust any subsequent date.
      throw new PSQLException(
        GT.tr(
          "The server''s DateStyle parameter was changed to {0}. The JDBC driver requires DateStyle to begin with ISO for correct operation.",
          value
        ),
        PSQLState.CONNECTION_FAILURE
      )
    }

    if ("standard_conforming_strings".equals(name)) {
      if ("on".equals(value)) {
        setStandardConformingStrings(true)
      } else if ("off".equals(value)) {
        setStandardConformingStrings(false)
      } else {
        close()
        // we're screwed now; we don't know how to escape string literals
        throw new PSQLException(
          GT.tr(
            "The server''s standard_conforming_strings parameter was reported as {0}. The JDBC driver expected on or off.",
            value
          ),
          PSQLState.CONNECTION_FAILURE
        )
      }
      break()
    }

    if ("TimeZone".equals(name)) {
      setTimeZone(TimestampUtils.parseBackendTimeZone(value))
    } else if ("application_name".equals(name)) {
      setApplicationName(value)
    } else if ("server_version_num".equals(name)) {
      setServerVersionNum(Integer.parseInt(value))
    } else if ("server_version".equals(name)) {
      setServerVersion(value)
    } else if ("integer_datetimes".equals(name)) {
      if ("on".equals(value)) {
        setIntegerDateTimes(true)
      } else if ("off".equals(value)) {
        setIntegerDateTimes(false)
      } else {
        throw new PSQLException(
          GT.tr("Protocol error.  Session setup failed."),
          PSQLState.PROTOCOL_VIOLATION
        )
      }
    }
  }

  def setTimeZone(timeZone: TimeZone): Unit = {
    this.timeZone = timeZone
  }

  override def getTimeZone(): TimeZone | Null = timeZone

  def setApplicationName(applicationName: String): Unit = {
    this.applicationName = applicationName
  }

  override def getApplicationName(): String = {
    val name = applicationName
    if (name == null) {
      ""
    } else {
      name
    }
  }

  override def getReplicationProtocol(): ReplicationProtocol =
    replicationProtocol

  override def addBinaryReceiveOid(oid: Int): Unit =
    useBinaryReceiveForOids.synchronized {
      useBinaryReceiveForOids.add(oid)
    }

  override def removeBinaryReceiveOid(oid: Int): Unit =
    useBinaryReceiveForOids.synchronized {
      useBinaryReceiveForOids.remove(oid)
    }

  override def getBinaryReceiveOids(): JSet[? <: Integer] =
    // copy the values to prevent ConcurrentModificationException when reader accesses the elements
    useBinaryReceiveForOids.synchronized {
      useBinaryReceiveForOids.toMutableSet()
    }

  override def useBinaryForReceive(oid: Int): Boolean =
    useBinaryReceiveForOids.synchronized {
      useBinaryReceiveForOids.contains(oid)
    }

  override def setBinaryReceiveOids(oids: JSet[Integer]): Unit =
    useBinaryReceiveForOids.synchronized {
      useBinaryReceiveForOids.clear()
      useBinaryReceiveForOids.addAll(oids)
    }

  override def addBinarySendOid(oid: Int): Unit =
    useBinarySendForOids.synchronized {
      useBinarySendForOids.add(oid)
    }

  override def removeBinarySendOid(oid: Int): Unit =
    useBinarySendForOids.synchronized {
      useBinarySendForOids.remove(oid)
    }

  override def getBinarySendOids(): JSet[? <: Integer] =
    // copy the values to prevent ConcurrentModificationException when reader accesses the elements
    useBinarySendForOids.synchronized {
      useBinarySendForOids.toMutableSet()
    }

  override def useBinaryForSend(oid: Int): Boolean =
    useBinarySendForOids.synchronized {
      useBinarySendForOids.contains(oid)
    }

  override def setBinarySendOids(oids: JSet[Integer]): Unit =
    useBinarySendForOids.synchronized {
      useBinarySendForOids.clear()
      useBinarySendForOids.addAll(oids)
    }

  private def setIntegerDateTimes(state: Boolean): Unit = {
    integerDateTimes = state
  }

  override def getIntegerDateTimes(): Boolean = integerDateTimes

  private val pendingParseQueue: Deque[SimpleQuery] =
    new ArrayDeque[SimpleQuery]()
  private val pendingBindQueue: Deque[Portal] = new ArrayDeque[Portal]()
  private val pendingExecuteQueue: Deque[ExecuteRequest] =
    new ArrayDeque[ExecuteRequest]()
  private val pendingDescribeStatementQueue: Deque[DescribeRequest] =
    new ArrayDeque[DescribeRequest]()
  private val pendingDescribePortalQueue: Deque[SimpleQuery] =
    new ArrayDeque[SimpleQuery]()

  private var nextUniqueID: Long = 1
  // allowEncodingChanges and cleanupSavePoints are declared above (pgjdbc assigns them in the
  // constructor body, before readStartupMessages()).

  /** The estimated server response size since we last consumed the input
    * stream from the server, in bytes.
    *
    * <p>Starts at zero, reset by every Sync message. Mainly used for
    * batches.</p>
    *
    * <p>Used to avoid deadlocks, see MAX_BUFFERED_RECV_BYTES.</p>
    */
  private var estimatedReceiveBufferBytes: Int = 0

  private val beginTransactionQuery: SimpleQuery =
    new SimpleQuery(
      new NativeQuery("BEGIN", null, false, SqlCommand.BLANK),
      null,
      false
    )

  private val beginReadOnlyTransactionQuery: SimpleQuery =
    new SimpleQuery(
      new NativeQuery("BEGIN READ ONLY", null, false, SqlCommand.BLANK),
      null,
      false
    )

  private val emptyQuery: SimpleQuery =
    new SimpleQuery(
      new NativeQuery(
        "",
        null,
        false,
        SqlCommand.createStatementTypeInfo(SqlCommandType.BLANK)
      ),
      null,
      false
    )

  private val autoSaveQuery: SimpleQuery =
    new SimpleQuery(
      new NativeQuery(
        "SAVEPOINT PGJDBC_AUTOSAVE",
        null,
        false,
        SqlCommand.BLANK
      ),
      null,
      false
    )

  private val releaseAutoSave: SimpleQuery =
    new SimpleQuery(
      new NativeQuery(
        "RELEASE SAVEPOINT PGJDBC_AUTOSAVE",
        null,
        false,
        SqlCommand.BLANK
      ),
      null,
      false
    )

  /*
  In autosave mode we use this query to roll back errored transactions
   */
  private val restoreToAutoSave: SimpleQuery =
    new SimpleQuery(
      new NativeQuery(
        "ROLLBACK TO SAVEPOINT PGJDBC_AUTOSAVE",
        null,
        false,
        SqlCommand.BLANK
      ),
      null,
      false
    )

  // Last statement of pgjdbc's constructor. It runs here, after every field
  // initializer above, matching Java's "field initializers, then constructor
  // body" order.
  readStartupMessages()
}

object QueryExecutorImpl {

  /** Scala Native: forces this object's initializer (see the class constructor). */
  private[v3] def ensureInitialized(): Unit = ()

  private val LOGGER: Logger =
    Logger.getLogger(classOf[QueryExecutorImpl].getName())

  private val NO_FIELDS: Array[Field] = new Array[Field](0)

  //canonicalize commonly seen strings to reduce memory and speed comparisons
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

  private val MAX_BUFFERED_RECV_BYTES: Int = 64000
  private val NODATA_QUERY_RESPONSE_SIZE_BYTES: Int = 250

  private val UNNAMED_PORTAL: Portal = new Portal(null, "unnamed")

  private def startsWithIgnoreCase(str: String, prefix: String): Boolean =
    str.regionMatches(true, 0, prefix, 0, prefix.length())

  /** Scala Native: stands in for pgjdbc's `PhantomReference` cleanup refs on
    * `parsedQueryCleanupQueue`/`openPortalCleanupQueue`. The 0.5.x javalib
    * never enqueues a `PhantomReference`; only `WeakReference` is
    * GC-integrated (same shim as `util.LazyCleanerImpl.Node`). Its
    * `WeakReference.clear()` also calls `enqueue()`, and `poll()` resets the
    * enqueued flag, so the `deadRef.clear()` after `poll()` in
    * processDeadParsedQueries/processDeadPortals would enqueue the reference a
    * second time. The JDK enqueues a reference at most once; this subclass
    * restores that rule.
    *
    * TODO: fix upstream when proven correct
    */
  private[v3] final class CleanupReference[T](
      referent: T,
      queue: ReferenceQueue[T]
  ) extends WeakReference[T](referent, queue) {
    private var everEnqueued: Boolean = false

    override def enqueue(): Boolean = synchronized {
      if (everEnqueued) {
        false
      } else {
        val enqueued = super.enqueue()
        if (enqueued) {
          everEnqueued = true
        }
        enqueued
      }
    }
  }
}
