/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{BatchUpdateException, Connection, PreparedStatement, SQLException, Statement}
import java.util.{Arrays, Properties}

import org.postgresql.PGProperty
import org.postgresql.jdbc.PreferQueryMode

/**
 * Ported from pgjdbc's BatchedInsertReWriteEnabledTest.java.
 * Parameterized across AutoCommit and BinaryMode.
 */
class BatchedInsertReWriteEnabledTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(120, "s")

  enum AutoCommit:
    case YES, NO

  case class Params(autoCommit: AutoCommit, binaryMode: BinaryMode):
    override def toString: String = s"autoCommit=$autoCommit, binary=$binaryMode"

  private val allParams: List[Params] =
    for
      ac <- List(AutoCommit.YES, AutoCommit.NO)
      bm <- List(BinaryMode.Regular, BinaryMode.Force)
    yield Params(ac, bm)

  private def fixture(params: Params) = FunFixture[Connection](
    setup = _ =>
      val props = params.binaryMode.connProps
      PGProperty.REWRITE_BATCHED_INSERTS.set(props, true)
      val c = TestUtil.openDB(props)
      TestUtil.createTable(c, "testbatch", "pk INTEGER, col1 VARCHAR, col2 INTEGER")
      c.setAutoCommit(params.autoCommit == AutoCommit.YES)
      c
    ,
    teardown = c =>
      c.setAutoCommit(true)
      TestUtil.dropTable(c, "testbatch")
      c.close()
  )

  // Helper methods (duplicated from BatchExecuteTests since they're private there)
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

  private def simpleRewriteBatch(con: Connection, values: String, suffix: String): Unit =
    var pstmt: PreparedStatement = null
    try
      val clean = con.prepareStatement("truncate table testbatch")
      clean.execute()
      clean.close()

      pstmt = con.prepareStatement(s"INSERT INTO testbatch ${values}(?,?,?)$suffix")
      pstmt.setInt(1, 1)
      pstmt.setString(2, "a")
      pstmt.setInt(3, 2)
      pstmt.addBatch()
      pstmt.setInt(1, 3)
      pstmt.setString(2, "b")
      pstmt.setInt(3, 4)
      pstmt.addBatch()
      pstmt.setInt(1, 5)
      pstmt.setString(2, "c")
      pstmt.setInt(3, 6)
      pstmt.addBatch()
      assertSimpleInsertBatch(3, pstmt.executeBatch())
      TestUtil.assertNumberOfRows(con, "testbatch", 3, "3 rows inserted")
    finally
      TestUtil.closeQuietly(pstmt)

  private def getPreferQueryMode(con: Connection): PreferQueryMode =
    val pg = con.unwrap(classOf[org.postgresql.PGConnection])
    if pg != null then pg.getPreferQueryMode() else PreferQueryMode.EXTENDED

  private def testNBinds(con: Connection, nBinds: Int): Unit =
    var pstmt: PreparedStatement = null
    try
      val sb = new StringBuilder()
      sb.append("INSERT INTO testbatch(pk) VALUES (coalesce(?")
      for _ <- 0 until nBinds - 1 do
        sb.append(",?")
      sb.append("))")
      pstmt = con.prepareStatement(sb.toString())
      for k <- 0 until 2 do
        for i <- 1 to nBinds do
          pstmt.setInt(i, i + k * nBinds)
        pstmt.addBatch()
      val preferQueryMode = getPreferQueryMode(con)
      if nBinds * 2 <= 65535 || preferQueryMode == PreferQueryMode.SIMPLE then
        assertEquals(
          Arrays.toString(pstmt.executeBatch()),
          Arrays.toString(Array(Statement.SUCCESS_NO_INFO, Statement.SUCCESS_NO_INFO)),
          s"Insert with $nBinds binds should be rewritten into multi-value insert, so expecting Statement.SUCCESS_NO_INFO == -2")
      else
        assertEquals(
          Arrays.toString(pstmt.executeBatch()),
          Arrays.toString(Array(1, 1)),
          s"Insert with $nBinds binds can't be rewritten into multi-value insert since write format allows 65535 binds maximum, so expecting batch to be executed as individual statements")
    catch
      case be: BatchUpdateException =>
        var e: SQLException = be
        while true do
          val next = e.getNextException()
          if next == null then
            throw e
          next.printStackTrace()
          e = next
    finally
      TestUtil.closeQuietly(pstmt)

  for params <- allParams do
    val fix = fixture(params)
    val suffix = s" ($params)"

    fix.test(s"testBatchWithReWrittenRepeatedInsertStatementOptimizationEnabled$suffix") { con =>
      var pstmt: PreparedStatement = null
      try
        pstmt = con.prepareStatement("INSERT INTO testbatch VALUES (?,?)")
        pstmt.setInt(1, 1)
        pstmt.setInt(2, 2)
        pstmt.addBatch()
        pstmt.setInt(1, 3)
        pstmt.setInt(2, 4)
        pstmt.addBatch()
        pstmt.setInt(1, 5)
        pstmt.setInt(2, 6)
        pstmt.addBatch()
        assertSimpleInsertBatch(3, pstmt.executeBatch())
        TestUtil.assertNumberOfRows(con, "testbatch", 3, "3 rows inserted")

        // Reuse with different batch size
        pstmt.setInt(1, 1)
        pstmt.setInt(2, 2)
        pstmt.addBatch()
        pstmt.setInt(1, 3)
        pstmt.setInt(2, 4)
        pstmt.addBatch()
        pstmt.setInt(1, 5)
        pstmt.setInt(2, 6)
        pstmt.addBatch()
        pstmt.setInt(1, 7)
        pstmt.setInt(2, 8)
        pstmt.addBatch()
        assertSimpleInsertBatch(4, pstmt.executeBatch())
        TestUtil.assertNumberOfRows(con, "testbatch", 7, "3+4 rows inserted")

        pstmt.setInt(1, 1)
        pstmt.setInt(2, 2)
        pstmt.addBatch()
        pstmt.setInt(1, 3)
        pstmt.setInt(2, 4)
        pstmt.addBatch()
        pstmt.setInt(1, 5)
        pstmt.setInt(2, 6)
        pstmt.addBatch()
        pstmt.setInt(1, 7)
        pstmt.setInt(2, 8)
        pstmt.addBatch()
        assertSimpleInsertBatch(4, pstmt.executeBatch())
        TestUtil.assertNumberOfRows(con, "testbatch", 11, "3+4+4 rows inserted")
      finally
        TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"testBatchWithReWrittenBatchStatementWithFixedParameter$suffix") { con =>
      val odd = Array(
        "INSERT INTO testbatch VALUES (?, '1, (, $1234, a''n?d )' /*xxxx)*/, ?) -- xxx",
      )
      for s <- odd do
        var pstmt: PreparedStatement = null
        try
          pstmt = con.prepareStatement(s)
          pstmt.setInt(1, 1)
          pstmt.setInt(2, 2)
          pstmt.addBatch()
          pstmt.setInt(1, 3)
          pstmt.setInt(2, 4)
          pstmt.addBatch()
          pstmt.setInt(1, 5)
          pstmt.setInt(2, 6)
          pstmt.addBatch()
          assertSimpleInsertBatch(3, pstmt.executeBatch())
          TestUtil.assertNumberOfRows(con, "testbatch", 3, "3 rows inserted")
        finally
          TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"testBatchWithReWrittenBatchStatementWithFixedParametersOnly$suffix") { con =>
      val odd = Array(
        "INSERT INTO testbatch VALUES (9, '1, (, $1234, a''n?d )' /*xxxx)*/, 7) -- xxx",
      )
      for s <- odd do
        var pstmt: PreparedStatement = null
        try
          pstmt = con.prepareStatement(s)
          pstmt.addBatch()
          pstmt.addBatch()
          pstmt.addBatch()
          assertSimpleInsertBatch(3, pstmt.executeBatch())
          TestUtil.assertNumberOfRows(con, "testbatch", 3, "3 rows inserted")
        finally
          TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"testBatchWithReWrittenBatchStatementWithSemiColon$suffix") { con =>
      simpleRewriteBatch(con, "values", ";")
    }

    fix.test(s"testBatchWithReWrittenSpaceAfterValues$suffix") { con =>
      simpleRewriteBatch(con, "values ", "")
      simpleRewriteBatch(con, "values  ", "")
      simpleRewriteBatch(con, "values\t", "")
    }

    fix.test(s"testBatchWithReWrittenMixedCaseValues$suffix") { con =>
      simpleRewriteBatch(con, "vAlues", "")
      simpleRewriteBatch(con, "vaLUES", "")
      simpleRewriteBatch(con, "VALUES", "")
    }

    fix.test(s"testBindsInNestedParens$suffix") { con =>
      var pstmt: PreparedStatement = null
      try
        pstmt = con.prepareStatement("INSERT INTO testbatch VALUES ((?),((?)),?);")
        pstmt.setInt(1, 1)
        pstmt.setString(2, "a")
        pstmt.setInt(3, 2)
        pstmt.addBatch()
        pstmt.setInt(1, 3)
        pstmt.setString(2, "b")
        pstmt.setInt(3, 4)
        pstmt.addBatch()
        pstmt.setInt(1, 5)
        pstmt.setString(2, "c")
        pstmt.setInt(3, 6)
        pstmt.addBatch()
        assertSimpleInsertBatch(3, pstmt.executeBatch())
      finally
        TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"testMultiValues1bind$suffix") { con =>
      var pstmt: PreparedStatement = null
      try
        pstmt = con.prepareStatement("INSERT INTO testbatch (pk) VALUES (?), (?)")
        pstmt.setInt(1, 100)
        pstmt.setInt(2, 200)
        pstmt.addBatch()
        pstmt.setInt(1, 300)
        pstmt.setInt(2, 400)
        pstmt.addBatch()
        assertSimpleInsertBatch(2, pstmt.executeBatch())
      finally
        TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"testConsistentOutcome$suffix") { con =>
      var pstmt: PreparedStatement = null
      try
        pstmt = con.prepareStatement("INSERT INTO testbatch VALUES (?,?,?);")
        pstmt.setInt(1, 1)
        pstmt.setString(2, "a")
        pstmt.setInt(3, 2)
        pstmt.addBatch()
        assertSimpleInsertBatch(1, pstmt.executeBatch())

        pstmt.setInt(1, 1)
        pstmt.setString(2, "b")
        pstmt.setInt(3, 2)
        pstmt.addBatch()
        pstmt.setInt(1, 3)
        pstmt.setString(2, "c")
        pstmt.setInt(3, 4)
        pstmt.addBatch()
        assertSimpleInsertBatch(2, pstmt.executeBatch())

        pstmt.setInt(1, 1)
        pstmt.setString(2, "d")
        pstmt.setInt(3, 2)
        pstmt.addBatch()
        assertSimpleInsertBatch(1, pstmt.executeBatch())
      finally
        TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"testINSERTwithNamedColumnsNotBroken$suffix") { con =>
      var pstmt: PreparedStatement = null
      try
        pstmt = con.prepareStatement("INSERT INTO testbatch (pk, col1, col2) VALUES (?,?,?);")
        pstmt.setInt(1, 1)
        pstmt.setString(2, "a")
        pstmt.setInt(3, 2)
        pstmt.addBatch()
        assertSimpleInsertBatch(1, pstmt.executeBatch())
      finally
        TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"testMixedCaseInSeRtStatement$suffix") { con =>
      var pstmt: PreparedStatement = null
      try
        pstmt = con.prepareStatement("InSeRt INTO testbatch VALUES (?,?,?);")
        pstmt.setInt(1, 1)
        pstmt.setString(2, "a")
        pstmt.setInt(3, 2)
        pstmt.addBatch()
        pstmt.setInt(1, 3)
        pstmt.setString(2, "b")
        pstmt.setInt(3, 4)
        pstmt.addBatch()
        assertSimpleInsertBatch(2, pstmt.executeBatch())
      finally
        TestUtil.closeQuietly(pstmt)
    }

    fix.test(s"testReWriteDisabledForPlainBatch$suffix") { con =>
      var stmt: Statement = null
      try
        val plainCon = TestUtil.openDB(new Properties())
        try
          stmt = plainCon.createStatement()
          stmt.addBatch("INSERT INTO testbatch VALUES (100,'a',200);")
          stmt.addBatch("INSERT INTO testbatch VALUES (300,'b',400);")
          assertEquals(
            Arrays.toString(stmt.executeBatch()),
            Arrays.toString(Array(1, 1)),
            "Expected outcome not returned by batch execution. The driver" +
              " allowed re-write in combination with plain statements.")
        finally
          TestUtil.closeQuietly(stmt)
          TestUtil.closeDB(plainCon)
      catch
        case e: Exception => throw e
    }

    fix.test(s"test32767Binds$suffix") { con =>
      testNBinds(con, 32767)
    }

    fix.test(s"test32768Binds$suffix") { con =>
      testNBinds(con, 32768)
    }

    fix.test(s"test65535Binds$suffix") { con =>
      testNBinds(con, 65535)
    }

end BatchedInsertReWriteEnabledTests
