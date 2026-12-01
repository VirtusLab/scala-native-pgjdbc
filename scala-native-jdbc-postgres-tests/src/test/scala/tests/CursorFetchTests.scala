/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, SQLException, Statement}

import org.postgresql.PGConnection

/**
 * Ported from pgjdbc's jdbc2/CursorFetchTest.java.
 * Tests for using non-zero setFetchSize().
 * Parameterized across BinaryMode (Regular/Force).
 */
class CursorFetchTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  // --- Per-BinaryMode fixture ---
  private def fetchFixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB(binaryMode.connProps)
      TestUtil.createTable(c, "test_fetch", "value integer")
      c.setAutoCommit(false)
      c,
    teardown = c =>
      if !c.getAutoCommit() then c.rollback()
      c.setAutoCommit(true)
      TestUtil.dropTable(c, "test_fetch")
      TestUtil.closeDB(c)
  )

  private def createRows(con: Connection, count: Int): Unit =
    val stmt = con.prepareStatement("insert into test_fetch(value) values(?)")
    for i <- 0 until count do
      stmt.setInt(1, i)
      stmt.executeUpdate()
    stmt.close()

  for binaryMode <- BinaryMode.values do
    val prefix = s"[${binaryMode}] "
    val fix = fetchFixture(binaryMode)

    // --- testBasicFetch ---
    fix.test((prefix + "basicFetch - various fetch sizes")) { con =>
      createRows(con, 100)

      val stmt = con.prepareStatement("select * from test_fetch order by value")
      val testSizes = Array(0, 1, 49, 50, 51, 99, 100, 101)
      for testSize <- testSizes do
        stmt.setFetchSize(testSize)
        assertEquals(stmt.getFetchSize(), testSize)

        val rs = stmt.executeQuery()
        if !con.unwrap(classOf[PGConnection]).getAdaptiveFetch() then
          assertEquals(rs.getFetchSize(), testSize,
            "ResultSet.fetchSize should not change after query execution")

        var count = 0
        while rs.next() do
          assertEquals(rs.getInt(1), count, s"query value error with fetch size $testSize")
          count += 1

        assertEquals(count, 100, s"total query size error with fetch size $testSize")
    }

    // --- testScrollableFetch ---
    fix.test((prefix + "scrollableFetch - scrollable result set with various fetch sizes")) { con =>
      createRows(con, 100)

      val stmt = con.prepareStatement("select * from test_fetch order by value",
        ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)

      val testSizes = Array(0, 1, 49, 50, 51, 99, 100, 101)
      for testSize <- testSizes do
        stmt.setFetchSize(testSize)
        assertEquals(stmt.getFetchSize(), testSize)

        val rs = stmt.executeQuery()
        if !con.unwrap(classOf[PGConnection]).getAdaptiveFetch() then
          assertEquals(rs.getFetchSize(), testSize,
            "ResultSet.fetchSize should not change after query execution")

        for j <- 0 to 50 do
          assert(rs.next(), s"ran out of rows at position $j with fetch size $testSize")
          assertEquals(rs.getInt(1), j, s"query value error with fetch size $testSize")

        var position = 50
        for j <- 1 until 100 do
          for k <- 0 until j do
            if j % 2 == 0 then
              position += 1
              assert(rs.next(), s"ran out of rows doing a forward fetch on iteration $j/$k at position $position with fetch size $testSize")
            else
              position -= 1
              assert(rs.previous(), s"ran out of rows doing a reverse fetch on iteration $j/$k at position $position with fetch size $testSize")

            assertEquals(rs.getInt(1), position,
              s"query value error on iteration $j/$k with fetch size $testSize")
    }

    // --- testScrollableAbsoluteFetch ---
    fix.test((prefix + "scrollableAbsoluteFetch - absolute positioning with various fetch sizes")) { con =>
      createRows(con, 100)

      val stmt = con.prepareStatement("select * from test_fetch order by value",
        ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)

      val testSizes = Array(0, 1, 49, 50, 51, 99, 100, 101)
      for testSize <- testSizes do
        stmt.setFetchSize(testSize)
        assertEquals(stmt.getFetchSize(), testSize)

        val rs = stmt.executeQuery()
        if !con.unwrap(classOf[PGConnection]).getAdaptiveFetch() then
          assertEquals(rs.getFetchSize(), testSize,
            "ResultSet.fetchSize should not change after query execution")

        var position = 50
        assert(rs.absolute(position + 1),
          s"ran out of rows doing an absolute fetch at $position with fetch size $testSize")
        assertEquals(rs.getInt(1), position, s"query value error with fetch size $testSize")

        for j <- 1 until 100 do
          if j % 2 == 0 then
            position += j
          else
            position -= j

          assert(rs.absolute(position + 1),
            s"ran out of rows doing an absolute fetch at $position on iteration $j with fetchsize $testSize")
          assertEquals(rs.getInt(1), position, s"query value error with fetch size $testSize")
    }

    // --- testResultSetFetchSizeOne ---
    fix.test((prefix + "resultSetFetchSizeOne - fetchsize 0 then change to 50 after query")) { con =>
      createRows(con, 100)

      val stmt = con.prepareStatement("select * from test_fetch order by value")
      stmt.setFetchSize(0)
      val rs = stmt.executeQuery()
      rs.setFetchSize(50) // Should have no effect.

      var count = 0
      while rs.next() do
        assertEquals(rs.getInt(1), count)
        count += 1

      assertEquals(count, 100)
    }

    // --- testResultSetFetchSizeTwo ---
    fix.test((prefix + "resultSetFetchSizeTwo - fetchsize 25 then change to 0 after query")) { con =>
      createRows(con, 100)

      val stmt = con.prepareStatement("select * from test_fetch order by value")
      stmt.setFetchSize(25)
      val rs = stmt.executeQuery()
      rs.setFetchSize(0)

      var count = 0
      while rs.next() do
        assertEquals(rs.getInt(1), count)
        count += 1

      assertEquals(count, 100)
    }

    // --- testResultSetFetchSizeThree ---
    fix.test((prefix + "resultSetFetchSizeThree - fetchsize 25 then change to 50 after query")) { con =>
      createRows(con, 100)

      val stmt = con.prepareStatement("select * from test_fetch order by value")
      stmt.setFetchSize(25)
      val rs = stmt.executeQuery()
      rs.setFetchSize(50)

      var count = 0
      while rs.next() do
        assertEquals(rs.getInt(1), count)
        count += 1

      assertEquals(count, 100)
    }

    // --- testResultSetFetchSizeFour ---
    fix.test((prefix + "resultSetFetchSizeFour - fetchsize 50 then change to 25 after query")) { con =>
      createRows(con, 100)

      val stmt = con.prepareStatement("select * from test_fetch order by value")
      stmt.setFetchSize(50)
      val rs = stmt.executeQuery()
      rs.setFetchSize(25)

      var count = 0
      while rs.next() do
        assertEquals(rs.getInt(1), count)
        count += 1

      assertEquals(count, 100)
    }

    // --- testSingleRowResultPositioning ---
    fix.test((prefix + "singleRowResultPositioning - positioning with single row result")) { con =>
      createRows(con, 1)

      val sizes = Array(0, 1, 10)
      for size <- sizes do
        val stmt = con.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE)
        stmt.setFetchSize(size)

        val rs = stmt.executeQuery("select * from test_fetch order by value")

        var msg = s"before-first row positioning error with fetchsize=$size"
        assert(rs.isBeforeFirst(), msg)
        assert(!rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)
        assert(!rs.isLast(), msg)

        msg = s"row 1 positioning error with fetchsize=$size"
        assert(rs.next(), msg)

        assert(!rs.isBeforeFirst(), msg)
        assert(!rs.isAfterLast(), msg)
        assert(rs.isFirst(), msg)
        assert(rs.isLast(), msg)
        assertEquals(rs.getInt(1), 0, msg)

        msg = s"after-last row positioning error with fetchsize=$size"
        assert(!rs.next(), msg)

        assert(!rs.isBeforeFirst(), msg)
        assert(rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)
        assert(!rs.isLast(), msg)

        rs.close()
        stmt.close()
    }

    // --- testMultiRowResultPositioning ---
    fix.test((prefix + "multiRowResultPositioning - positioning with 100 row result")) { con =>
      createRows(con, 100)

      val sizes = Array(0, 1, 10, 100)
      for size <- sizes do
        val stmt = con.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE)
        stmt.setFetchSize(size)

        val rs = stmt.executeQuery("select * from test_fetch order by value")
        var msg = s"before-first row positioning error with fetchsize=$size"
        assert(rs.isBeforeFirst(), msg)
        assert(!rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)
        assert(!rs.isLast(), msg)

        for j <- 0 until 100 do
          msg = s"row $j positioning error with fetchsize=$size"
          assert(rs.next(), msg)
          assertEquals(rs.getInt(1), j, msg)

          assert(!rs.isBeforeFirst(), msg)
          assert(!rs.isAfterLast(), msg)
          if j == 0 then
            assert(rs.isFirst(), msg)
          else
            assert(!rs.isFirst(), msg)

          if j == 99 then
            assert(rs.isLast(), msg)
          else
            assert(!rs.isLast(), msg)

        msg = s"after-last row positioning error with fetchsize=$size"
        assert(!rs.next(), msg)

        assert(!rs.isBeforeFirst(), msg)
        assert(rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)
        assert(!rs.isLast(), msg)

        rs.close()
        stmt.close()
    }

    // --- testInsert ---
    fix.test((prefix + "insert - INSERT should not be transformed into cursor fetch")) { con =>
      val stmt = con.prepareStatement("insert into test_fetch(value) values(1)")
      stmt.setFetchSize(100) // Should be meaningless.
      stmt.executeUpdate()
    }

    // --- testMultistatement ---
    fix.test((prefix + "multistatement - multi-statement queries should not be transformed")) { con =>
      createRows(con, 100)
      val stmt = con.prepareStatement(
        "insert into test_fetch(value) values(100); select * from test_fetch order by value")
      stmt.setFetchSize(10)

      assert(!stmt.execute()) // INSERT
      assert(stmt.getMoreResults()) // SELECT
      val rs = stmt.getResultSet()
      var count = 0
      while rs.next() do
        assertEquals(rs.getInt(1), count)
        count += 1

      assertEquals(count, 101)
    }

    // --- testNoCursorWithAutoCommit ---
    fix.test((prefix + "noCursorWithAutoCommit - cursor not used with autocommit on")) { con =>
      createRows(con, 10)
      con.setAutoCommit(true)
      val stmt = con.createStatement()
      stmt.setFetchSize(3)
      val rs = stmt.executeQuery("SELECT * FROM test_fetch ORDER BY value")
      var count = 0
      while rs.next() do
        assertEquals(rs.getInt(1), count)
        count += 1

      assertEquals(count, 10)
    }

    // --- testGetRow ---
    fix.test((prefix + "getRow - getRow returns correct row number with fetch size")) { con =>
      val stmt = con.createStatement()
      stmt.setFetchSize(1)
      val rs = stmt.executeQuery("SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3")
      var count = 0
      while rs.next() do
        count += 1
        assertEquals(rs.getInt(1), count)
        assertEquals(rs.getRow(), count)
      assertEquals(count, 3)
    }

    // --- testRowResultPositioningWithoutIsLast ---
    fix.test((prefix + "rowResultPositioningWithoutIsLast - positioning without isLast")) { con =>
      val rowCount = 4
      createRows(con, rowCount)

      val sizes = Array(1, 2, 3, 4, 5)
      for size <- sizes do
        val stmt = con.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE)
        stmt.setFetchSize(size)

        val rs = stmt.executeQuery("select * from test_fetch order by value")
        var msg = s"before-first row positioning error with fetchsize=$size"
        assert(rs.isBeforeFirst(), msg)
        assert(!rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)

        for j <- 0 until rowCount do
          msg = s"row $j positioning error with fetchsize=$size"
          assert(rs.next(), msg)
          assertEquals(rs.getInt(1), j, msg)

          assert(!rs.isBeforeFirst(), msg)
          assert(!rs.isAfterLast(), msg)
          if j == 0 then
            assert(rs.isFirst(), msg)
          else
            assert(!rs.isFirst(), msg)

        msg = s"after-last row positioning error with fetchsize=$size"
        assert(!rs.next(), msg)

        assert(!rs.isBeforeFirst(), msg)
        assert(rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)
        assert(!rs.isLast(), msg)

        rs.close()
        stmt.close()
    }

    // --- testNoRowResultPositioning ---
    fix.test((prefix + "noRowResultPositioning - empty result set positioning")) { con =>
      val sizes = Array(0, 1, 50, 100)
      for size <- sizes do
        val stmt = con.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE)
        stmt.setFetchSize(size)

        val rs = stmt.executeQuery("select * from test_fetch order by value")
        val msg = s"no row (empty resultset) positioning error with fetchsize=$size"
        assert(!rs.isBeforeFirst(), msg)
        assert(!rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)
        assert(!rs.isLast(), msg)

        assert(!rs.next(), msg)
        assert(!rs.isBeforeFirst(), msg)
        assert(!rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)
        assert(!rs.isLast(), msg)

        rs.close()
        stmt.close()
    }

    // --- testScrollableNoRowResultPositioning ---
    fix.test((prefix + "scrollableNoRowResultPositioning - empty scrollable result set positioning")) { con =>
      val sizes = Array(0, 1, 50, 100)
      for size <- sizes do
        val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
        stmt.setFetchSize(size)

        val rs = stmt.executeQuery("select * from test_fetch order by value")
        val msg = s"no row (empty resultset) positioning error with fetchsize=$size"
        assert(!rs.isBeforeFirst(), msg)
        assert(!rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)
        assert(!rs.isLast(), msg)

        assert(!rs.first(), msg)
        assert(!rs.isBeforeFirst(), msg)
        assert(!rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)
        assert(!rs.isLast(), msg)

        assert(!rs.next(), msg)
        assert(!rs.isBeforeFirst(), msg)
        assert(!rs.isAfterLast(), msg)
        assert(!rs.isFirst(), msg)
        assert(!rs.isLast(), msg)

        rs.close()
        stmt.close()
    }

  // end for binaryMode
