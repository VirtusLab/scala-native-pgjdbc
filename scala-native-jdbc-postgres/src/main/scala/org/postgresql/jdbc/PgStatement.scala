/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.Driver
import org.postgresql.core.{
  BaseConnection,
  BaseStatement,
  CachedQuery,
  Field,
  ParameterList,
  Provider,
  Query,
  QueryExecutor,
  ResultCursor,
  ResultHandlerBase,
  SqlCommand,
  Tuple
}
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.sql.{Connection, ResultSet, SQLException, SQLWarning, Statement}
import java.util.{ArrayList, TimerTask}
import java.util.{List => JList}
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.{
  AtomicIntegerFieldUpdater,
  AtomicReferenceFieldUpdater
}

/** PostgreSQL JDBC Statement implementation.
  *
  * Wave 5.7f Phase C port of
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/jdbc/PgStatement.java`.
  */
class PgStatement(
    val connection: PgConnection,
    rsType: Int,
    rsConcurrency: Int,
    rsHoldability: Int
) extends BaseStatement {
  import PgStatement._

  // validation check for allowed values of resultset type
  if (
    rsType != ResultSet.TYPE_FORWARD_ONLY
    && rsType != ResultSet.TYPE_SCROLL_INSENSITIVE
    && rsType != ResultSet.TYPE_SCROLL_SENSITIVE
  ) {
    throw new PSQLException(
      GT.tr("Unknown value for ResultSet type"),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }
  protected val resultsettype: Int = rsType

  // validation check for allowed values of resultset concurrency
  if (
    rsConcurrency != ResultSet.CONCUR_READ_ONLY
    && rsConcurrency != ResultSet.CONCUR_UPDATABLE
  ) {
    throw new PSQLException(
      GT.tr("Unknown value for ResultSet concurrency"),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }
  protected val concurrency: Int = rsConcurrency

  // validation check for allowed values of resultset holdability
  if (
    rsHoldability != ResultSet.HOLD_CURSORS_OVER_COMMIT
    && rsHoldability != ResultSet.CLOSE_CURSORS_AT_COMMIT
  ) {
    throw new PSQLException(
      GT.tr("Unknown value for ResultSet holdability"),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }
  private val rsHoldabilityField: Int = rsHoldability

  // Public getters for the three modes.
  def rsType_public: Int = resultsettype
  def rsConcurrency_public: Int = concurrency
  def rsHoldability_public: Int = rsHoldabilityField

  // only for testing purposes. even single shot statements will use binary transfers
  private var forceBinaryTransfers: Boolean = DEFAULT_FORCE_BINARY_TRANSFERS
  forceBinaryTransfers |= connection.getForceBinary()

  protected val lock: ResourceLock = new ResourceLock()
  protected var batchStatements: ArrayList[Query] | Null = null
  protected var batchParameters: ArrayList[ParameterList | Null] | Null = null

  private var poolable: Boolean = false
  private var closeOnCompletionFlag: Boolean = false
  protected var fetchdirection: Int = ResultSet.FETCH_FORWARD

  // StatementResultHandler can cancel via this volatile field.
  @volatile private var cancelTimerTask: TimerTask | Null = null

  @volatile private var statementState: StatementCancelState =
    StatementCancelState.IDLE

  protected var wantsGeneratedKeysOnce: Boolean = false
  var wantsGeneratedKeysAlways: Boolean = false

  protected var warnings: PSQLWarningWrapper | Null = null

  protected var maxrows: Int = 0
  protected var fetchSize: Int = 0
  protected var timeout: Long = 0L
  protected var replaceProcessingEnabled: Boolean = true

  protected var result: ResultWrapper | Null = null
  protected var firstUnclosedResult: ResultWrapper | Null = null
  protected var generatedKeys: ResultWrapper | Null = null

  protected var mPrepareThreshold: Int = 0
  protected var maxFieldSize: Int = 0
  protected var adaptiveFetch: Boolean = false

  private var timestampUtils: TimestampUtils | Null = null

  // Init fetch size, query timeout, prepare threshold, adaptive fetch
  setFetchSize(connection.getDefaultFetchSize())
  setQueryTimeout(connection.getQueryTimeout())
  setPrepareThreshold(connection.getPrepareThreshold())
  setAdaptiveFetch(connection.getAdaptiveFetch())

  @throws[SQLException]
  override def createResultSet(
      originalQuery: Query,
      fields: Array[Field],
      tuples: JList[Tuple],
      cursor: ResultCursor
  ): ResultSet = {
    val newResult = new PgResultSet(
      originalQuery,
      this,
      fields,
      tuples,
      cursor,
      getMaxRows(),
      getMaxFieldSize(),
      getResultSetType(),
      getResultSetConcurrency(),
      getResultSetHoldability(),
      getAdaptiveFetch()
    )
    newResult.setFetchSize(getFetchSize())
    newResult.setFetchDirection(getFetchDirection())
    newResult
  }

  def getPGConnection(): BaseConnection = connection

  def getFetchingCursorName(): String | Null = null

  override def getFetchSize(): Int = fetchSize

  protected def wantsScrollableResultSet(): Boolean =
    resultsettype != ResultSet.TYPE_FORWARD_ONLY

  protected def wantsHoldableResultSet(): Boolean =
    rsHoldabilityField == ResultSet.HOLD_CURSORS_OVER_COMMIT

  /** ResultHandler implementations for updates, queries, and either-or. */
  class StatementResultHandler extends ResultHandlerBase {
    private var results: ResultWrapper | Null = null
    private var lastResult: ResultWrapper | Null = null

    def getResults(): ResultWrapper | Null = results

    private def append(newResult: ResultWrapper): Unit = {
      if (results == null) {
        lastResult = newResult
        results = newResult
      } else {
        lastResult.nn.append(newResult)
      }
    }

    override def handleResultRows(
        fromQuery: Query,
        fields: Array[Field],
        tuples: JList[Tuple],
        cursor: ResultCursor | Null
    ): Unit = {
      try {
        val rs = PgStatement.this.createResultSet(
          fromQuery,
          fields,
          tuples,
          cursor.asInstanceOf[ResultCursor]
        )
        append(new ResultWrapper(rs))
      } catch {
        case e: SQLException =>
          handleError(e)
      }
    }

    override def handleCommandStatus(
        status: String,
        updateCount: Long,
        insertOID: Long
    ): Unit = {
      append(new ResultWrapper(updateCount, insertOID))
    }

    override def handleWarning(warning: SQLWarning): Unit = {
      PgStatement.this.addWarning(warning)
    }
  }

  @throws[SQLException]
  override def executeQuery(sql: String): ResultSet = {
    val rl = lock.obtain()
    try {
      val ok = executeWithFlags(sql, 0)
      if (!ok) {
        throw new PSQLException(
          GT.tr("No results were returned by the query."),
          PSQLState.NO_DATA
        )
      }
      getSingleResultSet()
    } finally rl.close()
  }

  @throws[SQLException]
  protected def getSingleResultSet(): ResultSet = {
    checkClosed()
    val r = result.nn
    if (r.getNext() != null) {
      throw new PSQLException(
        GT.tr("Multiple ResultSets were returned by the query."),
        PSQLState.TOO_MANY_RESULTS
      )
    }
    r.getResultSet().nn
  }

  @throws[SQLException]
  override def executeUpdate(sql: String): Int = {
    val rl = lock.obtain()
    try {
      executeWithFlags(sql, QueryExecutor.QUERY_NO_RESULTS)
      checkNoResultUpdate()
      getUpdateCount()
    } finally rl.close()
  }

  @throws[SQLException]
  protected final def checkNoResultUpdate(): Unit = {
    val rl = lock.obtain()
    try {
      checkClosed()
      var iter = result
      while (iter != null) {
        if (iter.nn.getResultSet() != null) {
          throw new PSQLException(
            GT.tr("A result was returned when none was expected."),
            PSQLState.TOO_MANY_RESULTS
          )
        }
        iter = iter.nn.getNext()
      }
    } finally rl.close()
  }

  @throws[SQLException]
  override def execute(sql: String): Boolean = executeWithFlags(sql, 0)

  @throws[SQLException]
  override def executeWithFlags(sql: String, flags: Int): Boolean =
    executeCachedSql(sql, flags, NO_RETURNING_COLUMNS)

  @throws[SQLException]
  private def executeCachedSql(
      sql: String,
      flagsIn: Int,
      columnNames: Array[String] | Null
  ): Boolean = {
    val preferQueryMode = connection.getPreferQueryMode()
    val shouldUseParameterized = false
    val queryExecutor = connection.getQueryExecutor()
    val key = queryExecutor.createQueryKey(
      sql,
      replaceProcessingEnabled,
      shouldUseParameterized,
      (if (columnNames == null) Array.empty[String]
       else columnNames.nn)*
    )
    val shouldCache = preferQueryMode == PreferQueryMode.EXTENDED_CACHE_EVERYTHING
    val cachedQuery: CachedQuery =
      if (shouldCache) queryExecutor.borrowQueryByKey(key)
      else queryExecutor.createQueryByKey(key)
    if (wantsGeneratedKeysOnce) {
      val sqlCommand = cachedQuery.query.getSqlCommand()
      wantsGeneratedKeysOnce =
        sqlCommand != null && sqlCommand.nn.isReturningKeywordPresent()
    }
    var res: Boolean = false
    try {
      res = executeWithFlags(cachedQuery, flagsIn)
    } finally {
      if (shouldCache) queryExecutor.releaseQuery(cachedQuery)
    }
    res
  }

  @throws[SQLException]
  override def executeWithFlags(simpleQuery: CachedQuery, flagsIn: Int): Boolean = {
    checkClosed()
    var flags = flagsIn
    if (connection.getPreferQueryMode().compareTo(PreferQueryMode.EXTENDED) < 0) {
      flags |= QueryExecutor.QUERY_EXECUTE_AS_SIMPLE
    }
    execute(simpleQuery, null, flags)
    val rl = lock.obtain()
    try {
      checkClosed()
      val ok = result != null && result.nn.getResultSet() != null
      ok
    } finally rl.close()
  }

  @throws[SQLException]
  override def executeWithFlags(flags: Int): Boolean = {
    checkClosed()
    throw new PSQLException(
      GT.tr("Can''t use executeWithFlags(int) on a Statement."),
      PSQLState.WRONG_OBJECT_TYPE
    )
  }

  @throws[SQLException]
  private def closeUnclosedProcessedResults(): Unit = {
    val rl = lock.obtain()
    try {
      var resultWrapper = this.firstUnclosedResult
      val currentResult = this.result
      while (resultWrapper != currentResult && resultWrapper != null) {
        val rs = resultWrapper.nn.getResultSet()
        if (rs != null) {
          // closeInternally only exists on PgResultSet; call close() to be safe
          rs.nn.close()
        }
        resultWrapper = resultWrapper.nn.getNext()
      }
      firstUnclosedResult = resultWrapper
    } finally rl.close()
  }

  @throws[SQLException]
  protected def closeForNextExecution(): Unit = {
    // Every statement execution clears any previous warnings.
    clearWarnings()

    val rl = lock.obtain()
    try {
      closeUnclosedProcessedResults()

      if (this.result != null && this.result.nn.getResultSet() != null) {
        this.result.nn.getResultSet().nn.close()
      }
      result = null

      val gk = this.generatedKeys
      if (gk != null) {
        val rs = gk.nn.getResultSet()
        if (rs != null) {
          rs.nn.close()
        }
        this.generatedKeys = null
      }
    } finally rl.close()
  }

  protected def isOneShotQuery(cachedQuery: CachedQuery | Null): Boolean = {
    if (cachedQuery == null) return true
    cachedQuery.nn.increaseExecuteCount()
    (mPrepareThreshold == 0 || cachedQuery.nn.getExecuteCount() < mPrepareThreshold)
    && !getForceBinaryTransfer()
  }

  @throws[SQLException]
  protected final def execute(
      cachedQuery: CachedQuery,
      queryParameters: ParameterList | Null,
      flags: Int
  ): Unit = {
    val rl = lock.obtain()
    try {
      try {
        executeInternal(cachedQuery, queryParameters, flags)
      } catch {
        case e: SQLException =>
          val sub = cachedQuery.query.getSubqueries()
          if (sub != null || !connection.getQueryExecutor().willHealOnRetry(e)) {
            throw e
          }
          cachedQuery.query.close()
          executeInternal(cachedQuery, queryParameters, flags)
      }
    } finally rl.close()
  }

  @throws[SQLException]
  private def executeInternal(
      cachedQuery: CachedQuery,
      queryParameters: ParameterList | Null,
      flagsIn: Int
  ): Unit = {
    closeForNextExecution()

    var flags = flagsIn

    // Enable cursor-based resultset if possible.
    if (
      fetchSize > 0 && !wantsScrollableResultSet() && !connection
        .getAutoCommit() && !wantsHoldableResultSet()
    ) {
      flags |= QueryExecutor.QUERY_FORWARD_CURSOR
    }

    if (wantsGeneratedKeysOnce || wantsGeneratedKeysAlways) {
      flags |= QueryExecutor.QUERY_BOTH_ROWS_AND_STATUS
      if ((flags & QueryExecutor.QUERY_NO_RESULTS) != 0) {
        flags &= ~(QueryExecutor.QUERY_NO_RESULTS)
      }
    }

    if (isOneShotQuery(cachedQuery)) {
      flags |= QueryExecutor.QUERY_ONESHOT
    }

    if (connection.getAutoCommit()) {
      flags |= QueryExecutor.QUERY_SUPPRESS_BEGIN
    }
    if (connection.hintReadOnly()) {
      flags |= QueryExecutor.QUERY_READ_ONLY_HINT
    }

    // updateable result sets do not yet support binary updates
    if (concurrency != ResultSet.CONCUR_READ_ONLY) {
      flags |= QueryExecutor.QUERY_NO_BINARY_TRANSFER
    }

    val queryToExecute = cachedQuery.query

    if (queryToExecute.isEmpty()) {
      flags |= QueryExecutor.QUERY_SUPPRESS_BEGIN
    }

    if (
      !queryToExecute.isStatementDescribed() && forceBinaryTransfers &&
      (flags & QueryExecutor.QUERY_EXECUTE_AS_SIMPLE) == 0
    ) {
      val flags2 = flags | QueryExecutor.QUERY_DESCRIBE_ONLY
      val handler2 = new StatementResultHandler()
      connection
        .getQueryExecutor()
        .execute(queryToExecute, queryParameters, handler2, 0, 0, flags2)
      val result2 = handler2.getResults()
      if (result2 != null) {
        val prevCloseOnCompletion = closeOnCompletionFlag
        closeOnCompletionFlag = false
        result2.nn.getResultSet().nn.close()
        closeOnCompletionFlag = prevCloseOnCompletion
      }
    }

    val handler = new StatementResultHandler()
    result = null
    try {
      startTimer()
      connection
        .getQueryExecutor()
        .execute(
          queryToExecute,
          queryParameters,
          handler,
          maxrows,
          fetchSize,
          flags,
          adaptiveFetch
        )
    } finally {
      killTimerTask()
    }
    checkClosed()

    val currentResult = handler.getResults()
    result = currentResult
    firstUnclosedResult = currentResult

    if (wantsGeneratedKeysOnce || wantsGeneratedKeysAlways) {
      generatedKeys = currentResult
      result = currentResult.nn.getNext()

      if (wantsGeneratedKeysOnce) {
        wantsGeneratedKeysOnce = false
      }
    }
  }

  @throws[SQLException]
  override def setCursorName(name: String): Unit = {
    checkClosed()
    // No-op.
  }

  @volatile private var isClosedFlag: Int = 0

  @throws[SQLException]
  override def getUpdateCount(): Int = {
    val rl = lock.obtain()
    try {
      checkClosed()
      if (result == null || result.nn.getResultSet() != null) {
        return -1
      }

      val count = result.nn.getUpdateCount()
      if (count > Integer.MAX_VALUE) Statement.SUCCESS_NO_INFO else count.toInt
    } finally rl.close()
  }

  @throws[SQLException]
  override def getMoreResults(): Boolean =
    getMoreResults(Statement.CLOSE_ALL_RESULTS)

  @throws[SQLException]
  override def getMaxRows(): Int = {
    checkClosed()
    maxrows
  }

  @throws[SQLException]
  override def setMaxRows(max: Int): Unit = {
    checkClosed()
    if (max < 0) {
      throw new PSQLException(
        GT.tr(
          "Maximum number of rows must be a value greater than or equal to 0."
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    maxrows = max
  }

  @throws[SQLException]
  override def setEscapeProcessing(enable: Boolean): Unit = {
    checkClosed()
    replaceProcessingEnabled = enable
  }

  @throws[SQLException]
  override def getQueryTimeout(): Int = {
    checkClosed()
    val seconds = timeout / 1000
    if (seconds >= Integer.MAX_VALUE) Integer.MAX_VALUE else seconds.toInt
  }

  @throws[SQLException]
  override def setQueryTimeout(seconds: Int): Unit =
    setQueryTimeoutMs(seconds * 1000L)

  @throws[SQLException]
  def getQueryTimeoutMs(): Long = {
    checkClosed()
    timeout
  }

  @throws[SQLException]
  def setQueryTimeoutMs(millis: Long): Unit = {
    checkClosed()
    if (millis < 0) {
      throw new PSQLException(
        GT.tr("Query timeout must be a value greater than or equals to 0."),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    timeout = millis
  }

  def addWarning(warn: SQLWarning): Unit = {
    val warnWrap = this.warnings
    if (warnWrap == null) {
      this.warnings = new PSQLWarningWrapper(warn)
    } else {
      warnWrap.nn.addWarning(warn)
    }
  }

  @throws[SQLException]
  override def getWarnings(): SQLWarning | Null = {
    checkClosed()
    val warnWrap = this.warnings
    if (warnWrap != null) warnWrap.nn.getFirstWarning() else null
  }

  @throws[SQLException]
  override def getMaxFieldSize(): Int = maxFieldSize

  @throws[SQLException]
  override def setMaxFieldSize(max: Int): Unit = {
    checkClosed()
    if (max < 0) {
      throw new PSQLException(
        GT.tr(
          "The maximum field size must be a value greater than or equal to 0."
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    maxFieldSize = max
  }

  @throws[SQLException]
  override def clearWarnings(): Unit = {
    warnings = null
  }

  @throws[SQLException]
  override def getResultSet(): ResultSet = {
    val rl = lock.obtain()
    try {
      checkClosed()
      if (result == null) null.asInstanceOf[ResultSet]
      else result.nn.getResultSet().asInstanceOf[ResultSet]
    } finally rl.close()
  }

  @throws[SQLException]
  override final def close(): Unit = {
    // closing an already closed Statement is a no-op.
    this.synchronized {
      if (isClosedFlag == 1) return
      isClosedFlag = 1
    }

    cancel()
    closeForNextExecution()
    closeImpl()
  }

  @throws[SQLException]
  protected def closeImpl(): Unit = {}

  @throws[SQLException]
  override def getLastOID(): Long = {
    val rl = lock.obtain()
    try {
      checkClosed()
      if (result == null) 0L
      else result.nn.getInsertOID()
    } finally rl.close()
  }

  @throws[SQLException]
  override def setPrepareThreshold(newThreshold: Int): Unit = {
    checkClosed()
    var t = newThreshold
    if (t < 0) {
      forceBinaryTransfers = true
      t = 1
    }
    this.mPrepareThreshold = t
  }

  override def getPrepareThreshold(): Int = mPrepareThreshold

  @throws[SQLException]
  override def setUseServerPrepare(flag: Boolean): Unit =
    setPrepareThreshold(if (flag) 1 else 0)

  override def isUseServerPrepare(): Boolean = false

  @throws[SQLException]
  protected def checkClosed(): Unit = {
    if (isClosed()) {
      throw new PSQLException(
        GT.tr("This statement has been closed."),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }
  }

  // ** JDBC 2 Extensions **

  @throws[SQLException]
  override def addBatch(sql: String): Unit = {
    checkClosed()

    var bs = this.batchStatements
    if (bs == null) {
      bs = new ArrayList[Query]()
      this.batchStatements = bs
    }
    var bp = this.batchParameters
    if (bp == null) {
      bp = new ArrayList[ParameterList | Null]()
      this.batchParameters = bp
    }

    val shouldUseParameterized = false
    val cachedQuery =
      connection.createQuery(sql, replaceProcessingEnabled, shouldUseParameterized)
    bs.nn.add(cachedQuery.query)
    bp.nn.add(null)
  }

  @throws[SQLException]
  override def clearBatch(): Unit = {
    if (batchStatements != null) {
      batchStatements.nn.clear()
    }
    if (batchParameters != null) {
      batchParameters.nn.clear()
    }
  }

  protected def createBatchHandler(
      queries: Array[Query],
      parameterLists: Array[ParameterList | Null]
  ): BatchResultHandler =
    new BatchResultHandler(
      this,
      queries,
      parameterLists,
      wantsGeneratedKeysAlways
    )

  @throws[SQLException]
  private def internalExecuteBatch(): BatchResultHandler = {
    transformQueriesAndParameters()
    val bs = this.batchStatements.nn
    val bp = this.batchParameters.nn
    val queries: Array[Query] = bs.toArray(new Array[Query](0))
    val parameterLists: Array[ParameterList | Null] =
      bp.toArray(new Array[ParameterList | Null](0))
    bs.clear()
    bp.clear()

    var flags: Int = 0

    if (wantsGeneratedKeysAlways) {
      flags =
        QueryExecutor.QUERY_BOTH_ROWS_AND_STATUS | QueryExecutor.QUERY_NO_BINARY_TRANSFER
    } else {
      flags = QueryExecutor.QUERY_NO_RESULTS
    }

    val preferQueryMode = connection.getPreferQueryMode()
    if (
      preferQueryMode == PreferQueryMode.SIMPLE
      || (preferQueryMode == PreferQueryMode.EXTENDED_FOR_PREPARED
        && parameterLists(0) == null)
    ) {
      flags |= QueryExecutor.QUERY_EXECUTE_AS_SIMPLE
    }

    if (isOneShotQuery(null)) {
      flags |= QueryExecutor.QUERY_ONESHOT
    } else {
      flags |= QueryExecutor.QUERY_FORCE_DESCRIBE_PORTAL
    }

    if (connection.getAutoCommit()) {
      flags |= QueryExecutor.QUERY_SUPPRESS_BEGIN
    }
    if (connection.hintReadOnly()) {
      flags |= QueryExecutor.QUERY_READ_ONLY_HINT
    }

    val handler: BatchResultHandler = createBatchHandler(queries, parameterLists)

    val rl1 = lock.obtain()
    try {
      result = null
    } finally rl1.close()

    try {
      startTimer()
      connection
        .getQueryExecutor()
        .execute(
          queries,
          parameterLists,
          handler,
          maxrows,
          fetchSize,
          flags,
          adaptiveFetch
        )
    } finally {
      killTimerTask()
      val rl2 = lock.obtain()
      try {
        checkClosed()
        if (wantsGeneratedKeysAlways) {
          generatedKeys = new ResultWrapper(handler.getGeneratedKeys())
        }
      } finally rl2.close()
    }
    handler
  }

  @throws[SQLException]
  override def executeBatch(): Array[Int] = {
    checkClosed()
    closeForNextExecution()

    val bs = batchStatements
    val bp = batchParameters
    if (bs == null || bs.nn.isEmpty() || bp == null) {
      return new Array[Int](0)
    }

    internalExecuteBatch().getUpdateCount()
  }

  @throws[SQLException]
  override def cancel(): Unit = {
    if (statementState == StatementCancelState.IDLE) return
    // Try to atomically transition IN_QUERY -> CANCELING
    val transitioned = this.synchronized {
      if (statementState == StatementCancelState.IN_QUERY) {
        statementState = StatementCancelState.CANCELING
        true
      } else false
    }
    if (!transitioned) return
    val connLock = connection.obtainLock()
    try {
      try {
        connection.cancelQuery()
      } finally {
        this.synchronized {
          statementState = StatementCancelState.CANCELLED
        }
        connection.connectionLockCondition().signalAll()
      }
    } finally connLock.close()
  }

  @throws[SQLException]
  override def getConnection(): Connection = connection

  override def getFetchDirection(): Int = fetchdirection

  override def getResultSetConcurrency(): Int = concurrency

  override def getResultSetType(): Int = resultsettype

  @throws[SQLException]
  override def setFetchDirection(direction: Int): Unit = {
    direction match {
      case ResultSet.FETCH_FORWARD | ResultSet.FETCH_REVERSE |
          ResultSet.FETCH_UNKNOWN =>
        fetchdirection = direction
      case _ =>
        throw new PSQLException(
          GT.tr(
            "Invalid fetch direction constant: {0}.",
            Integer.valueOf(direction)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    }
  }

  @throws[SQLException]
  override def setFetchSize(rows: Int): Unit = {
    checkClosed()
    if (rows < 0) {
      throw new PSQLException(
        GT.tr("Fetch size must be a value greater than or equal to 0."),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    fetchSize = rows
  }

  private def startTimer(): Unit = {
    cleanupTimer()
    this.synchronized {
      statementState = StatementCancelState.IN_QUERY
    }

    if (timeout == 0) return

    val cancelTask: TimerTask = new StatementCancelTimerTask(this)
    this.synchronized {
      cancelTimerTask = cancelTask
    }
    connection.addTimerTask(cancelTask, timeout)
  }

  def cancelIfStillNeeded(timerTask: TimerTask): Unit = {
    try {
      val cleared = this.synchronized {
        if (cancelTimerTask eq timerTask) {
          cancelTimerTask = null
          true
        } else false
      }
      if (!cleared) return
      cancel()
    } catch {
      case _: SQLException => // We can't do much if the cancel fails.
    }
  }

  private def cleanupTimer(): Boolean = {
    val timerTask = this.synchronized {
      val t = cancelTimerTask
      if (t == null) return timeout == 0
      cancelTimerTask = null
      t
    }
    timerTask.cancel()
    connection.purgeTimerTasks()
    true
  }

  private def killTimerTask(): Unit = {
    val timerTaskIsClear = cleanupTimer()
    val transitioned = this.synchronized {
      if (
        timerTaskIsClear && statementState == StatementCancelState.IN_QUERY
      ) {
        statementState = StatementCancelState.IDLE
        true
      } else false
    }
    if (transitioned) return

    // Being here means someone managed to call .cancel(). Wait till state becomes CANCELLED.
    var interrupted = false
    val connLock = connection.obtainLock()
    try {
      var done = false
      while (!done) {
        val becameIdle = this.synchronized {
          if (statementState == StatementCancelState.CANCELLED) {
            statementState = StatementCancelState.IDLE
            true
          } else false
        }
        if (becameIdle) {
          done = true
        } else {
          try {
            connection
              .connectionLockCondition()
              .await(10, TimeUnit.MILLISECONDS)
          } catch {
            case _: InterruptedException => interrupted = true
          }
        }
      }
    } finally connLock.close()
    if (interrupted) {
      Thread.currentThread().interrupt()
    }
  }

  protected def getForceBinaryTransfer(): Boolean = forceBinaryTransfers

  @throws[SQLException]
  override def getLargeUpdateCount(): Long = {
    val rl = lock.obtain()
    try {
      checkClosed()
      if (result == null || result.nn.getResultSet() != null) -1L
      else result.nn.getUpdateCount()
    } finally rl.close()
  }

  @throws[SQLException]
  override def setLargeMaxRows(max: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setLargeMaxRows")

  @throws[SQLException]
  override def getLargeMaxRows(): Long =
    throw Driver.notImplemented(this.getClass(), "getLargeMaxRows")

  @throws[SQLException]
  override def executeLargeBatch(): Array[Long] = {
    checkClosed()
    closeForNextExecution()

    val bs = batchStatements
    val bp = batchParameters
    if (bs == null || bs.nn.isEmpty() || bp == null) {
      return new Array[Long](0)
    }

    internalExecuteBatch().getLargeUpdateCount()
  }

  @throws[SQLException]
  override def executeLargeUpdate(sql: String): Long = {
    val rl = lock.obtain()
    try {
      executeWithFlags(sql, QueryExecutor.QUERY_NO_RESULTS)
      checkNoResultUpdate()
      getLargeUpdateCount()
    } finally rl.close()
  }

  @throws[SQLException]
  override def executeLargeUpdate(sql: String, autoGeneratedKeys: Int): Long = {
    if (autoGeneratedKeys == Statement.NO_GENERATED_KEYS)
      return executeLargeUpdate(sql)
    if (autoGeneratedKeys == Statement.RETURN_GENERATED_KEYS)
      return executeLargeUpdate(sql, null.asInstanceOf[Array[String]])
    throw new PSQLException(
      GT.tr(
        "Invalid value for autoGeneratedKeys {0}",
        Integer.valueOf(autoGeneratedKeys)
      ),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }

  @throws[SQLException]
  override def executeLargeUpdate(sql: String, columnIndexes: Array[Int]): Long = {
    if (columnIndexes == null || columnIndexes.nn.length == 0) {
      return executeLargeUpdate(sql)
    }
    throw new PSQLException(
      GT.tr("Returning autogenerated keys by column index is not supported."),
      PSQLState.NOT_IMPLEMENTED
    )
  }

  @throws[SQLException]
  override def executeLargeUpdate(
      sql: String,
      columnNames: Array[String]
  ): Long = {
    val rl = lock.obtain()
    try {
      if (columnNames != null && columnNames.nn.length == 0) {
        return executeLargeUpdate(sql)
      }
      wantsGeneratedKeysOnce = true
      executeCachedSql(sql, 0, columnNames)
      getLargeUpdateCount()
    } finally rl.close()
  }

  @throws[SQLException]
  override def isClosed(): Boolean = isClosedFlag == 1

  @throws[SQLException]
  override def setPoolable(poolable: Boolean): Unit = {
    checkClosed()
    this.poolable = poolable
  }

  @throws[SQLException]
  override def isPoolable(): Boolean = {
    checkClosed()
    poolable
  }

  @throws[SQLException]
  override def isWrapperFor(iface: Class[?]): Boolean =
    iface.isAssignableFrom(getClass())

  @throws[SQLException]
  override def unwrap[T](iface: Class[T]): T = {
    if (iface.isAssignableFrom(getClass())) {
      return iface.cast(this).asInstanceOf[T]
    }
    throw new SQLException("Cannot unwrap to " + iface.getName())
  }

  @throws[SQLException]
  override def closeOnCompletion(): Unit = {
    closeOnCompletionFlag = true
  }

  @throws[SQLException]
  override def isCloseOnCompletion(): Boolean = closeOnCompletionFlag

  @throws[SQLException]
  protected[jdbc] def checkCompletion(): Unit = {
    if (!closeOnCompletionFlag) return

    val rl = lock.obtain()
    try {
      var resultWalk = firstUnclosedResult
      while (resultWalk != null) {
        val resultSet = resultWalk.nn.getResultSet()
        if (resultSet != null && !resultSet.nn.isClosed()) {
          return
        }
        resultWalk = resultWalk.nn.getNext()
      }
    } finally rl.close()

    // prevent all ResultSet.close arising from Statement.close to loop here
    closeOnCompletionFlag = false
    try close()
    finally closeOnCompletionFlag = true
  }

  @throws[SQLException]
  override def getMoreResults(current: Int): Boolean = {
    val rl = lock.obtain()
    try {
      checkClosed()
      if (
        current == Statement.CLOSE_CURRENT_RESULT && result != null
        && result.nn.getResultSet() != null
      ) {
        result.nn.getResultSet().nn.close()
      }

      if (result != null) {
        result = result.nn.getNext()
      }

      if (current == Statement.CLOSE_ALL_RESULTS) {
        closeUnclosedProcessedResults()
      }

      result != null && result.nn.getResultSet() != null
    } finally rl.close()
  }

  @throws[SQLException]
  override def getGeneratedKeys(): ResultSet = {
    val rl = lock.obtain()
    try {
      checkClosed()
      if (generatedKeys == null || generatedKeys.nn.getResultSet() == null) {
        return createDriverResultSet(new Array[Field](0), new ArrayList[Tuple]())
      }
      generatedKeys.nn.getResultSet().nn
    } finally rl.close()
  }

  @throws[SQLException]
  override def executeUpdate(sql: String, autoGeneratedKeys: Int): Int = {
    if (autoGeneratedKeys == Statement.NO_GENERATED_KEYS) return executeUpdate(sql)
    if (autoGeneratedKeys == Statement.RETURN_GENERATED_KEYS)
      return executeUpdate(sql, null.asInstanceOf[Array[String]])
    throw new PSQLException(
      GT.tr(
        "Invalid value for autoGeneratedKeys {0}",
        Integer.valueOf(autoGeneratedKeys)
      ),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }

  @throws[SQLException]
  override def executeUpdate(sql: String, columnIndexes: Array[Int]): Int = {
    if (columnIndexes == null || columnIndexes.nn.length == 0) {
      return executeUpdate(sql)
    }
    throw new PSQLException(
      GT.tr("Returning autogenerated keys by column index is not supported."),
      PSQLState.NOT_IMPLEMENTED
    )
  }

  @throws[SQLException]
  override def executeUpdate(sql: String, columnNames: Array[String]): Int = {
    val rl = lock.obtain()
    try {
      if (columnNames != null && columnNames.nn.length == 0) {
        return executeUpdate(sql)
      }
      wantsGeneratedKeysOnce = true
      executeCachedSql(sql, 0, columnNames)
      getUpdateCount()
    } finally rl.close()
  }

  @throws[SQLException]
  override def execute(sql: String, autoGeneratedKeys: Int): Boolean = {
    if (autoGeneratedKeys == Statement.NO_GENERATED_KEYS) return execute(sql)
    if (autoGeneratedKeys == Statement.RETURN_GENERATED_KEYS)
      return execute(sql, null.asInstanceOf[Array[String]])
    throw new PSQLException(
      GT.tr(
        "Invalid value for autoGeneratedKeys {0}",
        Integer.valueOf(autoGeneratedKeys)
      ),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }

  @throws[SQLException]
  override def execute(sql: String, columnIndexes: Array[Int]): Boolean = {
    if (columnIndexes != null && columnIndexes.nn.length == 0) return execute(sql)
    throw new PSQLException(
      GT.tr("Returning autogenerated keys by column index is not supported."),
      PSQLState.NOT_IMPLEMENTED
    )
  }

  @throws[SQLException]
  override def execute(sql: String, columnNames: Array[String]): Boolean = {
    val rl = lock.obtain()
    try {
      if (columnNames != null && columnNames.nn.length == 0) return execute(sql)
      wantsGeneratedKeysOnce = true
      executeCachedSql(sql, 0, columnNames)
    } finally rl.close()
  }

  @throws[SQLException]
  override def getResultSetHoldability(): Int = rsHoldabilityField

  @throws[SQLException]
  override def createDriverResultSet(
      fields: Array[Field],
      tuples: JList[Tuple]
  ): ResultSet =
    createResultSet(null.asInstanceOf[Query], fields, tuples, null.asInstanceOf[ResultCursor])

  @throws[SQLException]
  protected def transformQueriesAndParameters(): Unit = {}

  override def setAdaptiveFetch(adaptiveFetch: Boolean): Unit = {
    this.adaptiveFetch = adaptiveFetch
  }

  override def getAdaptiveFetch(): Boolean = adaptiveFetch

  protected def getTimestampUtils(): TimestampUtils = {
    if (timestampUtils == null) {
      timestampUtils = new TimestampUtils()
    }
    timestampUtils.nn
  }
}

object PgStatement {
  private val NO_RETURNING_COLUMNS: Array[String] = Array.empty

  /** Default state for use or not binary transfers. Can use only for testing
    * purposes
    */
  private val DEFAULT_FORCE_BINARY_TRANSFERS: Boolean =
    java.lang.Boolean.getBoolean("org.postgresql.forceBinary")
}
