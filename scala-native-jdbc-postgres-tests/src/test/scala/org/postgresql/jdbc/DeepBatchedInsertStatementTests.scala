/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.PGProperty
import org.postgresql.core.{ParameterList, Query}
import org.postgresql.core.v3.{BatchedQuery, SimpleQueryTestAccess}

import tests.{BinaryMode, TestUtil}

import java.sql.{Connection, Date, SQLException, Statement}
import java.util.{ArrayList, Arrays}

/**
 * Ported from pgjdbc's jdbc/DeepBatchedInsertStatementTest.java.
 *
 * This object tests the internals of the BatchedStatementDecorator during
 * execution. Rather than rely on testing at the jdbc api layer.
 * on.
 *
 * In package org.postgresql.jdbc like pgjdbc's test: it reads PgStatement's protected
 * batchStatements / batchParameters and calls transformQueriesAndParameters().
 */
class DeepBatchedInsertStatementTests extends munit.FunSuite:

  /*
   * Set up the fixture for this testcase: a connection to a database with a
   * table for this test.
   */
  private val conn = FunFixture[Connection](
    setup = _ =>
      // updateProperties: REWRITE_BATCHED_INSERTS=true and forceBinary(props)
      val props = BinaryMode.Force.connProps
      PGProperty.REWRITE_BATCHED_INSERTS.set(props, true)
      val con = TestUtil.openDB(props)
      val stmt = con.createStatement()

      /*
       * Drop the test table if it already exists for some reason. It is not an
       * error if it doesn't exist.
       */
      TestUtil.createTable(con, "testbatch", "pk INTEGER, col1 INTEGER")
      TestUtil.createTable(con, "testunspecified", "pk INTEGER, bday TIMESTAMP")

      stmt.executeUpdate("INSERT INTO testbatch VALUES (1, 0)")
      stmt.close()

      /*
       * Generally recommended with batch updates. By default we run all tests in
       * this test case with autoCommit disabled.
       */
      con.setAutoCommit(false)
      con
    ,
    // Tear down the fixture for this test case.
    teardown = con =>
      TestUtil.dropTable(con, "testbatch")
      TestUtil.dropTable(con, "testunspecified")
      TestUtil.closeDB(con)
  )

  // pgjdbc: BatchExecuteTest.assertSimpleInsertBatch / assertBatchResult (public static there)
  private def assertSimpleInsertBatch(n: Int, actual: Array[Int]): Unit =
    val expected = new Array[Int](n)
    Arrays.fill(expected, 1)
    assertBatchResult(s"$n addBatch, 1 row each", expected, actual)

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

  conn.test("testDeepInternalsBatchedQueryDecorator") { con =>
    var pstmt: PgPreparedStatement = null
    try
      pstmt = con.prepareStatement("INSERT INTO testbatch VALUES (?,?)").asInstanceOf[PgPreparedStatement]

      pstmt.setInt(1, 1)
      pstmt.setInt(2, 2)
      pstmt.addBatch() // initial pass
      pstmt.setInt(1, 3)
      pstmt.setInt(2, 4)
      pstmt.addBatch() // preparedQuery should be wrapped

      var bqds: Array[BatchedQuery] = null
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 2)

      pstmt.setInt(1, 5)
      pstmt.setInt(2, 6)
      pstmt.addBatch()

      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 3)

      assertSimpleInsertBatch(3, pstmt.executeBatch())
      bqds = transformBQD(pstmt)

      assertEquals(getBatchSize(bqds), 0)

      pstmt.setInt(1, 1)
      pstmt.setInt(2, 2)
      pstmt.addBatch()

      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 1)

      pstmt.setInt(1, 3)
      pstmt.setInt(2, 4)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 2)

      pstmt.setInt(1, 5)
      pstmt.setInt(2, 6)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 3)

      assertSimpleInsertBatch(3, pstmt.executeBatch())

      pstmt.setInt(1, 1)
      pstmt.setInt(2, 2)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 1)
      pstmt.setInt(1, 3)
      pstmt.setInt(2, 4)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 2)

      pstmt.setInt(1, 5)
      pstmt.setInt(2, 6)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 3)

      pstmt.setInt(1, 7)
      pstmt.setInt(2, 8)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 4)

      assertSimpleInsertBatch(4, pstmt.executeBatch())

      pstmt.setInt(1, 1)
      pstmt.setInt(2, 2)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 1)
      pstmt.setInt(1, 3)
      pstmt.setInt(2, 4)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 2)

      pstmt.setInt(1, 5)
      pstmt.setInt(2, 6)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 3)

      assertSimpleInsertBatch(3, pstmt.executeBatch())

      pstmt.setInt(1, 1)
      pstmt.setInt(2, 2)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 1)
      pstmt.setInt(1, 3)
      pstmt.setInt(2, 4)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 2)

      pstmt.setInt(1, 5)
      pstmt.setInt(2, 6)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 3)

      assertSimpleInsertBatch(3, pstmt.executeBatch())

      pstmt.setInt(1, 1)
      pstmt.setInt(2, 2)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 1)
      pstmt.setInt(1, 3)
      pstmt.setInt(2, 4)
      pstmt.addBatch()
      bqds = transformBQD(pstmt)
      assertEquals(getBatchSize(bqds), 2)

      assertSimpleInsertBatch(2, pstmt.executeBatch())
    finally
      TestUtil.closeQuietly(pstmt)
  }

  /**
   *
   */
  conn.test("testUnspecifiedParameterType") { con =>
    var pstmt: PgPreparedStatement = null
    try
      pstmt = con
        .prepareStatement("INSERT INTO testunspecified VALUES (?,?)")
        .asInstanceOf[PgPreparedStatement]

      pstmt.setInt(1, 1)
      pstmt.setDate(2, new Date(1))
      pstmt.addBatch()

      pstmt.setInt(1, 2)
      pstmt.setDate(2, new Date(2))
      pstmt.addBatch()

      assertSimpleInsertBatch(2, pstmt.executeBatch())

      pstmt.setInt(1, 1)
      pstmt.setDate(2, new Date(3))
      pstmt.addBatch()
      pstmt.setInt(1, 2)
      pstmt.setDate(2, new Date(4))
      pstmt.addBatch()

      assertSimpleInsertBatch(2, pstmt.executeBatch())
    finally
      TestUtil.closeQuietly(pstmt)
  }

  /**
   * Test to check the statement can provide the necessary number of prepared
   * type fields. This is after running with a batch size of 1.
   */
  conn.test("testVaryingTypeCounts") { con =>
    var pstmt: PgPreparedStatement = null
    try
      pstmt = con.prepareStatement("INSERT INTO testunspecified VALUES (?,?)").asInstanceOf[PgPreparedStatement]
      pstmt.setInt(1, 1)
      pstmt.setDate(2, new Date(1))
      pstmt.addBatch()

      assertSimpleInsertBatch(1, pstmt.executeBatch())
      pstmt.setInt(1, 1)
      pstmt.setDate(2, new Date(2))
      pstmt.addBatch()
      pstmt.setInt(1, 2)
      pstmt.setDate(2, new Date(3))
      pstmt.addBatch()

      pstmt.setInt(1, 3)
      pstmt.setDate(2, new Date(4))
      pstmt.addBatch()
      pstmt.setInt(1, 4)
      pstmt.setDate(2, new Date(5))
      pstmt.addBatch()

      assertSimpleInsertBatch(4, pstmt.executeBatch())
    finally
      TestUtil.closeQuietly(pstmt)
  }

  /**
   * This method triggers the transformation of single batches to multi batches.
   *
   * @param ps PgPreparedStatement statement that will contain the field
   * @return BatchedQueryDecorator[] queries after conversion
   */
  private def transformBQD(ps: PgPreparedStatement): Array[BatchedQuery] =
    // We store collections that get replace on the statement
    val batchStatements: ArrayList[Query] = ps.batchStatements
    val batchParameters: ArrayList[ParameterList] = ps.batchParameters
    ps.transformQueriesAndParameters()
    val bqds = ps.batchStatements.toArray(new Array[BatchedQuery](0))
    // Restore collections on the statement.
    ps.batchStatements = batchStatements
    ps.batchParameters = batchParameters
    bqds

  /**
   * Get the total batch size of multi batches.
   *
   * @param bqds the converted queries
   * @return the total batch size
   */
  private def getBatchSize(bqds: Array[BatchedQuery]): Int =
    var total = 0
    for bqd <- bqds do
      total += bqd.getBatchSize()
    total

  /**
   * Access the encoded statement name field.
   * Again using reflection to gain access to a private field member
   * @param bqd BatchedQueryDecorator object on which field is present
   * @return byte[] array of bytes that represent the statement name
   *     when encoded
   * @throws Exception fault raised if access to field not possible
   */
  // Scala Native: pgjdbc calls the package-private SimpleQuery.getEncodedStatementName() by reflection
  // (Class.forName(...).getDeclaredMethod(...).invoke(bqd)); there is no Method.invoke, so it goes
  // through SimpleQueryTestAccess, which lives in org.postgresql.core.v3 in the test tree.
  // Unused in pgjdbc too.
  @throws[Exception]
  private def getEncodedStatementName(bqd: BatchedQuery): Array[Byte] | Null =
    SimpleQueryTestAccess.getEncodedStatementName(bqd)
