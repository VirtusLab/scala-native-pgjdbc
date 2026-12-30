/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.lang.management.ManagementFactory
import java.util.Properties

import org.postgresql.PGConnection
import org.postgresql.PGProperty
import org.postgresql.jdbc.PreferQueryMode

/**
 * Ported from pgjdbc's jdbc42/AdaptiveFetchSizeTest.java.
 * Integration tests for adaptive fetch process.
 */
class AdaptiveFetchSizeTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val table = "test_adaptive_fetch"
  private val columns = "value VARCHAR"

  private def checkIfFetchTestCanBePerformed(connection: Connection): Unit =
    val pgConnection = connection.unwrap(classOf[PGConnection])
    val preferQueryMode =
      if pgConnection == null then PreferQueryMode.EXTENDED
      else pgConnection.getPreferQueryMode()
    assume(
      preferQueryMode != PreferQueryMode.SIMPLE,
      "Fetching tests can't be performed in simple mode"
    )

  private def addStringWithSize(connection: Connection, size: Int): Unit =
    val sb = new StringBuilder(size + 2)
    sb.append("'")
    for i <- 0 until size do sb.append('H')
    sb.append("'")
    val insert = TestUtil.insertSQL(table, "value", sb.toString())
    TestUtil.execute(connection, insert)

  private def adaptiveFetchFixture(properties: Properties) = FunFixture[Connection](
    setup = _ =>
      val con = TestUtil.openDB(properties)
      checkIfFetchTestCanBePerformed(con)
      TestUtil.createTable(con, table, columns)
      con,
    teardown = con =>
      if con != null && !con.isClosed() then
        con.setAutoCommit(true)
        TestUtil.dropTable(con, table)
        TestUtil.closeDB(con)
  )

  // --- adaptiveFetching ---
  locally {
    val properties = new Properties()
    PGProperty.DEFAULT_ROW_FETCH_SIZE.set(properties, 4)
    PGProperty.MAX_RESULT_BUFFER.set(properties, "300")
    PGProperty.ADAPTIVE_FETCH.set(properties, true)

    val fix = adaptiveFetchFixture(properties)

    fix.test("adaptiveFetching") { con =>
      val startFetchSize = 4
      val expectedFirstSize = 8
      val expectedSecondSize = 7
      val expectedCounter = 50
      var resultCounter = 0

      for i <- 0 until expectedCounter do
        if i == 4 then addStringWithSize(con, 40)
        else addStringWithSize(con, 35)

      con.setAutoCommit(false)
      val statement = con.prepareStatement(s"SELECT * FROM $table")
      val resultSet = statement.executeQuery()

      for i <- 0 until 4 do
        resultSet.next()
        resultCounter += 1
        assertEquals(resultSet.getFetchSize(), startFetchSize)

      for i <- 0 until 8 do
        resultSet.next()
        resultCounter += 1
        assertEquals(resultSet.getFetchSize(), expectedFirstSize)

      while resultSet.next() do
        resultCounter += 1
        assertEquals(resultSet.getFetchSize(), expectedSecondSize)

      assertEquals(resultCounter, expectedCounter)

      resultSet.close()
      statement.close()
    }
  }

  // --- adaptiveFetchingWithMinimumSize ---
  locally {
    val properties = new Properties()
    PGProperty.DEFAULT_ROW_FETCH_SIZE.set(properties, 4)
    PGProperty.MAX_RESULT_BUFFER.set(properties, "300")
    PGProperty.ADAPTIVE_FETCH.set(properties, true)
    PGProperty.ADAPTIVE_FETCH_MINIMUM.set(properties, 10)

    val fix = adaptiveFetchFixture(properties)

    fix.test("adaptiveFetchingWithMinimumSize") { con =>
      val startFetchSize = 4
      val expectedSize = 10
      val expectedCounter = 50
      var resultCounter = 0

      for i <- 0 until expectedCounter do
        if i == 0 then addStringWithSize(con, 270)
        else addStringWithSize(con, 10)

      con.setAutoCommit(false)
      val statement = con.prepareStatement(s"SELECT * FROM $table")
      val resultSet = statement.executeQuery()

      for i <- 0 until 4 do
        resultSet.next()
        resultCounter += 1
        assertEquals(resultSet.getFetchSize(), startFetchSize)

      while resultSet.next() do
        resultCounter += 1
        assertEquals(resultSet.getFetchSize(), expectedSize)

      assertEquals(resultCounter, expectedCounter)

      resultSet.close()
      statement.close()
    }
  }

  // --- adaptiveFetchingWithMaximumSize ---
  locally {
    val properties = new Properties()
    PGProperty.DEFAULT_ROW_FETCH_SIZE.set(properties, 4)
    PGProperty.MAX_RESULT_BUFFER.set(properties, "300")
    PGProperty.ADAPTIVE_FETCH.set(properties, true)
    PGProperty.ADAPTIVE_FETCH_MAXIMUM.set(properties, 10)

    val fix = adaptiveFetchFixture(properties)

    fix.test("adaptiveFetchingWithMaximumSize") { con =>
      val startFetchSize = 4
      val expectedSize = 10
      val expectedCounter = 50
      var resultCounter = 0

      for i <- 0 until expectedCounter do
        if i < 4 then addStringWithSize(con, 10)
        else addStringWithSize(con, 30)

      con.setAutoCommit(false)
      val statement = con.prepareStatement(s"SELECT * FROM $table")
      val resultSet = statement.executeQuery()

      for i <- 0 until 4 do
        resultSet.next()
        resultCounter += 1
        assertEquals(resultSet.getFetchSize(), startFetchSize)

      while resultSet.next() do
        resultCounter += 1
        assertEquals(resultSet.getFetchSize(), expectedSize)

      assertEquals(resultCounter, expectedCounter)

      resultSet.close()
      statement.close()
    }
  }

  // --- adaptiveFetchingWithMoreData ---
  locally {
    val properties = new Properties()
    PGProperty.DEFAULT_ROW_FETCH_SIZE.set(properties, 4)
    PGProperty.MAX_RESULT_BUFFER.set(properties, "90p")
    PGProperty.ADAPTIVE_FETCH.set(properties, true)

    val fix = adaptiveFetchFixture(properties)

    fix.test("adaptiveFetchingWithMoreData") { con =>
      val startFetchSize = 4
      val expectedCounter = 1000
      var resultCounter = 0
      val expectedSize = (
        (0.90 * ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getMax()).toLong / 10
      ).toInt

      for i <- 0 until expectedCounter do
        addStringWithSize(con, 10)

      con.setAutoCommit(false)
      val statement = con.prepareStatement(s"SELECT * FROM $table")
      val resultSet = statement.executeQuery()

      for i <- 0 until 4 do
        resultSet.next()
        resultCounter += 1
        assertEquals(resultSet.getFetchSize(), startFetchSize)

      while resultSet.next() do
        resultCounter += 1
        assertEquals(resultSet.getFetchSize(), expectedSize)

      assertEquals(resultCounter, expectedCounter)

      resultSet.close()
      statement.close()
    }
  }
