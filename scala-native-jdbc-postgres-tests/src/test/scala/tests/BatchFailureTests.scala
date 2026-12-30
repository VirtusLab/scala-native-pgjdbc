/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{BatchUpdateException, Connection, PreparedStatement, ResultSet, SQLException, Statement}
import java.util.{Arrays, Properties}

import org.postgresql.PGProperty

/**
 * Ported from pgjdbc's BatchFailureTest.java.
 * Parameterized across BatchType, AutoCommit, FailMode, FailPosition, BinaryMode, insertRewrite.
 */
class BatchFailureTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(120, "s")

  enum BatchType:
    case SIMPLE, PREPARED, PREPARED_WITH_GENERATED

  enum AutoCommit:
    case YES, NO

  enum FailMode:
    case NO_FAIL_JUST_INSERTS, NO_FAIL_SELECT,
      FAIL_VIA_SELECT_PARSE, FAIL_VIA_SELECT_RUNTIME,
      FAIL_VIA_DUP_KEY

  enum FailPosition:
    case NONE, FIRST_ROW, SECOND_ROW, MIDDLE, ALMOST_LAST_ROW, LAST_ROW

  case class Params(
    batchType: BatchType,
    autoCommit: AutoCommit,
    failMode: FailMode,
    failPosition: FailPosition,
    binaryMode: BinaryMode,
    insertRewrite: Boolean
  ):
    override def toString: String =
      s"batch=$batchType, ac=$autoCommit, fail=$failMode, pos=$failPosition, binary=$binaryMode, rewrite=$insertRewrite"

  private def failModeSupports(failMode: FailMode, batchType: BatchType): Boolean =
    (batchType != BatchType.SIMPLE) ^ failMode.toString.contains("SELECT")

  private def failPositionSupports(failPosition: FailPosition, failMode: FailMode): Boolean =
    (failPosition == FailPosition.NONE) ^ failMode.toString.startsWith("FAIL")

  private val allParams: List[Params] =
    val result = scala.collection.mutable.ListBuffer[Params]()
    for
      batchType <- BatchType.values
      failMode <- FailMode.values
      if failModeSupports(failMode, batchType)
      failPosition <- FailPosition.values
      if failPositionSupports(failPosition, failMode)
      autoCommit <- AutoCommit.values
      binaryMode <- List(BinaryMode.Regular, BinaryMode.Force)
      insertRewrite <- List(true, false)
    do
      result += Params(batchType, autoCommit, failMode, failPosition, binaryMode, insertRewrite)
    result.toList

  private def createBatchStatement(con: Connection, batchType: BatchType): Statement =
    batchType match
      case BatchType.SIMPLE => con.createStatement()
      case BatchType.PREPARED => con.prepareStatement("INSERT INTO batchUpdCnt(id) VALUES (?)")
      case BatchType.PREPARED_WITH_GENERATED =>
        con.prepareStatement("INSERT INTO batchUpdCnt(id) VALUES (?)", Array("id"))

  private def addRow(statement: Statement, batchType: BatchType, value: String): Unit =
    batchType match
      case BatchType.SIMPLE =>
        statement.addBatch(s"INSERT INTO batchUpdCnt(id) VALUES ('$value')")
      case BatchType.PREPARED | BatchType.PREPARED_WITH_GENERATED =>
        val ps = statement.asInstanceOf[PreparedStatement]
        ps.setString(1, value)
        ps.addBatch()

  private def injectFailure(statement: Statement, failMode: FailMode, batchType: BatchType): Unit =
    failMode match
      case FailMode.NO_FAIL_JUST_INSERTS => ()
      case FailMode.NO_FAIL_SELECT =>
        statement.addBatch("select 1 union all select 2")
      case FailMode.FAIL_VIA_SELECT_RUNTIME =>
        statement.addBatch("select 0/count(*) where 1=2")
      case FailMode.FAIL_VIA_SELECT_PARSE =>
        statement.addBatch("seeeeleeeect 1")
      case FailMode.FAIL_VIA_DUP_KEY =>
        addRow(statement, batchType, "key-2")

  private def getBatchUpdCount(con: Connection): Int =
    val ps = con.prepareStatement("select count(*) from batchUpdCnt")
    val rs = ps.executeQuery()
    assert(rs.next(), "count(*) must return 1 row")
    val count = rs.getInt(1)
    rs.close()
    ps.close()
    count

  for params <- allParams do
    val fix = FunFixture[Connection](
      setup = _ =>
        val props = params.binaryMode.connProps
        PGProperty.REWRITE_BATCHED_INSERTS.set(props, params.insertRewrite)
        val c = TestUtil.openDB(props)
        TestUtil.createTempTable(c, "batchUpdCnt", "id varchar(512) primary key, data varchar(512)")
        val stmt = c.createStatement()
        stmt.executeUpdate("INSERT INTO batchUpdCnt(id) VALUES ('key-2')")
        stmt.close()
        c.setAutoCommit(params.autoCommit == AutoCommit.YES)
        c
      ,
      teardown = c =>
        c.setAutoCommit(true)
        TestUtil.dropTable(c, "batchUpdCnt")
        c.close()
    )

    fix.test(s"batchFailure ($params)") { con =>
      val statement = createBatchStatement(con, params.batchType)

      var minBatchResults = 0
      var pos = 0

      if params.failPosition == FailPosition.FIRST_ROW then
        injectFailure(statement, params.failMode, params.batchType)
        pos += 1
        minBatchResults = pos

      addRow(statement, params.batchType, "key-1")
      pos += 1

      if params.failPosition == FailPosition.SECOND_ROW then
        injectFailure(statement, params.failMode, params.batchType)
        pos += 1
        minBatchResults = pos

      for i <- 0 until 1000 do
        addRow(statement, params.batchType, s"key_$i")
        pos += 1
        if (params.failPosition == FailPosition.ALMOST_LAST_ROW && i == 997)
          || (params.failPosition == FailPosition.MIDDLE && i == 500) then
          injectFailure(statement, params.failMode, params.batchType)
          pos += 1
          minBatchResults = pos

      if params.failPosition == FailPosition.LAST_ROW then
        injectFailure(statement, params.failMode, params.batchType)
        pos += 1
        minBatchResults = pos

      val keys = scala.collection.mutable.ListBuffer[String]()
      var batchResult: Array[Int] = null
      var expectedRows = 1
      try
        batchResult = statement.executeBatch()
        assert(params.failPosition == FailPosition.NONE,
          s"Expecting BatchUpdateException due to ${params.failMode}, executeBatch returned ${Arrays.toString(batchResult)}")
        expectedRows = pos + 1 // +1 since key-2 is already in the DB
      catch
        case ex: BatchUpdateException =>
          batchResult = ex.getUpdateCounts()
          assert(params.failPosition != FailPosition.NONE,
            s"Should not fail since fail mode should be ${params.failMode}, executeBatch returned ${Arrays.toString(batchResult)}")

          for i <- batchResult do
            if i != Statement.EXECUTE_FAILED then
              expectedRows += 1

          assert(batchResult.length >= minBatchResults,
            s"Batch should fail at row $minBatchResults, thus at least $minBatchResults items should be returned, " +
              s"actual result is ${batchResult.length} items, ${Arrays.toString(batchResult)}")
      finally
        if params.batchType == BatchType.PREPARED_WITH_GENERATED then
          val rs = statement.getGeneratedKeys()
          while rs.next() do
            keys += rs.getString(1)
        statement.close()

      if !con.getAutoCommit() then
        con.commit()

      val finalCount = getBatchUpdCount(con)
      assertEquals(
        expectedRows - 1,
        finalCount - 1,
        s"Number of new rows in batchUpdCnt should match number of non-error batchResult items${Arrays.toString(batchResult)}")

      if params.batchType == BatchType.PREPARED_WITH_GENERATED then
        if finalCount > 1 then
          assert(keys.nonEmpty,
            s"${finalCount - 1} rows were inserted, thus expecting generated keys")

        val uniqueKeys = keys.toSet
        assertEquals(keys.size, uniqueKeys.size,
          s"Generated keys should be unique: $keys")
        assertEquals(keys.size, finalCount - 1,
          s"Number of generated keys should match the number of inserted rows$keys")
    }

end BatchFailureTests
