/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.Properties

import org.postgresql.PGProperty
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's LargeCountJdbc42Test.java.
 * Test methods with small counts that return long and failure scenarios.
 * Parameterized across BinaryMode (Regular/Force) and insertRewrite (true/false).
 */
class LargeCountJdbc42Tests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  for
    binaryMode <- List(BinaryMode.Regular, BinaryMode.Force)
    insertRewrite <- List(false, true)
  do
    val suffix = s"(binary=$binaryMode, rewrite=$insertRewrite)"

    val fixture = FunFixture[Connection](
      setup = _ =>
        val props = binaryMode.connProps
        PGProperty.REWRITE_BATCHED_INSERTS.set(props, insertRewrite)
        val c = TestUtil.openDB(props)
        TestUtil.createTempTable(c, "largetable", "a boolean")
        c
      ,
      teardown = c =>
        TestUtil.dropTable(c, "largetable")
        TestUtil.closeDB(c)
    )

    // ********************* EXECUTE LARGE UPDATES *********************

    // testExecuteLargeUpdateBIG is @Disabled in pgjdbc ("This is the big and SLOW test")
    // Skipped here as well — it inserts Integer.MAX_VALUE + 110 rows.

    fixture.test(s"testExecuteLargeUpdateStatementSMALL $suffix") { con =>
      val stmt = con.createStatement()
      try
        val count = stmt.executeLargeUpdate(
          "insert into largetable select true from generate_series(1, 1010)"
        )
        val expected = 1010L
        assertEquals(count, expected, "Small long return 1010L")
      finally stmt.close()
    }

    fixture.test(s"testExecuteLargeUpdatePreparedStatementSMALL $suffix") { con =>
      val stmt = con.prepareStatement(
        "insert into largetable select true from generate_series(?, ?)"
      )
      try
        stmt.setLong(1, 1)
        stmt.setLong(2, 1010L)
        val count = stmt.executeLargeUpdate()
        val expected = 1010L
        assertEquals(count, expected, "Small long return 1010L")
      finally stmt.close()
    }

    fixture.test(s"testGetLargeUpdateCountStatementSMALL $suffix") { con =>
      val stmt = con.createStatement()
      try
        val isResult = stmt.execute(
          "insert into largetable select true from generate_series(1, 1010)"
        )
        assert(!isResult, "False if it is an update count or there are no results")
        val count = stmt.getLargeUpdateCount()
        val expected = 1010L
        assertEquals(count, expected, "Small long return 1010L")
      finally stmt.close()
    }

    fixture.test(s"testGetLargeUpdateCountPreparedStatementSMALL $suffix") { con =>
      val stmt = con.prepareStatement(
        "insert into largetable select true from generate_series(?, ?)"
      )
      try
        stmt.setInt(1, 1)
        stmt.setInt(2, 1010)
        val isResult = stmt.execute()
        assert(!isResult, "False if it is an update count or there are no results")
        val count = stmt.getLargeUpdateCount()
        val expected = 1010L
        assertEquals(count, expected, "Small long return 1010L")
      finally stmt.close()
    }

    fixture.test(s"testExecuteLargeUpdateStatementSELECT $suffix") { con =>
      val stmt = con.createStatement()
      try
        val count = stmt.executeLargeUpdate("select true from generate_series(1, 5)")
        fail("A result was returned when none was expected. Returned: " + count)
      catch
        case e: SQLException =>
          assertEquals(e.getSQLState(), PSQLState.TOO_MANY_RESULTS.getState())
      finally stmt.close()
    }

    fixture.test(s"testExecuteLargeUpdatePreparedStatementSELECT $suffix") { con =>
      val stmt = con.prepareStatement("select true from generate_series(?, ?)")
      try
        stmt.setLong(1, 1)
        stmt.setLong(2, 5L)
        val count = stmt.executeLargeUpdate()
        fail("A result was returned when none was expected. Returned: " + count)
      catch
        case e: SQLException =>
          assertEquals(e.getSQLState(), PSQLState.TOO_MANY_RESULTS.getState())
      finally stmt.close()
    }

    fixture.test(s"testGetLargeUpdateCountStatementSELECT $suffix") { con =>
      val stmt = con.createStatement()
      try
        val isResult = stmt.execute("select true from generate_series(1, 5)")
        assert(isResult, "True since this is a SELECT")
        val count = stmt.getLargeUpdateCount()
        val expected = -1L
        assertEquals(count, expected, "-1 if the current result is a ResultSet object")
      finally stmt.close()
    }

    fixture.test(s"testGetLargeUpdateCountPreparedStatementSELECT $suffix") { con =>
      val stmt = con.prepareStatement("select true from generate_series(?, ?)")
      try
        stmt.setLong(1, 1)
        stmt.setLong(2, 5L)
        val isResult = stmt.execute()
        assert(isResult, "True since this is a SELECT")
        val count = stmt.getLargeUpdateCount()
        val expected = -1L
        assertEquals(count, expected, "-1 if the current result is a ResultSet object")
      finally stmt.close()
    }

    // ********************* BATCH LARGE UPDATES *********************

    // testExecuteLargeBatchStatementBIG is @Disabled in pgjdbc ("This is the big and SLOW test")
    // Skipped here as well — it inserts 3 billion rows in a batch.

    fixture.test(s"testExecuteLargeBatchStatementSMALL $suffix") { con =>
      val stmt = con.createStatement()
      try
        stmt.addBatch("insert into largetable(a) select true")   // statement one
        stmt.addBatch("insert into largetable select false")      // statement two
        stmt.addBatch("insert into largetable(a) values(true)")   // statement three
        stmt.addBatch("insert into largetable values(false)")     // statement four
        val actual = stmt.executeLargeBatch()
        assertEquals(actual.toList, List(1L, 1L, 1L, 1L), "Rows inserted via 4 batch")
      finally stmt.close()
    }

    fixture.test(s"testExecuteLargePreparedStatementStatementSMALL $suffix") { con =>
      val stmt = con.prepareStatement(
        "insert into largetable select true from generate_series(?, ?)"
      )
      try
        stmt.setInt(1, 1)
        stmt.setInt(2, 200)
        stmt.addBatch() // statement one
        stmt.setInt(1, 1)
        stmt.setInt(2, 100)
        stmt.addBatch() // statement two
        stmt.setInt(1, 1)
        stmt.setInt(2, 50)
        stmt.addBatch() // statement three
        stmt.addBatch() // statement four, same parms as three
        val actual = stmt.executeLargeBatch()
        assertEquals(actual.toList, List(200L, 100L, 50L, 50L), "Rows inserted via 4 batch")
      finally stmt.close()
    }

    fixture.test(s"testExecuteLargePreparedStatementStatementLoopSMALL $suffix") { con =>
      val loop = scala.Array(200L, 100L, 50L, 300L, 20L, 60L, 2L, 4L, 8L, 16L, 32L, 64L, 128L, 256L, 512L, 1024L, 2048L, 4096L)
      val stmt = con.prepareStatement(
        "insert into largetable select true from generate_series(?, ?)"
      )
      try
        for i <- loop do
          stmt.setInt(1, 1)
          stmt.setLong(2, i)
          stmt.addBatch()
        val actual = stmt.executeLargeBatch()
        assertEquals(actual.toList, loop.toList, "Rows inserted via batch")
      finally stmt.close()
    }

    fixture.test(s"testExecuteLargeBatchValuesInsertSMALL $suffix") { con =>
      val loop = scala.Array(true, false, true, false, false, false, true, true, true, true, false, true)
      val stmt = con.prepareStatement("insert into largetable values(?)")
      try
        for i <- loop do
          stmt.setBoolean(1, i)
          stmt.addBatch()
        val actual = stmt.executeLargeBatch()
        assertEquals(actual.length, loop.length, "Rows inserted via batch")
        for i <- actual do
          if insertRewrite then
            assertEquals(i, Statement.SUCCESS_NO_INFO.toLong)
          else
            assertEquals(i, 1L)
      finally stmt.close()
    }

    fixture.test(s"testNullExecuteLargeBatchStatement $suffix") { con =>
      val stmt = con.createStatement()
      try
        val actual = stmt.executeLargeBatch()
        assertEquals(actual.toList, List.empty[Long], "addBatch() not called batchStatements is null")
      finally stmt.close()
    }

    fixture.test(s"testEmptyExecuteLargeBatchStatement $suffix") { con =>
      val stmt = con.createStatement()
      try
        stmt.addBatch("")
        stmt.clearBatch()
        val actual = stmt.executeLargeBatch()
        assertEquals(actual.toList, List.empty[Long], "clearBatch() called, batchStatements.isEmpty()")
      finally stmt.close()
    }

    fixture.test(s"testNullExecuteLargeBatchPreparedStatement $suffix") { con =>
      val stmt = con.prepareStatement("")
      try
        val actual = stmt.executeLargeBatch()
        assertEquals(actual.toList, List.empty[Long], "addBatch() not called batchStatements is null")
      finally stmt.close()
    }

    fixture.test(s"testEmptyExecuteLargeBatchPreparedStatement $suffix") { con =>
      val stmt = con.prepareStatement("")
      try
        stmt.addBatch()
        stmt.clearBatch()
        val actual = stmt.executeLargeBatch()
        assertEquals(actual.toList, List.empty[Long], "clearBatch() called, batchStatements.isEmpty()")
      finally stmt.close()
    }
