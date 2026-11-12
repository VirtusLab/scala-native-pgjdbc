/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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

abstract class QueryExecutorBase(
    protected val pgStream: PGStream,
    private val cancelSignalTimeout: Int,
    info: Properties
) extends QueryExecutor {

  private val LOGGER = Logger.getLogger(classOf[QueryExecutorBase].getName)

  private val user: String = PGProperty.USER.getOrDefault(info)
  private val database: String = PGProperty.PG_DBNAME.getOrDefault(info)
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
  protected val logServerErrorDetail: Boolean =
    PGProperty.LOG_SERVER_ERROR_DETAIL.getBoolean(info)

  protected var protocolVersion: ProtocolVersion = pgStream.getProtocolVersion()
  private var cancelPid: Int = 0
  private var cancelKey: Array[Byte] | Null = null
  private var serverVersion: String | Null = null
  private var serverVersionNum: Int = 0
  @volatile private var transactionState: TransactionState =
    TransactionState.IDLE
  private var preferQueryMode: PreferQueryMode =
    PreferQueryMode.of(PGProperty.PREFER_QUERY_MODE.getOrDefault(info))
  private var autoSave: AutoSave =
    AutoSave.of(PGProperty.AUTOSAVE.getOrDefault(info))
  private var flushCacheOnDeallocate: Boolean = true

  @volatile private var standardConformingStrings: Boolean = false

  private var warnings: SQLWarning | Null = null
  private val notifications = new ArrayList[PGNotification]()

  private val cachedQueryCreateAction = new CachedQueryCreateAction(this)
  private val statementCache = new LruCache[AnyRef, CachedQuery](
    Math.max(0, PGProperty.PREPARED_STATEMENT_CACHE_QUERIES.getInt(info)),
    Math.max(
      0,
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

  private val parameterStatuses =
    new TreeMap[String, String](String.CASE_INSENSITIVE_ORDER)

  protected val lock: ResourceLock = new ResourceLock()
  protected val lockCondition: Condition = lock.newCondition()

  protected val closeAction: QueryExecutorCloseAction = createCloseAction()

  protected def createCloseAction(): QueryExecutorCloseAction =
    new QueryExecutorCloseAction(pgStream)

  @deprecated("use getCloseAction() instead", "")
  @throws[IOException]
  protected def sendCloseMessage(): Unit

  override def setNetworkTimeout(milliseconds: Int): Unit =
    pgStream.setNetworkTimeout(milliseconds)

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

  override def abort(): Unit = closeAction.abort()

  override def getCloseAction(): Closeable = closeAction

  override def close(): Unit = {
    if (closeAction.isClosed()) return
    try {
      getCloseAction().close()
    } catch {
      case ioe: IOException =>
        LOGGER.log(Level.FINEST, "Discarding IOException on close:", ioe)
    }
  }

  override def isClosed(): Boolean = closeAction.isClosed()

  @throws[SQLException]
  override def sendQueryCancel(): Unit = {
    // In the libpq-backed driver, cancel is handled via PQcancel
    // This is a stub; the real implementation will use libpq
    val key = this.cancelKey
    if (key == null) {
      LOGGER.log(
        Level.FINEST,
        " FE=> Can't send cancel request since cancelKey is null. It might be the cancel key is not received yet"
      )
      return
    }
    LOGGER.log(
      Level.FINEST,
      " FE=> CancelRequest(pid={0},ckey={1})",
      Array[AnyRef](cancelPid.asInstanceOf[AnyRef], key.asInstanceOf[AnyRef])
    )
    // PGStream-based cancel not applicable with libpq, stub for now
  }

  def addWarning(newWarning: SQLWarning): Unit = {
    val ignore = lock.obtain()
    try {
      if (warnings == null) {
        warnings = newWarning
      } else {
        warnings.nn.setNextWarning(newWarning)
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
    val sv = this.serverVersion
    if (sv == null)
      throw new IllegalStateException("serverVersion must not be null")
    sv
  }

  override def getServerVersionNum(): Int = {
    if (serverVersionNum != 0) return serverVersionNum
    serverVersionNum = Utils.parseServerVersionStr(getServerVersion())
    serverVersionNum
  }

  def setServerVersion(serverVersion: String): Unit = {
    this.serverVersion = serverVersion
  }

  def setServerVersionNum(serverVersionNum: Int): Unit = {
    this.serverVersionNum = serverVersionNum
  }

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
  def setEncoding(encoding: Encoding): Unit = pgStream.setEncoding(encoding)

  override def getEncoding(): Encoding = pgStream.getEncoding()

  override def isReWriteBatchedInsertsEnabled(): Boolean = reWriteBatchedInserts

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

  override def releaseQuery(cachedQuery: CachedQuery): Unit =
    statementCache.put(cachedQuery.key, cachedQuery)

  override final def createQueryKey(
      sql: String,
      escapeProcessing: Boolean,
      isParameterized: Boolean,
      columnNames: String*
  ): AnyRef = {
    val key: AnyRef =
      if (columnNames == null || columnNames.length != 0) {
        new QueryWithReturningColumnsKey(
          sql,
          isParameterized,
          escapeProcessing,
          columnNames.toArray
        )
      } else if (isParameterized) {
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

  protected def willHealViaReparse(e: SQLException): Boolean = {
    if (e == null || e.getSQLState() == null) return false

    if (PSQLState.INVALID_SQL_STATEMENT_NAME.getState() == e.getSQLState())
      return true
    if (PSQLState.NOT_IMPLEMENTED.getState() != e.getSQLState()) return false

    e match {
      case pe: PSQLException =>
        val serverErrorMessage = pe.getServerErrorMessage()
        if (serverErrorMessage == null) return false
        val routine = serverErrorMessage.getRoutine()
        "RevalidateCachedQuery" == routine || "RevalidateCachedPlan" == routine
      case _ => false
    }
  }

  override def willHealOnRetry(e: SQLException): Boolean = {
    if (
      autoSave == AutoSave.NEVER && getTransactionState() == TransactionState.FAILED
    ) return false
    willHealViaReparse(e)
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

  protected def onParameterStatus(
      parameterName: String,
      parameterStatus: String
  ): Unit = {
    if (parameterName == null || "" == parameterName) {
      throw new IllegalStateException(
        "attempt to set GUC_REPORT parameter with null or empty-string name"
      )
    }
    parameterStatuses.put(parameterName, parameterStatus)
  }
}
