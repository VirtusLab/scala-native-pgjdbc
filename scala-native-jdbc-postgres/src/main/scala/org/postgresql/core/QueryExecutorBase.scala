/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.{PGNotification, PGProperty}
import org.postgresql.jdbc.{
  AutoSave,
  EscapeSyntaxCallMode,
  PreferQueryMode,
  ResourceLock
}
import org.postgresql.util.{
  HostSpec,
  LruCache,
  PSQLException,
  PSQLState,
  ServerErrorMessage
}

import java.io.{Closeable, IOException}
import java.sql.{SQLException, SQLWarning}
import java.util.{ArrayList, Collections, Map as JMap, Properties, TreeMap}
import java.util.concurrent.locks.Condition
import java.util.logging.{Level, Logger}
import scala.util.boundary
import scala.util.boundary.break

abstract class QueryExecutorBase @throws[SQLException] protected (
    // Java `protected` includes package access: protected[core] (tests read it, as pgjdbc's
    // ConnectionTest.pGStreamSettings does through reflection).
    protected[core] final val pgStream: PGStream,
    cancelSignalTimeout: Int,
    info: Properties
) extends QueryExecutor {
  import QueryExecutorBase.LOGGER

  protected var protocolVersion: ProtocolVersion = pgStream.getProtocolVersion()
  private val user: String = PGProperty.USER.getOrDefault(info)
  private val database: String = PGProperty.PG_DBNAME.getOrDefault(info)

  private var cancelPid: Int = 0
  private var cancelKey: Array[Byte] | Null = null
  private var serverVersion: String | Null = null
  private var serverVersionNum: Int = 0
  @volatile private var transactionState: TransactionState =
    TransactionState.IDLE
  private val reWriteBatchedInserts: Boolean =
    PGProperty.REWRITE_BATCHED_INSERTS.getBoolean(info)
  private val columnSanitiserDisabled: Boolean =
    PGProperty.DISABLE_COLUMN_SANITISER.getBoolean(info)
  private val escapeSyntaxCallMode: EscapeSyntaxCallMode = {
    val callMode = PGProperty.ESCAPE_SYNTAX_CALL_MODE.getOrDefault(info)
    EscapeSyntaxCallMode.of(callMode)
  }
  private val quoteReturningIdentifiers: Boolean =
    PGProperty.QUOTE_RETURNING_IDENTIFIERS.getBoolean(info)
  private var preferQueryMode: PreferQueryMode = {
    val preferMode = PGProperty.PREFER_QUERY_MODE.getOrDefault(info)
    PreferQueryMode.of(preferMode)
  }
  private var autoSave: AutoSave =
    AutoSave.of(PGProperty.AUTOSAVE.getOrDefault(info))
  private var flushCacheOnDeallocate: Boolean = true
  protected final val logServerErrorDetail: Boolean =
    PGProperty.LOG_SERVER_ERROR_DETAIL.getBoolean(info)

  // default value for server versions that don't report standard_conforming_strings
  @volatile private var standardConformingStrings: Boolean = false

  private var warnings: SQLWarning | Null = null
  private val notifications = new ArrayList[PGNotification]()

  // For getParameterStatuses(), GUC_REPORT tracking
  private val parameterStatuses =
    new TreeMap[String, String](String.CASE_INSENSITIVE_ORDER)

  protected final val lock: ResourceLock = new ResourceLock()
  protected final val lockCondition: Condition = lock.newCondition()

  // assignment, argument
  private val cachedQueryCreateAction: CachedQueryCreateAction =
    new CachedQueryCreateAction(this)
  private val statementCache: LruCache[AnyRef, CachedQuery] =
    new LruCache[AnyRef, CachedQuery](
      Math.max(0, PGProperty.PREPARED_STATEMENT_CACHE_QUERIES.getInt(info)),
      Math.max(
        0L,
        PGProperty.PREPARED_STATEMENT_CACHE_SIZE_MIB.getInt(info) * 1024L * 1024L
      ),
      false,
      cachedQueryCreateAction,
      new LruCache.EvictAction[CachedQuery] {
        @throws[SQLException]
        override def evict(cachedQuery: CachedQuery): Unit = {
          cachedQuery.query.close()
        }
      }
    )
  // method.invocation
  protected final val closeAction: QueryExecutorCloseAction =
    createCloseAction()

  protected def createCloseAction(): QueryExecutorCloseAction =
    new QueryExecutorCloseAction(pgStream)

  /** Sends "terminate connection" message to the backend.
    * @throws IOException
    *   in case connection termination fails
    * @deprecated
    *   use [[getCloseAction]] instead
    */
  @deprecated("use getCloseAction() instead", "")
  @throws[IOException]
  protected def sendCloseMessage(): Unit

  @throws[IOException]
  override def setNetworkTimeout(milliseconds: Int): Unit = {
    pgStream.setNetworkTimeout(milliseconds)
  }

  @throws[IOException]
  override def getNetworkTimeout(): Int =
    pgStream.getNetworkTimeout()

  override def getHostSpec(): HostSpec =
    pgStream.getHostSpec()

  override def getUser(): String = user

  override def getDatabase(): String = database

  def setBackendKeyData(cancelPid: Int, cancelKey: Array[Byte]): Unit = {
    this.cancelPid = cancelPid
    this.cancelKey = cancelKey
  }

  override def getBackendPID(): Int = cancelPid

  override def abort(): Unit = {
    closeAction.abort()
  }

  override def getCloseAction(): Closeable = closeAction

  override def close(): Unit = {
    if (!closeAction.isClosed()) {
      try {
        getCloseAction().close()
      } catch {
        case ioe: IOException =>
          LOGGER.log(Level.FINEST, "Discarding IOException on close:", ioe)
      }
    }
  }

  override def isClosed(): Boolean = closeAction.isClosed()

  @throws[SQLException]
  override def sendQueryCancel(): Unit = {

    var cancelStream: PGStream | Null = null

    // Now we need to construct and send a cancel packet
    try {
      val cancelKey = this.cancelKey
      if (cancelKey == null) {
        LOGGER.log(
          Level.FINEST,
          " FE=> Can't send cancel request since cancelKey is null. It might be the cancel key is not received yet"
        )
      } else {
        if (LOGGER.isLoggable(Level.FINEST)) {
          LOGGER.log(
            Level.FINEST,
            " FE=> CancelRequest(pid={0},ckey={1})",
            Array[AnyRef](Int.box(cancelPid), cancelKey)
          )
        }

        // Cancel signal is variable since protocol 3.2 so we use cancelKey.length + 12
        val stream = new PGStream(
          pgStream.getSocketFactory(),
          pgStream.getHostSpec(),
          cancelSignalTimeout,
          cancelKey.length + 12
        )
        cancelStream = stream
        if (cancelSignalTimeout > 0) {
          stream.setNetworkTimeout(cancelSignalTimeout)
        }
        // send the length including self
        stream.sendInteger4(cancelKey.length + 12)
        stream.sendInteger2(1234)
        stream.sendInteger2(5678)
        stream.sendInteger4(cancelPid)
        stream.send(cancelKey)
        stream.flush()
        stream.receiveEOF()
      }
    } catch {
      case e: IOException =>
        // Safe to ignore.
        LOGGER.log(Level.FINEST, "Ignoring exception on cancel request:", e)
    } finally {
      val s = cancelStream
      if (s != null) {
        try {
          s.close()
        } catch {
          case _: IOException =>
          // Ignored.
        }
      }
    }
  }

  def addWarning(newWarning: SQLWarning): Unit = {
    val ignore = lock.obtain()
    try {
      val w = warnings
      if (w == null) {
        warnings = newWarning
      } else {
        w.setNextWarning(newWarning)
      }
    } finally {
      ignore.close()
    }
  }

  def addNotification(notification: PGNotification): Unit = {
    val ignore = lock.obtain()
    try {
      notifications.add(notification)
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def getNotifications(): Array[PGNotification] = {
    val ignore = lock.obtain()
    try {
      val array = notifications.toArray(new Array[PGNotification](0))
      notifications.clear()
      array
    } finally {
      ignore.close()
    }
  }

  override def getWarnings(): SQLWarning | Null = {
    val ignore = lock.obtain()
    try {
      val chain = warnings
      warnings = null
      chain
    } finally {
      ignore.close()
    }
  }

  override def getServerVersion(): String = {
    val serverVersion = this.serverVersion
    if (serverVersion == null) {
      throw new IllegalStateException("serverVersion must not be null")
    }
    serverVersion
  }

  override def getServerVersionNum(): Int = {
    if (serverVersionNum != 0) {
      serverVersionNum
    } else {
      serverVersionNum = Utils.parseServerVersionStr(getServerVersion())
      serverVersionNum
    }
  }

  def setServerVersion(serverVersion: String): Unit = {
    this.serverVersion = serverVersion
  }

  def setServerVersionNum(serverVersionNum: Int): Unit = {
    this.serverVersionNum = serverVersionNum
  }

  // @Holding("lock")
  def setTransactionState(state: TransactionState): Unit = {
    transactionState = state
  }

  def setStandardConformingStrings(value: Boolean): Unit = {
    standardConformingStrings = value
  }

  override def getStandardConformingStrings(): Boolean =
    standardConformingStrings

  override def getQuoteReturningIdentifiers(): Boolean =
    quoteReturningIdentifiers

  override def getTransactionState(): TransactionState = transactionState

  @throws[IOException]
  def setEncoding(encoding: Encoding): Unit = {
    pgStream.setEncoding(encoding)
  }

  override def getEncoding(): Encoding = pgStream.getEncoding()

  override def isReWriteBatchedInsertsEnabled(): Boolean =
    this.reWriteBatchedInserts

  @throws[SQLException]
  override final def borrowQuery(sql: String): CachedQuery =
    statementCache.borrow(sql)

  @throws[SQLException]
  override final def borrowCallableQuery(sql: String): CachedQuery =
    statementCache.borrow(new CallableQueryKey(sql))

  @throws[SQLException]
  override final def borrowReturningQuery(
      sql: String,
      columnNames: Array[String] | Null
  ): CachedQuery =
    statementCache.borrow(
      new QueryWithReturningColumnsKey(sql, true, true, columnNames)
    )

  @throws[SQLException]
  override def borrowQueryByKey(key: AnyRef): CachedQuery =
    statementCache.borrow(key)

  override def releaseQuery(cachedQuery: CachedQuery): Unit = {
    statementCache.put(cachedQuery.key, cachedQuery)
  }

  override final def createQueryKey(
      sql: String,
      escapeProcessing: Boolean,
      isParameterized: Boolean,
      columnNames: String*
  ): AnyRef = {
    // A Java caller may pass a null String[] for the varargs parameter
    val columnNamesArray: Array[String] | Null =
      if (columnNames == null) null else columnNames.toArray
    val key: AnyRef =
      if (columnNamesArray == null || columnNamesArray.length != 0) {
        // Null means "return whatever sensible columns are" (e.g. primary key, or serial, or something like that)
        new QueryWithReturningColumnsKey(
          sql,
          isParameterized,
          escapeProcessing,
          columnNamesArray
        )
      } else if (isParameterized) {
        // If no generated columns requested, just use the SQL as a cache key
        sql
      } else {
        new BaseQueryKey(sql, false, escapeProcessing)
      }
    key
  }

  @throws[SQLException]
  override def createQueryByKey(key: AnyRef): CachedQuery =
    cachedQueryCreateAction.create(key)

  @throws[SQLException]
  override final def createQuery(
      sql: String,
      escapeProcessing: Boolean,
      isParameterized: Boolean,
      columnNames: String*
  ): CachedQuery = {
    val key =
      createQueryKey(sql, escapeProcessing, isParameterized, columnNames*)
    // Note: cache is not reused here for two reasons:
    //   1) Simplify initial implementation for simple statements
    //   2) Non-prepared statements are likely to have literals, thus query reuse would not be often
    createQueryByKey(key)
  }

  override def isColumnSanitiserDisabled(): Boolean = columnSanitiserDisabled

  override def getEscapeSyntaxCallMode(): EscapeSyntaxCallMode =
    escapeSyntaxCallMode

  override def getPreferQueryMode(): PreferQueryMode = preferQueryMode

  override def setPreferQueryMode(mode: PreferQueryMode): Unit = {
    preferQueryMode = mode
  }

  override def getAutoSave(): AutoSave = autoSave

  override def setAutoSave(autoSave: AutoSave): Unit = {
    this.autoSave = autoSave
  }

  protected def willHealViaReparse(e: SQLException): Boolean = boundary {
    if (e == null || e.getSQLState() == null) {
      break(false)
    }

    // "prepared statement \"S_2\" does not exist"
    if (PSQLState.INVALID_SQL_STATEMENT_NAME.getState().equals(e.getSQLState())) {
      break(true)
    }
    if (!PSQLState.NOT_IMPLEMENTED.getState().equals(e.getSQLState())) {
      break(false)
    }

    if (!e.isInstanceOf[PSQLException]) {
      break(false)
    }

    val pe = e.asInstanceOf[PSQLException]

    val serverErrorMessage: ServerErrorMessage | Null =
      pe.getServerErrorMessage()
    if (serverErrorMessage == null) {
      break(false)
    }
    // "cached plan must not change result type"
    val routine = serverErrorMessage.getRoutine()
    "RevalidateCachedQuery".equals(routine) || // 9.2+
    "RevalidateCachedPlan".equals(routine) // <= 9.1
  }

  override def willHealOnRetry(e: SQLException): Boolean = {
    if (
      autoSave == AutoSave.NEVER && getTransactionState() == TransactionState.FAILED
    ) {
      // If autorollback is not activated, then every statement will fail with
      // 'transaction is aborted', etc, etc
      false
    } else {
      willHealViaReparse(e)
    }
  }

  def isFlushCacheOnDeallocate(): Boolean = flushCacheOnDeallocate

  override def setFlushCacheOnDeallocate(
      flushCacheOnDeallocate: Boolean
  ): Unit = {
    this.flushCacheOnDeallocate = flushCacheOnDeallocate
  }

  protected def hasNotifications(): Boolean = !notifications.isEmpty()

  override final def getParameterStatuses(): JMap[String, String] =
    Collections.unmodifiableMap(parameterStatuses)

  override final def getParameterStatus(parameterName: String): String | Null =
    parameterStatuses.get(parameterName)

  /** Update the parameter status map in response to a new ParameterStatus wire
    * protocol message.
    *
    * <p>The server sends ParameterStatus messages when GUC_REPORT settings are
    * initially assigned and whenever they change.</p>
    *
    * <p>A future version may invoke a client-defined listener class at this
    * point, so this should be the only access path.</p>
    *
    * <p>Keys are case-insensitive and case-preserving.</p>
    *
    * <p>The server doesn't provide a way to report deletion of a reportable
    * parameter so we don't expose one here.</p>
    *
    * @param parameterName
    *   case-insensitive case-preserving name of parameter to create or update
    * @param parameterStatus
    *   new value of parameter
    * @see
    *   org.postgresql.PGConnection#getParameterStatuses
    * @see
    *   org.postgresql.PGConnection#getParameterStatus
    */
  protected def onParameterStatus(
      parameterName: String,
      parameterStatus: String
  ): Unit = {
    if (parameterName == null || "".equals(parameterName)) {
      throw new IllegalStateException(
        "attempt to set GUC_REPORT parameter with null or empty-string name"
      )
    }

    parameterStatuses.put(parameterName, parameterStatus)
  }
}

object QueryExecutorBase {
  private val LOGGER: Logger =
    Logger.getLogger(classOf[QueryExecutorBase].getName)
}
