/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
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
import org.postgresql.util.internal.Nullness

import java.sql.{Connection, ResultSet, SQLException, SQLWarning, Statement}
import java.util.{ArrayList, TimeZone, TimerTask}
import java.util.{List => JList}
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.{AtomicInteger, AtomicReference}

// Java: the constructor is package-private.
class PgStatement private[jdbc] (
    // The connection who created us
    // Java: protected final PgConnection connection
    protected[jdbc] val connection: PgConnection,
    rsType: Int,
    rsConcurrency: Int,
    rsHoldability: Int
) extends BaseStatement {
  import PgStatement._

  // only for testing purposes. even single shot statements will use binary transfers
  private var forceBinaryTransfers: Boolean = DEFAULT_FORCE_BINARY_TRANSFERS

  protected[jdbc] val lock: ResourceLock = new ResourceLock()
  protected[jdbc] var batchStatements: ArrayList[Query] | Null = null
  protected[jdbc] var batchParameters: ArrayList[ParameterList | Null] | Null = null
  protected[jdbc] val resultsettype: Int = rsType // the resultset type to return (ResultSet.TYPE_xxx)
  protected[jdbc] val concurrency: Int = rsConcurrency // is it updateable or not? (ResultSet.CONCUR_xxx)
  // Scala: renamed from Java 'rsHoldability', which here is the constructor parameter of the same
  // name (a Scala class parameter and a field cannot share a name).
  private val rsHoldabilityField: Int = rsHoldability
  private var poolable: Boolean = false
  // Scala: renamed from Java 'closeOnCompletion', which clashes with the closeOnCompletion() method
  // (Scala fields and methods share one namespace).
  private var closeOnCompletionFlag: Boolean = false
  protected[jdbc] var fetchdirection: Int = ResultSet.FETCH_FORWARD
  // fetch direction hint (currently ignored)

  /** Protects current statement from cancelTask starting, waiting for a bit, and waking up exactly
    * on subsequent query execution. The idea is to atomically compare and swap the reference to the
    * task, so the task can detect that statement executes different query than the one the
    * cancelTask was created. Note: the field must be set/get/compareAndSet via
    * {@link #CANCEL_TIMER_UPDATER} as per {@link AtomicReferenceFieldUpdater} javadoc.
    */
  // Scala Native: an AtomicReference field instead of an AtomicReferenceFieldUpdater, which javalib had not
  // before 0.5.13; the get/set/compareAndSet semantics are the same.
  private val cancelTimerTask: AtomicReference[TimerTask | Null] =
    new AtomicReference[TimerTask | Null](null)

  /** Protects statement from out-of-order cancels. It protects from both
    * {@link #setQueryTimeout(int)} and {@link #cancel()} induced ones.
    *
    * {@link #execute(String)} and friends change the field to
    * {@link StatementCancelState#IN_QUERY} during execute. {@link #cancel()}
    * ignores cancel request if state is {@link StatementCancelState#IDLE}.
    * In case {@link #execute(String)} observes non-{@link StatementCancelState#IDLE} state as it
    * completes the query, it waits till {@link StatementCancelState#CANCELLED}. Note: the field must be
    * set/get/compareAndSet via {@link #STATE_UPDATER} as per {@link AtomicIntegerFieldUpdater}
    * javadoc.
    */
  // Scala Native: AtomicReference instead of AtomicReferenceFieldUpdater (see cancelTimerTask).
  private val statementState: AtomicReference[StatementCancelState] =
    new AtomicReference[StatementCancelState](StatementCancelState.IDLE)

  /** Does the caller of execute/executeUpdate want generated keys for this execution? This is set by
    * Statement methods that have generated keys arguments and cleared after execution is complete.
    */
  protected[jdbc] var wantsGeneratedKeysOnce: Boolean = false

  /** Was this PreparedStatement created to return generated keys for every execution? This is set at
    * creation time and never cleared by execution.
    */
  var wantsGeneratedKeysAlways: Boolean = false

  /** The warnings chain. */
  @volatile protected[jdbc] var warnings: PSQLWarningWrapper | Null = null

  /** Maximum number of rows to return, 0 = unlimited. */
  protected[jdbc] var maxrows: Int = 0

  /** Number of rows to get in a batch. */
  protected[jdbc] var fetchSize: Int = 0

  /** Timeout (in milliseconds) for a query. */
  protected[jdbc] var timeout: Long = 0L

  protected[jdbc] var replaceProcessingEnabled: Boolean = true

  /** The current results. */
  protected[jdbc] var result: ResultWrapper | Null = null

  /** The first unclosed result. */
  protected[jdbc] var firstUnclosedResult: ResultWrapper | Null = null

  /** Results returned by a statement that wants generated keys. */
  protected[jdbc] var generatedKeys: ResultWrapper | Null = null

  protected[jdbc] var mPrepareThreshold: Int = 0 // Reuse threshold to enable use of PREPARE

  protected[jdbc] var maxFieldSize: Int = 0

  protected[jdbc] var adaptiveFetch: Boolean = false

  private var timestampUtils: TimestampUtils | Null = null // our own Object because it's not thread safe

  // Scala Native: AtomicInteger instead of AtomicIntegerFieldUpdater (see cancelTimerTask). Declared
  // before the constructor body because checkClosed() (called from setFetchSize) reads it.
  private val isClosedFlag: AtomicInteger = new AtomicInteger(0)

  // Constructor body
  forceBinaryTransfers |= connection.getForceBinary()
  // validation check for allowed values of resultset type
  if (
    rsType != ResultSet.TYPE_FORWARD_ONLY && rsType != ResultSet.TYPE_SCROLL_INSENSITIVE && rsType != ResultSet.TYPE_SCROLL_SENSITIVE
  ) {
    throw new PSQLException(
      GT.tr("Unknown value for ResultSet type"),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }
  // validation check for allowed values of resultset concurrency
  if (rsConcurrency != ResultSet.CONCUR_READ_ONLY && rsConcurrency != ResultSet.CONCUR_UPDATABLE) {
    throw new PSQLException(
      GT.tr("Unknown value for ResultSet concurrency"),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }
  setFetchSize(connection.getDefaultFetchSize())
  setQueryTimeout(connection.getQueryTimeout())
  setPrepareThreshold(connection.getPrepareThreshold())
  setAdaptiveFetch(connection.getAdaptiveFetch())
  // validation check for allowed values of resultset holdability
  if (
    rsHoldability != ResultSet.HOLD_CURSORS_OVER_COMMIT && rsHoldability != ResultSet.CLOSE_CURSORS_AT_COMMIT
  ) {
    throw new PSQLException(
      GT.tr("Unknown value for ResultSet holdability"),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }

  @throws[SQLException]
  override def createResultSet(
      originalQuery: Query | Null,
      fields: Array[Field],
      tuples: JList[Tuple],
      cursor: ResultCursor | Null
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

  protected[jdbc] def wantsScrollableResultSet(): Boolean =
    resultsettype != ResultSet.TYPE_FORWARD_ONLY

  protected[jdbc] def wantsHoldableResultSet(): Boolean =
    // FIXME: false if not supported
    rsHoldabilityField == ResultSet.HOLD_CURSORS_OVER_COMMIT

  /** ResultHandler implementations for updates, queries, and either-or. */
  class StatementResultHandler extends ResultHandlerBase {
    private var results: ResultWrapper | Null = null
    private var lastResult: ResultWrapper | Null = null

    private[jdbc] def getResults(): ResultWrapper | Null = results

    private def append(newResult: ResultWrapper): Unit = {
      if (results == null) {
        lastResult = newResult
        results = newResult
      } else {
        Nullness.castNonNull(lastResult).append(newResult)
      }
    }

    override def handleResultRows(
        fromQuery: Query,
        fields: Array[Field],
        tuples: JList[Tuple],
        cursor: ResultCursor | Null
    ): Unit = {
      try {
        val rs = PgStatement.this.createResultSet(fromQuery, fields, tuples, cursor)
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
  protected[jdbc] def getSingleResultSet(): ResultSet = {
    checkClosed()
    val result = Nullness.castNonNull(this.result)
    if (result.getNext() != null) {
      throw new PSQLException(
        GT.tr("Multiple ResultSets were returned by the query."),
        PSQLState.TOO_MANY_RESULTS
      )
    }

    Nullness.castNonNull(result.getResultSet(), "result.getResultSet()")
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
  protected[jdbc] final def checkNoResultUpdate(): Unit = {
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
    // Simple statements should not replace ?, ? with $1, $2
    val shouldUseParameterized = false
    val queryExecutor = connection.getQueryExecutor()
    // A null array is passed through as a null varargs sequence, as Java does.
    val key = queryExecutor.createQueryKey(
      sql,
      replaceProcessingEnabled,
      shouldUseParameterized,
      columnNames.asInstanceOf[Array[String]]*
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

  /*
  If there are multiple result sets we close any that have been processed and left open
  by the client.
   */
  @throws[SQLException]
  private def closeUnclosedProcessedResults(): Unit = {
    val rl = lock.obtain()
    try {
      var resultWrapper = this.firstUnclosedResult
      val currentResult = this.result
      while ((resultWrapper ne currentResult) && resultWrapper != null) {
        val rs = resultWrapper.nn.getResultSet().asInstanceOf[PgResultSet | Null]
        if (rs != null) {
          rs.closeInternally()
        }
        resultWrapper = resultWrapper.nn.getNext()
      }
      firstUnclosedResult = resultWrapper
    } finally rl.close()
  }

  @throws[SQLException]
  protected[jdbc] def closeForNextExecution(): Unit = {
    // Every statement execution clears any previous warnings.
    clearWarnings()

    // Close any existing resultsets associated with this statement.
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

  /** Returns true if query is unlikely to be reused.
    *
    * @param cachedQuery to check (null if current query)
    * @return true if query is unlikely to be reused
    */
  protected[jdbc] def isOneShotQuery(cachedQuery: CachedQuery | Null): Boolean = {
    if (cachedQuery == null) {
      true
    } else {
      cachedQuery.increaseExecuteCount()
      (mPrepareThreshold == 0 || cachedQuery.getExecuteCount() < mPrepareThreshold) &&
      !getForceBinaryTransfer()
    }
  }

  @throws[SQLException]
  protected[jdbc] final def execute(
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
          // Don't retry composite queries as it might get partially executed
          if (
            cachedQuery.query.getSubqueries() != null
            || !connection.getQueryExecutor().willHealOnRetry(e)
          ) {
            throw e
          }
          cachedQuery.query.close()
          // Execute the query one more time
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

      // If the no results flag is set (from executeUpdate)
      // clear it so we get the generated keys results.
      //
      if ((flags & QueryExecutor.QUERY_NO_RESULTS) != 0) {
        flags &= ~(QueryExecutor.QUERY_NO_RESULTS)
      }
    }

    // Only use named statements after we hit the threshold. Note that only
    // named statements can be transferred in binary format.
    // isOneShotQuery will check to see if we have hit the prepareThreshold count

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
      // Simple 'Q' execution does not need to know parameter types
      // When binaryTransfer is forced, then we need to know resulting parameter and column types,
      // thus sending a describe request.
      val flags2 = flags | QueryExecutor.QUERY_DESCRIBE_ONLY
      val handler2 = new StatementResultHandler()
      connection
        .getQueryExecutor()
        .execute(queryToExecute, queryParameters, handler2, 0, 0, flags2)
      // We should not create temporary ResultSet when processing "describe row" command;
      // however, it is the way PgPreparedStatement#getMetaData() works now
      val result2 = handler2.getResults()
      if (result2 != null) {
        // Note: if the user requested "statement.closeOnCompletion()" then we should not
        // let the driver's internal resultset to close the user statement
        // At best we should stop creating the intermediate ResultSet objects
        val prevCloseOnCompletion = closeOnCompletionFlag
        closeOnCompletionFlag = false
        Nullness.castNonNull(result2.getResultSet(), "result2.getResultSet()").close()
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
      result = Nullness.castNonNull(currentResult, "handler.getResults()").getNext()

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

  /** The queryTimeout limit is the number of milliseconds the driver will wait for a Statement to
    * execute. If the limit is exceeded, a SQLException is thrown.
    *
    * @return the current query timeout limit in milliseconds; 0 = unlimited
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  def getQueryTimeoutMs(): Long = {
    checkClosed()
    timeout
  }

  /** Sets the queryTimeout limit.
    *
    * @param millis - the new query timeout limit in milliseconds
    * @throws SQLException if a database access error occurs
    */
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

  /** Either initializes new warning wrapper, or adds warning onto the chain.
    *
    * <p>Although warnings are expected to be added sequentially, the warnings chain may be cleared
    * concurrently at any time via {@link #clearWarnings()}, therefore it is possible that a warning
    * added via this method is placed onto the end of the previous warning chain</p>
    *
    * @param warn warning to add
    */
  def addWarning(warn: SQLWarning): Unit = {
    // copy reference to avoid NPE from concurrent modification of this.warnings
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
    // copy reference to avoid NPE from concurrent modification of this.warnings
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

  /** Clears the warning chain.
    *
    * <p>Note that while it is safe to clear warnings while the query is executing, warnings that are
    * added between calls to {@link #getWarnings()} and #clearWarnings() may be missed.
    * Therefore you should hold a reference to the tail of the previous warning chain
    * and verify if its {@link SQLWarning#getNextWarning()} value is holds any new value.</p>
    */
  @throws[SQLException]
  override def clearWarnings(): Unit = {
    warnings = null
  }

  @throws[SQLException]
  override def getResultSet(): ResultSet | Null = {
    val rl = lock.obtain()
    try {
      checkClosed()

      if (result == null) {
        null
      } else {
        result.nn.getResultSet()
      }
    } finally rl.close()
  }

  /** <B>Note:</B> even though {@code Statement} is automatically closed when it is garbage
    * collected, it is better to close it explicitly to lower resource consumption.
    *
    * {@inheritDoc}
    */
  @throws[SQLException]
  override final def close(): Unit = {
    // closing an already closed Statement is a no-op.
    if (isClosedFlag.compareAndSet(0, 1)) {
      cancel()

      closeForNextExecution()

      closeImpl()
    }
  }

  /** This is guaranteed to be called exactly once even in case of concurrent {@link #close()} calls.
    * @throws SQLException in case of error
    */
  @throws[SQLException]
  protected[jdbc] def closeImpl(): Unit = {}

  /*
   *
   * The following methods are postgres extensions and are defined in the interface BaseStatement
   *
   */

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
  protected[jdbc] def checkClosed(): Unit = {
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

    // Simple statements should not replace ?, ? with $1, $2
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

  protected[jdbc] def createBatchHandler(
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
    // Construct query/parameter arrays.
    transformQueriesAndParameters()
    val bs = Nullness.castNonNull(this.batchStatements)
    val bp = Nullness.castNonNull(this.batchParameters)
    // Empty arrays should be passed to toArray
    // see http://shipilev.net/blog/2016/arrays-wisdom-ancients/
    val queries: Array[Query] = bs.toArray(new Array[Query](0))
    val parameterLists: Array[ParameterList | Null] =
      bp.toArray(new Array[ParameterList | Null](0))
    bs.clear()
    bp.clear()

    var flags: Int = 0

    if (wantsGeneratedKeysAlways) {
      /*
       * This batch will return generated keys, tell the executor to expect result rows. We also
       * force a Describe later so we know the size of the results to expect.
       *
       * If the parameter type(s) change between batch entries and the default binary-mode changes
       * we might get mixed binary and text in a single result set column, which we cannot handle.
       * To prevent this, disable binary transfer mode in batches that return generated keys. See
       * GitHub issue #267
       */
      flags =
        QueryExecutor.QUERY_BOTH_ROWS_AND_STATUS | QueryExecutor.QUERY_NO_BINARY_TRANSFER
    } else {
      // If a batch hasn't specified that it wants generated keys, using the appropriate
      // Connection.createStatement(...) interfaces, disallow any result set.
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
      /*
       * It's also necessary to force a Describe on the first execution of the new statement, even
       * though we already described it, to work around bug #267.
       */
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
      // There might be some rows generated even in case of failures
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
    if (statementState.get() == StatementCancelState.IDLE) {
      ()
    } else if (
      !statementState.compareAndSet(
        StatementCancelState.IN_QUERY,
        StatementCancelState.CANCELING
      )
    ) {
      // Not in query, there's nothing to cancel
      ()
    } else {
      // Use connection lock to avoid spinning in killTimerTask
      val connectionLock = connection.obtainLock()
      try {
        try {
          connection.cancelQuery()
        } finally {
          statementState.set(StatementCancelState.CANCELLED)
          connection.lockCondition().signalAll() // wake-up killTimerTask
        }
      } finally connectionLock.close()
    }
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
    /*
     * there shouldn't be any previous timer active, but better safe than sorry.
     */
    cleanupTimer()

    statementState.set(StatementCancelState.IN_QUERY)

    if (timeout != 0) {
      val cancelTask: TimerTask = new StatementCancelTimerTask(this)

      cancelTimerTask.set(cancelTask)
      connection.addTimerTask(cancelTask, timeout)
    }
  }

  private[jdbc] def cancelIfStillNeeded(timerTask: TimerTask): Unit = {
    try {
      if (!cancelTimerTask.compareAndSet(timerTask, null)) {
        // Nothing to do here, statement has already finished and cleared
        // cancelTimerTask reference
        ()
      } else {
        cancel()
      }
    } catch {
      case _: SQLException =>
      // We can't do much if the cancel fails
    }
  }

  /** Clears {@link #cancelTimerTask} if any. Returns true if and only if "cancel" timer task would
    * never invoke {@link #cancel()}.
    */
  private def cleanupTimer(): Boolean = {
    val timerTask = cancelTimerTask.get()
    if (timerTask == null) {
      // If timeout is zero, then timer task did not exist, so we safely report "all clear"
      timeout == 0
    } else if (!cancelTimerTask.compareAndSet(timerTask, null)) {
      // Failed to update reference -> timer has just fired, so we must wait for the query state to
      // become "cancelling".
      false
    } else {
      timerTask.cancel()
      connection.purgeTimerTasks()
      // All clear
      true
    }
  }

  private def killTimerTask(): Unit = {
    val timerTaskIsClear = cleanupTimer()
    // The order is important here: in case we need to wait for the cancel task, the state must be
    // kept StatementCancelState.IN_QUERY, so cancelTask would be able to cancel the query.
    // It is believed that this case is very rare, so "additional cancel and wait below" would not
    // harm it.
    if (
      timerTaskIsClear && statementState.compareAndSet(
        StatementCancelState.IN_QUERY,
        StatementCancelState.IDLE
      )
    ) {
      ()
    } else {
      // Being here means someone managed to call .cancel() and our connection did not receive
      // "timeout error"
      // We wait till state becomes "cancelled"
      var interrupted = false
      val connectionLock = connection.obtainLock()
      try {
        // state check is performed with connection lock so it detects "cancelled" state faster
        // In other words, it prevents unnecessary ".wait()" call
        while (
          !statementState.compareAndSet(
            StatementCancelState.CANCELLED,
            StatementCancelState.IDLE
          )
        ) {
          try {
            // Note: wait timeout here is irrelevant since connection.obtainLock() would block until
            // .cancel finishes
            connection.lockCondition().await(10, TimeUnit.MILLISECONDS)
          } catch {
            case _: InterruptedException => // NOSONAR
              // Either re-interrupt this method or rethrow the "InterruptedException"
              interrupted = true
          }
        }
      } finally connectionLock.close()
      if (interrupted) {
        Thread.currentThread().interrupt()
      }
    }
  }

  protected[jdbc] def getForceBinaryTransfer(): Boolean = forceBinaryTransfers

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
      return executeLargeUpdate(sql, (null: Array[String] | Null))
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
      columnNames: Array[String] | Null
  ): Long = {
    val rl = lock.obtain()
    try {
      if (columnNames != null && columnNames.nn.length == 0) {
        return executeLargeUpdate(sql)
      }
      wantsGeneratedKeysOnce = true
      if (!executeCachedSql(sql, 0, columnNames)) {
        // no resultset returned. What's a pity!
      }
      getLargeUpdateCount()
    } finally rl.close()
  }

  @throws[SQLException]
  override def isClosed(): Boolean = isClosedFlag.get() == 1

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
    finally {
      // restore the status if one rely on isCloseOnCompletion
      closeOnCompletionFlag = true
    }
  }

  @throws[SQLException]
  override def getMoreResults(current: Int): Boolean = {
    val rl = lock.obtain()
    try {
      checkClosed()
      // CLOSE_CURRENT_RESULT
      if (
        current == Statement.CLOSE_CURRENT_RESULT && result != null
        && result.nn.getResultSet() != null
      ) {
        result.nn.getResultSet().nn.close()
      }

      // Advance resultset.
      if (result != null) {
        result = result.nn.getNext()
      }

      // CLOSE_ALL_RESULTS
      if (current == Statement.CLOSE_ALL_RESULTS) {
        // Close preceding resultsets.
        closeUnclosedProcessedResults()
      }

      // Done.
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
      return executeUpdate(sql, (null: Array[String] | Null))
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
  override def executeUpdate(sql: String, columnNames: Array[String] | Null): Int = {
    val rl = lock.obtain()
    try {
      if (columnNames != null && columnNames.nn.length == 0) {
        return executeUpdate(sql)
      }
      wantsGeneratedKeysOnce = true
      if (!executeCachedSql(sql, 0, columnNames)) {
        // no resultset returned. What's a pity!
      }
      getUpdateCount()
    } finally rl.close()
  }

  @throws[SQLException]
  override def execute(sql: String, autoGeneratedKeys: Int): Boolean = {
    if (autoGeneratedKeys == Statement.NO_GENERATED_KEYS) return execute(sql)
    if (autoGeneratedKeys == Statement.RETURN_GENERATED_KEYS)
      return execute(sql, (null: Array[String] | Null))
    throw new PSQLException(
      GT.tr(
        "Invalid value for autoGeneratedKeys {0}",
        Integer.valueOf(autoGeneratedKeys)
      ),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }

  @throws[SQLException]
  override def execute(sql: String, columnIndexes: Array[Int] | Null): Boolean = {
    if (columnIndexes != null && columnIndexes.nn.length == 0) return execute(sql)
    throw new PSQLException(
      GT.tr("Returning autogenerated keys by column index is not supported."),
      PSQLState.NOT_IMPLEMENTED
    )
  }

  @throws[SQLException]
  override def execute(sql: String, columnNames: Array[String] | Null): Boolean = {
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
    createResultSet(null, fields, tuples, null)

  @throws[SQLException]
  protected[jdbc] def transformQueriesAndParameters(): Unit = {}

  override def setAdaptiveFetch(adaptiveFetch: Boolean): Unit = {
    this.adaptiveFetch = adaptiveFetch
  }

  override def getAdaptiveFetch(): Boolean = adaptiveFetch

  protected[jdbc] def getTimestampUtils(): TimestampUtils = {
    if (timestampUtils == null) {
      timestampUtils = new TimestampUtils(
        !connection.getQueryExecutor().getIntegerDateTimes(),
        new QueryExecutorTimeZoneProvider(connection.getQueryExecutor()): Provider[TimeZone]
      )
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
