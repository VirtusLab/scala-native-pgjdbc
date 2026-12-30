/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.{
  Field,
  ParameterList,
  Query,
  ResultCursor,
  ResultHandlerBase,
  Tuple
}
import org.postgresql.core.v3.BatchedQuery
import org.postgresql.util.{GT, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.sql.{BatchUpdateException, ResultSet, SQLException, SQLWarning, Statement}
import java.util.{ArrayList, Arrays, List as JList}

/** Internal class, it is not a part of public API.
  */
class BatchResultHandler private[jdbc] (
    private val pgStatement: PgStatement,
    private val queries: Array[Query],
    private val parameterLists: Array[ParameterList | Null] | Null,
    private val expectGeneratedKeys: Boolean
) extends ResultHandlerBase {

  private var resultIndex: Int = 0
  private val longUpdateCounts: scala.Array[Long] =
    new scala.Array[Long](queries.length)
  private var generatedKeys: PgResultSet | Null = null
  private var committedRows: Int = 0 // 0 means no rows committed. 1 means row 0 was committed, and so on
  private val allGeneratedRows: JList[JList[Tuple]] | Null =
    if (!expectGeneratedKeys) null else new ArrayList[JList[Tuple]]()
  private var latestGeneratedRows: JList[Tuple] | Null = null
  private var latestGeneratedKeysRs: PgResultSet | Null = null

  override def handleResultRows(
      fromQuery: Query,
      fields: Array[Field],
      tuples: JList[Tuple],
      cursor: ResultCursor | Null
  ): Unit = {
    // If SELECT, then handleCommandStatus call would just be missing
    resultIndex += 1
    if (!expectGeneratedKeys) {
      // No rows expected -> just ignore rows
      return
    }
    if (generatedKeys == null) {
      try {
        // If SELECT, the resulting ResultSet is not valid
        // Thus it is up to handleCommandStatus to decide if resultSet is good enough
        latestGeneratedKeysRs = pgStatement
          .createResultSet(fromQuery, fields, new ArrayList[Tuple](), cursor)
          .asInstanceOf[PgResultSet]
      } catch {
        case e: SQLException => handleError(e)
      }
    }
    latestGeneratedRows = tuples
  }

  override def handleCommandStatus(
      status: String,
      updateCount: Long,
      insertOID: Long
  ): Unit = {
    val latestGeneratedRows = this.latestGeneratedRows
    if (latestGeneratedRows != null) {
      // We have DML. Decrease resultIndex that was just increased in handleResultRows
      resultIndex -= 1
      // If exception thrown, no need to collect generated keys
      // Note: some generated keys might be secured in generatedKeys
      if (updateCount > 0 && (getException() == null || isAutoCommit())) {
        val allGeneratedRows =
          castNonNull(this.allGeneratedRows, "allGeneratedRows").asInstanceOf[JList[JList[Tuple]]]
        allGeneratedRows.add(latestGeneratedRows)
        if (generatedKeys == null) {
          generatedKeys = latestGeneratedKeysRs
        }
      }
      this.latestGeneratedRows = null
    }

    if (resultIndex >= queries.length) {
      handleError(
        new PSQLException(
          GT.tr("Too many update results were returned."),
          PSQLState.TOO_MANY_RESULTS
        )
      )
      return
    }
    latestGeneratedKeysRs = null

    longUpdateCounts(resultIndex) = updateCount
    resultIndex += 1
  }

  private def isAutoCommit(): Boolean = {
    try {
      pgStatement.getConnection().getAutoCommit()
    } catch {
      case e: SQLException =>
        // Java assert (disabled by default, no -ea), not executed:
        // assert false : "pgStatement.getConnection().getAutoCommit() should not throw";
        false
    }
  }

  override def secureProgress(): Unit = {
    if (isAutoCommit()) {
      committedRows = resultIndex
      updateGeneratedKeys()
    }
  }

  private def updateGeneratedKeys(): Unit = {
    val allGeneratedRows = this.allGeneratedRows
    if (allGeneratedRows == null || allGeneratedRows.isEmpty()) {
      return
    }
    val generatedKeys = castNonNull(this.generatedKeys, "generatedKeys").asInstanceOf[PgResultSet]
    val it = allGeneratedRows.iterator()
    while (it.hasNext()) {
      val rows = it.next()
      generatedKeys.addRows(rows)
    }
    allGeneratedRows.clear()
  }

  override def handleWarning(warning: SQLWarning): Unit = {
    pgStatement.addWarning(warning)
  }

  override def handleError(newError: SQLException): Unit = {
    if (getException() == null) {
      Arrays.fill(
        longUpdateCounts,
        committedRows,
        longUpdateCounts.length,
        Statement.EXECUTE_FAILED.toLong
      )
      if (allGeneratedRows != null) {
        allGeneratedRows.asInstanceOf[JList[JList[Tuple]]].clear()
      }

      var queryString: String = "<unknown>"
      if (pgStatement.getPGConnection().getLogServerErrorDetail()) {
        if (resultIndex < queries.length) {
          queryString = queries(resultIndex).toString(
            if (parameterLists == null) null
            else parameterLists.asInstanceOf[Array[ParameterList | Null]](resultIndex)
          )
        }
      }

      var batchException: BatchUpdateException = null
      batchException = new BatchUpdateException(
        GT.tr(
          "Batch entry {0} {1} was aborted: {2}  Call getNextException to see other errors in the batch.",
          Integer.valueOf(resultIndex),
          queryString,
          newError.getMessage()
        ),
        newError.getSQLState(),
        0,
        uncompressLongUpdateCount(),
        newError
      )

      super.handleError(batchException)
    }
    resultIndex += 1

    super.handleError(newError)
  }

  @throws[SQLException]
  override def handleCompletion(): Unit = {
    updateGeneratedKeys()
    var batchException: SQLException | Null = getException()
    if (batchException != null) {
      if (isAutoCommit()) {
        // Re-create batch exception since rows after exception might indeed succeed.
        var newException: BatchUpdateException = null
        newException = new BatchUpdateException(
          batchException.getMessage(),
          batchException.getSQLState(),
          0,
          uncompressLongUpdateCount(),
          batchException.getCause()
        )

        val next = batchException.getNextException()
        if (next != null) {
          newException.setNextException(next)
        }
        batchException = newException
      }
      throw batchException.asInstanceOf[SQLException]
    }
  }

  def getGeneratedKeys(): ResultSet | Null = generatedKeys

  private def uncompressUpdateCount(): scala.Array[Int] = {
    val original = uncompressLongUpdateCount()
    val copy = new scala.Array[Int](original.length)
    var i = 0
    while (i < original.length) {
      copy(i) =
        if (original(i) > Integer.MAX_VALUE) Statement.SUCCESS_NO_INFO
        else original(i).toInt
      i += 1
    }
    copy
  }

  def getUpdateCount(): scala.Array[Int] = uncompressUpdateCount()

  private def uncompressLongUpdateCount(): scala.Array[Long] = {
    if (!queries(0).isInstanceOf[BatchedQuery]) {
      return longUpdateCounts
    }
    var totalRows: Int = 0
    var hasRewrites: Boolean = false
    for (query <- queries) {
      val batchSize = query.getBatchSize()
      totalRows += batchSize
      hasRewrites |= batchSize > 1
    }
    if (!hasRewrites) {
      return longUpdateCounts
    }

    /* In this situation there is a batch that has been rewritten. Substitute
     * the running total returned by the database with a status code to
     * indicate successful completion for each row the driver client added
     * to the batch.
     */
    val newUpdateCounts = new scala.Array[Long](totalRows)
    var offset = 0
    var i = 0
    while (i < queries.length) {
      val query = queries(i)
      val batchSize = query.getBatchSize()
      var superBatchResult = longUpdateCounts(i)
      if (batchSize == 1) {
        newUpdateCounts(offset) = superBatchResult
        offset += 1
      } else {
        if (superBatchResult > 0) {
          // If some rows inserted, we do not really know how did they spread over individual
          // statements
          superBatchResult = Statement.SUCCESS_NO_INFO.toLong
        }
        Arrays.fill(newUpdateCounts, offset, offset + batchSize, superBatchResult)
        offset += batchSize
      }
      i += 1
    }
    newUpdateCounts
  }

  def getLargeUpdateCount(): scala.Array[Long] = uncompressLongUpdateCount()
}
