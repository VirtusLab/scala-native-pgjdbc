/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{BatchUpdateException, Connection, DatabaseMetaData, Date, PreparedStatement, ResultSet, SQLException, Statement, Types}
import java.util.{Arrays, Properties}

import org.postgresql.PGProperty
import org.postgresql.PGStatement

/**
 * Ported from pgjdbc's BatchExecuteTest.java.
 * Parameterized across BinaryMode (Regular/Force) and insertRewrite (true/false).
 */
class BatchExecuteTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  // --- Parameterization ---
  case class BatchParams(binaryMode: BinaryMode, insertRewrite: Boolean):
    override def toString: String = s"binary=$binaryMode, insertRewrite=$insertRewrite"

  private val allParams: List[BatchParams] =
    for
      mode <- List(BinaryMode.Regular, BinaryMode.Force)
      rewrite <- List(false, true)
    yield BatchParams(mode, rewrite)

  // --- Fixture ---
  private def batchFixture(params: BatchParams) = FunFixture[Connection](
    setup = _ =>
      val props = params.binaryMode.connProps
      PGProperty.REWRITE_BATCHED_INSERTS.set(props, params.insertRewrite)
      val c = TestUtil.openDB(props)
      TestUtil.createTempTable(c, "testbatch", "pk INTEGER, col1 INTEGER")
      TestUtil.createTempTable(c, "prep", "a integer, b integer, d date")
      TestUtil.createTempTable(c, "batchUpdCnt", "id varchar(512) primary key, data varchar(512)")
      val stmt = c.createStatement()
      stmt.executeUpdate("INSERT INTO testbatch VALUES (1, 0)")
      stmt.executeUpdate("INSERT INTO batchUpdCnt(id) VALUES ('key-2')")
      stmt.close()
      c.setAutoCommit(false)
      c
    ,
    teardown = c =>
      c.setAutoCommit(true)
      TestUtil.dropTable(c, "testbatch")
      TestUtil.dropTable(c, "prep")
      TestUtil.dropTable(c, "batchUpdCnt")
      c.close()
  )

  // --- Helpers ---
  private def assertCol1HasValue(con: Connection, expected: Int): Unit =
    val getCol1 = con.createStatement()
    try
      val rs = getCol1.executeQuery("SELECT col1 FROM testbatch WHERE pk = 1")
      assert(rs.next())
      val actual = rs.getInt("col1")
      assertEquals(actual, expected)
      assert(!rs.next())
      rs.close()
    finally
      TestUtil.closeQuietly(getCol1)

  private def getCol1Value(con: Connection): Int =
    val stmt = con.createStatement()
    try
      val rs = stmt.executeQuery("select col1 from testbatch where pk=1")
      rs.next()
      rs.getInt(1)
    finally
      stmt.close()

  private def getBatchUpdCount(con: Connection): Int =
    val ps = con.prepareStatement("select count(*) from batchUpdCnt")
    val rs = ps.executeQuery()
    assert(rs.next(), "count(*) must return 1 row")
    rs.getInt(1)

  private def assertBatchResult(message: String, expected: Array[Int], actual: Array[Int]): Unit =
    val clone = expected.clone()
    var hasChanges = false
    for i <- actual.indices do
      val a = actual(i)
      if a == Statement.SUCCESS_NO_INFO && expected(i) >= 0 then
        clone(i) = a
        hasChanges = true
    val msg = if hasChanges then message + ", original expectation: " + Arrays.toString(expected) else message
    assertEquals(Arrays.toString(actual), Arrays.toString(clone), msg)

  private def assertSimpleInsertBatch(n: Int, actual: Array[Int]): Unit =
    val expected = Array.fill(n)(1)
    assertBatchResult(s"$n addBatch, 1 row each", expected, actual)

  // --- Tests ---
  for params <- allParams do
    val fix = batchFixture(params)
    val suffix = s" ($params)"

    fix.test(s"supportsBatchUpdates$suffix") { con =>
      val dbmd = con.getMetaData()
      assert(dbmd.supportsBatchUpdates(), "Expected that Batch Updates are supported")
    }

    fix.test(s"emptyClearBatch$suffix") { con =>
      val stmt = con.createStatement()
      stmt.clearBatch() // No-op
      val ps = con.prepareStatement("SELECT ?")
      ps.clearBatch() // No-op
    }

    fix.test(s"executeEmptyBatch$suffix") { con =>
      val stmt = con.createStatement()
      try
        var updateCount = stmt.executeBatch()
        assertEquals(updateCount.length, 0)

        stmt.addBatch("UPDATE testbatch SET col1 = col1 + 1 WHERE pk = 1")
        stmt.clearBatch()
        updateCount = stmt.executeBatch()
        assertEquals(updateCount.length, 0)
        stmt.close()
      finally
        TestUtil.closeQuietly(stmt)
    }

    fix.test(s"executeEmptyPreparedBatch$suffix") { con =>
      val ps = con.prepareStatement("UPDATE testbatch SET col1 = col1 + 1 WHERE pk = 1")
      try
        val updateCount = ps.executeBatch()
        assertEquals(updateCount.length, 0, "Empty batch should update empty result")
      finally
        TestUtil.closeQuietly(ps)
    }

    fix.test(s"preparedNoParameters$suffix") { con =>
      val ps = con.prepareStatement("INSERT INTO prep(a) VALUES (1)")
      try
        ps.addBatch()
        ps.addBatch()
        ps.addBatch()
        ps.addBatch()
        val actual = ps.executeBatch()
        assertBatchResult("4 rows inserted via batch", Array(1, 1, 1, 1), actual)
      finally
        TestUtil.closeQuietly(ps)
    }

    fix.test(s"clearBatch$suffix") { con =>
      val stmt = con.createStatement()
      try
        stmt.addBatch("UPDATE testbatch SET col1 = col1 + 1 WHERE pk = 1")
        assertCol1HasValue(con, 0)
        stmt.addBatch("UPDATE testbatch SET col1 = col1 + 2 WHERE pk = 1")
        assertCol1HasValue(con, 0)
        stmt.clearBatch()
        assertCol1HasValue(con, 0)
        stmt.addBatch("UPDATE testbatch SET col1 = col1 + 4 WHERE pk = 1")
        assertCol1HasValue(con, 0)
        stmt.executeBatch()
        assertCol1HasValue(con, 4)
        con.commit()
        assertCol1HasValue(con, 4)
      finally
        TestUtil.closeQuietly(stmt)
    }

    fix.test(s"clearPreparedNoArgBatch$suffix") { con =>
      val ps = con.prepareStatement("INSERT INTO prep(a) VALUES (1)")
      try
        ps.addBatch()
        ps.clearBatch()
        val updateCount = ps.executeBatch()
        assertEquals(updateCount.length, 0, "Empty batch should update empty result")
      finally
        TestUtil.closeQuietly(ps)
    }

    fix.test(s"clearPreparedEmptyBatch$suffix") { con =>
      val ps = con.prepareStatement("INSERT INTO prep(a) VALUES (1)")
      try
        ps.clearBatch()
      finally
        TestUtil.closeQuietly(ps)
    }

    fix.test(s"selectInBatch$suffix") { con =>
      val stmt = con.createStatement()
      try
        stmt.addBatch("UPDATE testbatch SET col1 = col1 + 1 WHERE pk = 1")
        stmt.addBatch("SELECT col1 FROM testbatch WHERE pk = 1")
        stmt.addBatch("UPDATE testbatch SET col1 = col1 + 2 WHERE pk = 1")

        val updateCounts = stmt.executeBatch()

        assert(updateCounts(0) == 1 || updateCounts(0) == Statement.SUCCESS_NO_INFO,
          s"First update should succeed, actual value: ${updateCounts(0)}")
        assert(updateCounts(1) == 0 || updateCounts(1) == Statement.SUCCESS_NO_INFO,
          s"For SELECT, actual value: ${updateCounts(1)}")
        assert(updateCounts(2) == 1 || updateCounts(2) == Statement.SUCCESS_NO_INFO,
          s"Second update should succeed, actual value: ${updateCounts(2)}")
      finally
        TestUtil.closeQuietly(stmt)
    }

    fix.test(s"selectInBatchThrowsAutoCommit$suffix") { con =>
      con.setAutoCommit(true)
      // Inline the selectInBatchThrows logic
      val stmt = con.createStatement()
      try
        val oldValue = getCol1Value(con)
        stmt.addBatch("UPDATE testbatch SET col1 = col1 + 1 WHERE pk = 1")
        stmt.addBatch("SELECT 0/0 FROM testbatch WHERE pk = 1")
        stmt.addBatch("UPDATE testbatch SET col1 = col1 + 2 WHERE pk = 1")

        var updateCounts: Array[Int] = null
        try
          updateCounts = stmt.executeBatch()
          fail("0/0 should throw BatchUpdateException")
        catch
          case be: BatchUpdateException =>
            updateCounts = be.getUpdateCounts()

        if !con.getAutoCommit() then con.commit()

        val newValue = getCol1Value(con)
        val firstOk = updateCounts(0) == 1 || updateCounts(0) == Statement.SUCCESS_NO_INFO
        val lastOk = updateCounts(2) == 1 || updateCounts(2) == Statement.SUCCESS_NO_INFO

        assertEquals(newValue, oldValue + (if firstOk then 1 else 0) + (if lastOk then 2 else 0),
          s"testbatch.col1 should account for successful rows: ${Arrays.toString(updateCounts)}")

        assertEquals(updateCounts(1), Statement.EXECUTE_FAILED,
          "SELECT 0/0 should be marked as Statement.EXECUTE_FAILED")
      finally
        TestUtil.closeQuietly(stmt)
    }

    fix.test(s"selectInBatchThrows$suffix") { con =>
      val stmt = con.createStatement()
      try
        val oldValue = getCol1Value(con)
        stmt.addBatch("UPDATE testbatch SET col1 = col1 + 1 WHERE pk = 1")
        stmt.addBatch("SELECT 0/0 FROM testbatch WHERE pk = 1")
        stmt.addBatch("UPDATE testbatch SET col1 = col1 + 2 WHERE pk = 1")

        var updateCounts: Array[Int] = null
        try
          updateCounts = stmt.executeBatch()
          fail("0/0 should throw BatchUpdateException")
        catch
          case be: BatchUpdateException =>
            updateCounts = be.getUpdateCounts()

        if !con.getAutoCommit() then con.commit()

        val newValue = getCol1Value(con)
        val firstOk = updateCounts(0) == 1 || updateCounts(0) == Statement.SUCCESS_NO_INFO
        val lastOk = updateCounts(2) == 1 || updateCounts(2) == Statement.SUCCESS_NO_INFO

        assertEquals(newValue, oldValue + (if firstOk then 1 else 0) + (if lastOk then 2 else 0),
          s"testbatch.col1 should account for successful rows: ${Arrays.toString(updateCounts)}")

        assertEquals(updateCounts(1), Statement.EXECUTE_FAILED,
          "SELECT 0/0 should be marked as Statement.EXECUTE_FAILED")
      finally
        TestUtil.closeQuietly(stmt)
    }

    fix.test(s"stringAddBatchOnPreparedStatement$suffix") { con =>
      val pstmt = con.prepareStatement("UPDATE testbatch SET col1 = col1 + ? WHERE PK = ?")
      pstmt.setInt(1, 1)
      pstmt.setInt(2, 1)
      pstmt.addBatch()

      intercept[SQLException] {
        pstmt.addBatch("UPDATE testbatch SET col1 = 3")
      }

      pstmt.close()
    }

    fix.test(s"preparedStatement$suffix") { con =>
      val pstmt = con.prepareStatement("UPDATE testbatch SET col1 = col1 + ? WHERE PK = ?")

      pstmt.setInt(1, 1)
      pstmt.setInt(2, 1)
      pstmt.addBatch()
      assertCol1HasValue(con, 0)

      pstmt.setInt(1, 2)
      pstmt.addBatch()
      assertCol1HasValue(con, 0)

      pstmt.setInt(1, 4)
      pstmt.addBatch()
      assertCol1HasValue(con, 0)

      pstmt.executeBatch()
      assertCol1HasValue(con, 7)

      pstmt.setInt(1, 3)
      pstmt.addBatch()
      assertCol1HasValue(con, 7)

      pstmt.executeBatch()
      assertCol1HasValue(con, 10)

      con.commit()
      assertCol1HasValue(con, 10)

      con.rollback()
      assertCol1HasValue(con, 10)

      pstmt.close()
    }

    fix.test(s"transactionalBehaviour$suffix") { con =>
      val stmt = con.createStatement()

      stmt.addBatch("UPDATE testbatch SET col1 = col1 + 1 WHERE pk = 1")
      stmt.addBatch("UPDATE testbatch SET col1 = col1 + 2 WHERE pk = 1")
      stmt.executeBatch()
      con.rollback()
      assertCol1HasValue(con, 0)

      stmt.addBatch("UPDATE testbatch SET col1 = col1 + 4 WHERE pk = 1")
      stmt.addBatch("UPDATE testbatch SET col1 = col1 + 8 WHERE pk = 1")

      assertCol1HasValue(con, 0)

      val updateCounts = stmt.executeBatch()
      assertEquals(updateCounts.length, 2)
      assertEquals(updateCounts(0), 1)
      assertEquals(updateCounts(1), 1)

      assertCol1HasValue(con, 12)
      con.commit()
      assertCol1HasValue(con, 12)
      con.rollback()
      assertCol1HasValue(con, 12)

      TestUtil.closeQuietly(stmt)
    }

    fix.test(s"warningsAreCleared$suffix") { con =>
      val stmt = con.createStatement()
      stmt.addBatch("CREATE TEMP TABLE unused (a int primary key)")
      stmt.executeBatch()
      // Execute an empty batch to clear warnings.
      stmt.executeBatch()
      assert(stmt.getWarnings() == null)
      TestUtil.closeQuietly(stmt)
    }

    fix.test(s"batchEscapeProcessing$suffix") { con =>
      val stmt = con.createStatement()
      stmt.execute("CREATE TEMP TABLE batchescape (d date)")

      stmt.addBatch("INSERT INTO batchescape (d) VALUES ({d '2007-11-20'})")
      stmt.executeBatch()

      val pstmt = con.prepareStatement("INSERT INTO batchescape (d) VALUES ({d '2007-11-20'})")
      pstmt.addBatch()
      pstmt.executeBatch()
      pstmt.close()

      val rs = stmt.executeQuery("SELECT d FROM batchescape")
      assert(rs.next())
      assertEquals(rs.getString(1), "2007-11-20")
      assert(rs.next())
      assertEquals(rs.getString(1), "2007-11-20")
      assert(!rs.next())
      TestUtil.closeQuietly(stmt)
    }

    fix.test(s"batchWithEmbeddedNulls$suffix") { con =>
      val stmt = con.createStatement()
      stmt.execute("CREATE TEMP TABLE batchstring (a text)")
      con.commit()

      val pstmt = con.prepareStatement("INSERT INTO batchstring VALUES (?)")

      try
        pstmt.setString(1, "a")
        pstmt.addBatch()
        pstmt.setString(1, "\u0000")
        pstmt.addBatch()
        pstmt.setString(1, "b")
        pstmt.addBatch()
        pstmt.executeBatch()
        fail("Should have thrown an exception.")
      catch
        case sqle: SQLException =>
          con.rollback()
      pstmt.close()

      val rs = stmt.executeQuery("SELECT COUNT(*) FROM batchstring")
      assert(rs.next())
      assertEquals(rs.getInt(1), 0)
      TestUtil.closeQuietly(stmt)
    }

    fix.test(s"mixedBatch$suffix") { con =>
      try
        var st = con.createStatement()
        st.executeUpdate("DELETE FROM prep;")
        st.close()

        st = con.createStatement()
        st.addBatch("INSERT INTO prep (a, b) VALUES (1,2)")
        st.addBatch("INSERT INTO prep (a, b) VALUES (100,200)")
        st.addBatch("DELETE FROM prep WHERE a = 1 AND b = 2")
        st.addBatch("CREATE TEMPORARY TABLE waffles(sauce text)")
        st.addBatch("INSERT INTO waffles(sauce) VALUES ('cream'), ('strawberry jam')")
        val batchResult = st.executeBatch()
        assertEquals(batchResult(0), 1)
        assertEquals(batchResult(1), 1)
        assertEquals(batchResult(2), 1)
        assertEquals(batchResult(3), 0)
        assertEquals(batchResult(4), 2)
      catch
        case ex: SQLException =>
          if ex.getNextException() != null then ex.getNextException().printStackTrace()
          throw ex
    }

    fix.test(s"batchReturningMixedNulls$suffix") { con =>
      val testData = Array[String](null, "test", null, null, null)

      try
        val setup = con.createStatement()
        setup.execute("DROP TABLE IF EXISTS mixednulltest;")
        setup.execute("CREATE TABLE mixednulltest (key serial primary key, value text);")
        setup.close()

        val st = con.prepareStatement("INSERT INTO mixednulltest (value) VALUES (?)", Array("key"))

        for v <- testData do
          st.setObject(1, v)
          st.addBatch()
        st.executeBatch()
        val rs = st.getGeneratedKeys()
        for i <- 1 to testData.length do
          rs.next()
          assertEquals(rs.getInt(1), i)
        assert(!rs.next())
      catch
        case ex: SQLException =>
          if ex.getNextException() != null then ex.getNextException().printStackTrace()
          throw ex
      finally
        try
          val cleanup = con.createStatement()
          cleanup.execute("DROP TABLE IF EXISTS mixednulltest")
          cleanup.close()
        catch case _: Exception => ()
    }

    for n <- 0 to 6 do
      fix.test(s"batchWithAlternatingAndUnknownTypes$n$suffix") { con =>
        var ps: PreparedStatement = null
        try
          con.setAutoCommit(true)
          ps = con.prepareStatement("insert into prep(a, d) values(?, ?)")
          for _ <- 0 until n do
            ps.setNull(1, Types.SMALLINT)
            ps.setObject(2, new Date(42))
            ps.addBatch()
            ps.executeBatch()

          ps.setObject(1, 43.0)
          ps.setObject(2, new Date(43))
          ps.addBatch()
          ps.setNull(1, Types.SMALLINT)
          ps.setObject(2, new Date(44))
          ps.addBatch()
          ps.executeBatch()

          ps.setObject(1, 45.0)
          ps.setObject(2, new Date(45))
          ps.addBatch()
          ps.setNull(1, Types.SMALLINT)
          ps.setNull(2, Types.DATE)
          ps.addBatch()
          ps.executeBatch()

          ps.setObject(1, 47.0)
          ps.setObject(2, new Date(47))
          ps.addBatch()
          ps.executeBatch()
        catch
          case e: BatchUpdateException =>
            throw e.getNextException()
        finally
          TestUtil.closeQuietly(ps)
      }

    fix.test(s"batchWithAlternatingTypes$suffix") { con =>
      try
        val s = con.createStatement()
        s.execute("BEGIN")
        val ps = con.prepareStatement("insert into prep(a,b)  values(?::int4,?)")
        ps.setInt(1, 2)
        ps.setInt(2, 2)
        ps.addBatch()
        ps.addBatch()
        ps.addBatch()
        ps.addBatch()
        ps.addBatch()
        ps.setString(1, "1")
        ps.setInt(2, 2)
        ps.addBatch()
        ps.executeBatch()
        ps.setString(1, "2")
        ps.setInt(2, 2)
        ps.addBatch()
        ps.executeBatch()
        ps.close()
        s.execute("COMMIT")
      catch
        case e: BatchUpdateException =>
          throw e.getNextException()
    }

    fix.test(s"smallBatchUpdateFailureSimple$suffix") { con =>
      con.setAutoCommit(true)

      val batchSt = con.prepareStatement("INSERT INTO batchUpdCnt(id) VALUES (?)")
      batchSt.setString(1, "key-1")
      batchSt.addBatch()
      batchSt.setString(1, "key-2")
      batchSt.addBatch()

      var batchResult: Array[Int] = null
      try
        batchResult = batchSt.executeBatch()
        fail(s"Expecting BatchUpdateException as key-2 is duplicated. executeBatch returned ${Arrays.toString(batchResult)}")
      catch
        case ex: BatchUpdateException =>
          batchResult = ex.getUpdateCounts()
      finally
        TestUtil.closeQuietly(batchSt)

      val newCount = getBatchUpdCount(con)
      if newCount == 2 then
        assert(batchResult(0) == 1 || batchResult(0) == Statement.SUCCESS_NO_INFO,
          s"batchResult[0] should be 1 or SUCCESS_NO_INFO, actual: ${Arrays.toString(batchResult)}")
      else
        assert(batchResult(0) == 0 || batchResult(0) == Statement.EXECUTE_FAILED,
          s"batchResult[0] should be 0 or EXECUTE_FAILED, actual: ${Arrays.toString(batchResult)}")

      assertEquals(batchResult(1), Statement.EXECUTE_FAILED,
        "'key-2' insertion should have failed")
    }

    fix.test(s"batchWithRepeatedInsertStatement$suffix") { con =>
      var pstmt: PreparedStatement = null
      try
        pstmt = con.prepareStatement("INSERT INTO testbatch VALUES (?,?)")
        pstmt.setInt(1, 1)
        pstmt.setInt(2, 1)
        pstmt.addBatch()
        pstmt.setInt(1, 2)
        pstmt.setInt(2, 2)
        pstmt.addBatch()
        val outcome = pstmt.executeBatch()

        assert(outcome != null)
        assertEquals(outcome.length, 2)
        val rowsInserted = if params.insertRewrite then Statement.SUCCESS_NO_INFO else 1
        assertEquals(outcome(0), rowsInserted)
        assertEquals(outcome(1), rowsInserted)
      catch
        case sqle: SQLException =>
          fail(s"Failed to execute two statements added to a batch. Reason: ${sqle.getMessage()}")
      finally
        TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"batchWithMultiInsert$suffix") { con =>
      var pstmt: PreparedStatement = null
      try
        pstmt = con.prepareStatement("INSERT INTO testbatch VALUES (?,?),(?,?)")
        pstmt.setInt(1, 1)
        pstmt.setInt(2, 1)
        pstmt.setInt(3, 2)
        pstmt.setInt(4, 2)
        pstmt.addBatch()
        val outcome = pstmt.executeBatch()
        assert(outcome != null)
        assertEquals(outcome.length, 1)
        assertEquals(outcome(0), 2)
      catch
        case sqle: SQLException =>
          fail(s"Failed to execute batch. Reason: ${sqle.getMessage()}")
      finally
        TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"batchWithTwoMultiInsertStatements$suffix") { con =>
      var pstmt: PreparedStatement = null
      try
        pstmt = con.prepareStatement("INSERT INTO testbatch VALUES (?,?),(?,?)")
        pstmt.setInt(1, 1)
        pstmt.setInt(2, 1)
        pstmt.setInt(3, 2)
        pstmt.setInt(4, 2)
        pstmt.addBatch()
        pstmt.setInt(1, 3)
        pstmt.setInt(2, 3)
        pstmt.setInt(3, 4)
        pstmt.setInt(4, 4)
        pstmt.addBatch()
        val outcome = pstmt.executeBatch()
        val rowsInserted = if params.insertRewrite then Statement.SUCCESS_NO_INFO else 2
        assertEquals(
          Arrays.toString(outcome),
          Arrays.toString(Array(rowsInserted, rowsInserted)),
          "Inserting two multi-valued statements with two rows each")
      catch
        case sqle: SQLException =>
          fail(s"Failed to execute batch. Reason: ${sqle.getMessage()}")
      finally
        TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"serverPrepareMultipleRows$suffix") { con =>
      var ps: PreparedStatement = null
      try
        ps = con.prepareStatement("INSERT INTO prep(a) VALUES (?)")
        for i <- 0 until 3 do
          ps.setInt(1, i)
          ps.addBatch()
        val actual = ps.executeBatch()
        assert(ps.asInstanceOf[PGStatement].isUseServerPrepare(),
          "More than 1 row should lead to server-prepared")
        assertBatchResult("3 rows inserted via batch", Array(1, 1, 1), actual)
      finally
        TestUtil.closeQuietly(ps)
    }

    fix.test(s"noServerPrepareOneRow$suffix") { con =>
      var ps: PreparedStatement = null
      try
        ps = con.prepareStatement("INSERT INTO prep(a) VALUES (?)")
        ps.setInt(1, 1)
        ps.addBatch()
        val actual = ps.executeBatch()
        val prepareThreshold = ps.asInstanceOf[PGStatement].getPrepareThreshold()
        if prepareThreshold == 1 then
          assert(ps.asInstanceOf[PGStatement].isUseServerPrepare(),
            s"prepareThreshold=$prepareThreshold thus the statement should be server-prepared")
        else
          assert(!ps.asInstanceOf[PGStatement].isUseServerPrepare(),
            s"Just one row, prepareThreshold=$prepareThreshold thus the statement should not be server-prepared")
        assertBatchResult("1 rows inserted via batch", Array(1), actual)
      finally
        TestUtil.closeQuietly(ps)
    }
