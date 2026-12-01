/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, ResultSetMetaData, SQLException, Statement}

import org.postgresql.PGStatement
import org.postgresql.core.ServerVersion
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's GeneratedKeysTest.java.
 * Parameterized across ReturningInQuery x BinaryMode.
 */
class GeneratedKeysTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  enum ReturningInQuery(val columns: Array[String]):
    case A extends ReturningInQuery(Array("a"))
    case AB extends ReturningInQuery(Array("a", "b"))
    case STAR extends ReturningInQuery(Array("*"))
    case NO extends ReturningInQuery(Array.empty)

    def columnsReturned: Int =
      if columns.length == 1 && columns(0).charAt(0) == '*' then
        100500 // does not matter much, the meaning is "every possible column"
      else
        columns.length

    def getClause: String =
      if columnsReturned == 0 then ""
      else " returning " + columns.mkString(", ")

  case class Params(returningInQuery: ReturningInQuery, binaryMode: BinaryMode):
    override def toString: String = s"returning=$returningInQuery, binary=$binaryMode"

  private val allParams: List[Params] =
    for
      riq <- ReturningInQuery.values.toList
      bm <- List(BinaryMode.Regular, BinaryMode.Force)
    yield Params(riq, bm)

  private def genkeysFixture(params: Params) = FunFixture[Connection](
    setup = _ =>
      val props = params.binaryMode.connProps
      val c = TestUtil.openDB(props)
      TestUtil.createTempTable(c, "genkeys", "a serial, b varchar(5), c int")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "genkeys")
      c.close()
  )

  // --- Helpers ---

  private def assert1a2(rs: ResultSet, riq: ReturningInQuery): Unit =
    assert(rs.next())
    assertEquals(rs.getInt(1), 1)
    assertEquals(rs.getInt("a"), 1)
    if riq.columnsReturned >= 2 then
      assertEquals(rs.getString(2), "a")
      assertEquals(rs.getString("b"), "a")
    if riq.columnsReturned >= 3 then
      assertEquals(rs.getString(3), "2")
      assertEquals(rs.getInt("c"), 2)
    assert(!rs.next())

  private def assertCB1(rs: ResultSet, riq: ReturningInQuery, returningClause: String): Unit =
    val rsmd = rs.getMetaData
    val columnNames = (1 to rsmd.getColumnCount).map(rsmd.getColumnName).mkString(", ")
    riq match
      case ReturningInQuery.NO =>
        assertEquals(columnNames, "c, b",
          clue = "Two columns should be returned since returning clause was empty and {c, b} was requested via API")
        assertEquals(rs.getInt(1), 2)
        assertEquals(rs.getString(2), "a")
        assertEquals(rs.getInt("c"), 2)
        assertEquals(rs.getString("b"), "a")
      case ReturningInQuery.A =>
        assertEquals(columnNames, "a",
          clue = s"Just one column should be returned since returning clause was $returningClause")
        assertEquals(rs.getInt(1), 1)
        assertEquals(rs.getInt("a"), 1)
      case ReturningInQuery.AB =>
        assertEquals(columnNames, "a, b",
          clue = s"Two columns should be returned since returning clause was $returningClause")
        assertEquals(rs.getInt(1), 1)
        assertEquals(rs.getString(2), "a")
        assertEquals(rs.getInt("a"), 1)
        assertEquals(rs.getString("b"), "a")
      case ReturningInQuery.STAR =>
        assertEquals(columnNames, "a, b, c",
          clue = s"Three columns should be returned since returning clause was $returningClause")
        assertEquals(rs.getInt(1), 1)
        assertEquals(rs.getString(2), "a")
        assertEquals(rs.getInt(3), 2)
        assertEquals(rs.getInt("a"), 1)
        assertEquals(rs.getString("b"), "a")
        assertEquals(rs.getInt("c"), 2)

  private def assertCB2(rs: ResultSet, riq: ReturningInQuery, returningClause: String): Unit =
    riq match
      case ReturningInQuery.NO =>
        assertEquals(rs.getMetaData.getColumnCount, 2,
          clue = "Two columns should be returned since returning clause was empty and {c, b} was requested via API")
        assertEquals(rs.getInt(1), 4)
        assertEquals(rs.getString(2), "b")
      case ReturningInQuery.A =>
        assertEquals(rs.getMetaData.getColumnCount, 1,
          clue = s"Just one column should be returned since returning clause was $returningClause")
        assertEquals(rs.getInt(1), 2)
      case ReturningInQuery.AB =>
        assertEquals(rs.getMetaData.getColumnCount, 2,
          clue = s"Two columns should be returned since returning clause was $returningClause")
        assertEquals(rs.getInt(1), 2)
        assertEquals(rs.getString(2), "b")
      case ReturningInQuery.STAR =>
        assertEquals(rs.getMetaData.getColumnCount, 3,
          clue = s"Three columns should be returned since returning clause was $returningClause")
        assertEquals(rs.getInt(1), 2)
        assertEquals(rs.getString(2), "b")
        assertEquals(rs.getInt(3), 4)

  private def prepareSelect(con: Connection, riq: ReturningInQuery): PreparedStatement =
    val sql = "select c from genkeys"
    riq match
      case ReturningInQuery.NO =>
        con.prepareStatement(sql)
      case ReturningInQuery.STAR =>
        con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)
      case _ =>
        con.prepareStatement(sql, riq.columns)

  // --- Tests ---

  for params <- allParams do
    val riq = params.returningInQuery
    val returningClause = riq.getClause
    val suffix = s" [$params]"

    genkeysFixture(params).test(s"testGeneratedKeys$suffix") { con =>
      val stmt = con.createStatement()
      val count = stmt.executeUpdate(
        s"INSERT INTO genkeys VALUES (1, 'a', 2)$returningClause",
        Statement.RETURN_GENERATED_KEYS)
      assertEquals(count, 1)
      val rs = stmt.getGeneratedKeys
      assert1a2(rs, riq)
    }

    genkeysFixture(params).test(s"testStatementUpdateCount$suffix") { con =>
      val stmt = con.createStatement()
      stmt.executeUpdate(
        s"INSERT INTO genkeys VALUES (1, 'a', 2)$returningClause",
        Statement.RETURN_GENERATED_KEYS)
      assertEquals(stmt.getUpdateCount, 1)
      assertEquals(stmt.getResultSet, null)
      assert(!stmt.getMoreResults)
    }

    genkeysFixture(params).test(s"testCloseStatementClosesRS$suffix") { con =>
      val stmt = con.createStatement()
      stmt.executeUpdate(
        s"INSERT INTO genkeys VALUES (1, 'a', 2)$returningClause",
        Statement.RETURN_GENERATED_KEYS)
      val rs = stmt.getGeneratedKeys
      stmt.close()
      assert(rs.isClosed, "statement was closed, thus the resultset should be closed as well")
      try
        rs.next()
        fail("Can't operate on a closed result set.")
      catch
        case _: SQLException => // expected
    }

    genkeysFixture(params).test(s"testReturningWithTrailingSemicolon$suffix") { con =>
      val stmt = con.createStatement()
      val count = stmt.executeUpdate(
        s"INSERT INTO genkeys VALUES (1, 'a', 2)$returningClause; ",
        Statement.RETURN_GENERATED_KEYS)
      assertEquals(count, 1)
      val rs = stmt.getGeneratedKeys
      assert1a2(rs, riq)
    }

    genkeysFixture(params).test(s"testEmptyRSWithoutReturning$suffix") { con =>
      val stmt = con.createStatement()
      var expectedException = false
      try
        val count = stmt.executeUpdate(
          s"INSERT INTO genkeys VALUES (1, 'a', 2)$returningClause; ",
          Statement.NO_GENERATED_KEYS)
        assertEquals(count, 1)
        if riq.columnsReturned > 0 then
          fail("A result was returned when none was expected error should happen when executing executeUpdate('... returning ...')")
      catch
        case e: SQLException =>
          if riq.columnsReturned > 0 && "0100E" == e.getSQLState then
            expectedException = true // just as expected
          else
            throw e
      if !expectedException then
        val rs = stmt.getGeneratedKeys
        assert(!rs.next(), "Statement.NO_GENERATED_KEYS => stmt.getGeneratedKeys() should be empty")
    }

    genkeysFixture(params).test(s"testMultipleRows$suffix") { con =>
      val stmt = con.createStatement()
      val count = stmt.executeUpdate(
        s"INSERT INTO genkeys VALUES (1, 'a', 2), (2, 'b', 4)$returningClause; ",
        Array("c", "b"))
      assertEquals(count, 2)
      val rs = stmt.getGeneratedKeys
      assert(rs.next())
      assertCB1(rs, riq, returningClause)
      assert(rs.next())
      assertCB2(rs, riq, returningClause)
      assert(!rs.next())
    }

    genkeysFixture(params).test(s"testSerialWorks$suffix") { con =>
      val stmt = con.createStatement()
      val count = stmt.executeUpdate(
        s"INSERT/*fool parser*/ INTO genkeys (b,c) VALUES ('a', 2), ('b', 4)$returningClause; ",
        Array("a"))
      assertEquals(count, 2)
      val rs = stmt.getGeneratedKeys
      assert(rs.next())
      assertEquals(rs.getInt(1), 1)
      assert(rs.next())
      assertEquals(rs.getInt(1), 2)
      assert(!rs.next())
    }

    genkeysFixture(params).test(s"testUpdate$suffix") { con =>
      val stmt = con.createStatement()
      stmt.executeUpdate("INSERT INTO genkeys VALUES (1, 'a', 3)")
      stmt.executeUpdate("INSERT INTO genkeys VALUES (2, 'b', 4)")
      stmt.executeUpdate(
        s"UPDATE genkeys SET c=2 WHERE a = 1$returningClause",
        Array("c", "b"))
      val rs = stmt.getGeneratedKeys
      assert(rs.next())
      assertCB1(rs, riq, returningClause)
      assert(!rs.next())
    }

    genkeysFixture(params).test(s"testWithInsertInsert$suffix") { con =>
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_1))
      val stmt = con.createStatement()
      val count = stmt.executeUpdate(
        s"WITH x as (INSERT INTO genkeys (b,c) VALUES ('a', 2) returning c) insert into genkeys(a,b,c) VALUES (1, 'a', 2)$returningClause",
        Array("c", "b"))
      assertEquals(count, 1)
      val rs = stmt.getGeneratedKeys
      assert(rs.next())
      assertCB1(rs, riq, returningClause)
      assert(!rs.next())
    }

    genkeysFixture(params).test(s"testWithInsertSelect$suffix") { con =>
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_1))
      assume(riq != ReturningInQuery.NO)
      val stmt = con.createStatement()
      val count = stmt.executeUpdate(
        s"WITH x as (INSERT INTO genkeys(a,b,c) VALUES (1, 'a', 2) $returningClause) select * from x",
        Array("c", "b"))
      assertEquals(count, -1, clue = "rowcount")
      // TODO: should SELECT produce rows through getResultSet or getGeneratedKeys?
      val rs = stmt.getResultSet
      assert(rs.next())
      assertCB1(rs, riq, returningClause)
      assert(!rs.next())
    }

    genkeysFixture(params).test(s"testDelete$suffix") { con =>
      val stmt = con.createStatement()
      stmt.executeUpdate("INSERT INTO genkeys VALUES (1, 'a', 2)")
      stmt.executeUpdate("INSERT INTO genkeys VALUES (2, 'b', 4)")
      stmt.executeUpdate(
        s"DELETE FROM genkeys WHERE a = 1$returningClause",
        Array("c", "b"))
      val rs = stmt.getGeneratedKeys
      assert(rs.next())
      assertCB1(rs, riq, returningClause)
      assert(!rs.next())
    }

    genkeysFixture(params).test(s"testPSUpdate$suffix") { con =>
      val stmt = con.createStatement()
      stmt.executeUpdate("INSERT INTO genkeys VALUES (1, 'a', -3)")
      stmt.executeUpdate("INSERT INTO genkeys VALUES (2, 'b', 4)")
      stmt.close()

      val ps = con.prepareStatement(
        s"UPDATE genkeys SET c=? WHERE a = ?$returningClause",
        Array("c", "b"))
      ps.setInt(1, 2)
      ps.setInt(2, 1)
      assertEquals(ps.executeUpdate(), 1)
      val rs = ps.getGeneratedKeys
      assert(rs.next())
      assertCB1(rs, riq, returningClause)
      assert(!rs.next())
    }

    genkeysFixture(params).test(s"testPSDelete$suffix") { con =>
      val stmt = con.createStatement()
      stmt.executeUpdate("INSERT INTO genkeys VALUES (1, 'a', 2)")
      stmt.executeUpdate("INSERT INTO genkeys VALUES (2, 'b', 4)")
      stmt.close()

      val ps = con.prepareStatement(
        s"DELETE FROM genkeys WHERE a = ?$returningClause",
        Array("c", "b"))

      ps.setInt(1, 1)
      assertEquals(ps.executeUpdate(), 1)
      var rs = ps.getGeneratedKeys
      assert(rs.next())
      assertCB1(rs, riq, returningClause)
      assert(!rs.next())

      ps.setInt(1, 2)
      assertEquals(ps.executeUpdate(), 1)
      rs = ps.getGeneratedKeys
      assert(rs.next())
      assertCB2(rs, riq, returningClause)
      assert(!rs.next())
    }

    genkeysFixture(params).test(s"testGeneratedKeysCleared$suffix") { con =>
      val stmt = con.createStatement()
      stmt.executeUpdate(
        s"INSERT INTO genkeys VALUES (1, 'a', 2)$returningClause; ",
        Statement.RETURN_GENERATED_KEYS)
      val rs = stmt.getGeneratedKeys
      assert(rs.next())
      var expectedException = false
      try
        stmt.executeUpdate(s"INSERT INTO genkeys VALUES (2, 'b', 3)$returningClause")
        if riq.columnsReturned > 0 then
          fail("A result was returned when none was expected error should happen when executing executeUpdate('... returning ...')")
      catch
        case e: SQLException =>
          if riq.columnsReturned > 0 && "0100E" == e.getSQLState then
            expectedException = true // just as expected
          else
            throw e
      if !expectedException then
        val rs2 = stmt.getGeneratedKeys
        assert(!rs2.next())
    }

    genkeysFixture(params).test(s"testBatchGeneratedKeys$suffix") { con =>
      val ps = con.prepareStatement(
        s"INSERT INTO genkeys(c) VALUES (?)$returningClause",
        Statement.RETURN_GENERATED_KEYS)
      ps.setInt(1, 4)
      ps.addBatch()
      ps.setInt(1, 7)
      ps.addBatch()
      ps.executeBatch()
      val rs = ps.getGeneratedKeys
      assert(rs.next(), "getGeneratedKeys.next() should be non-empty")
      assertEquals(rs.getInt("a"), 1)
      assert(rs.next())
      assertEquals(rs.getInt("a"), 2)
      assert(!rs.next())
    }

    genkeysFixture(params).test(s"selectWithGeneratedKeysViaPreparedExecuteQuery$suffix") { con =>
      val ps = prepareSelect(con, riq)
      val rs = ps.executeQuery()
      assert(!rs.next(), "genkeys table is empty, thus rs.next() should return false")
      ps.close()
    }

    genkeysFixture(params).test(s"selectWithGeneratedKeysViaPreparedExecute$suffix") { con =>
      val ps = prepareSelect(con, riq)
      ps.execute()
      val rs = ps.getResultSet
      assert(!rs.next(), "genkeys table is empty, thus rs.next() should return false")
      ps.close()
    }

    genkeysFixture(params).test(s"selectWithGeneratedKeysViaNonPrepared$suffix") { con =>
      val s = con.createStatement()
      val sql = "select c from genkeys"
      val rs = riq match
        case ReturningInQuery.NO =>
          s.execute(sql)
          s.getResultSet
        case ReturningInQuery.STAR =>
          s.execute(sql, Statement.RETURN_GENERATED_KEYS)
          s.getResultSet
        case _ =>
          s.execute(sql, riq.columns)
          s.getResultSet
      assert(rs != null, "SELECT statement should return results via getResultSet, not getGeneratedKeys")
      assert(!rs.next(), "genkeys table is empty, thus rs.next() should return false")
      s.close()
    }

    genkeysFixture(params).test(s"breakDescribeOnFirstServerPreparedExecution$suffix") { con =>
      // Test code is adapted from https://github.com/pgjdbc/pgjdbc/issues/811#issuecomment-352468388
      val ps = con.prepareStatement(
        s"insert into genkeys(b) values(?)$returningClause",
        Statement.RETURN_GENERATED_KEYS)
      ps.setString(1, "TEST")

      // The below "prepareThreshold - 1" executions ensure that bind failure would happen
      // exactly on prepareThreshold execution (the first one when server flips to server-prepared)
      val prepareThreshold = ps.unwrap(classOf[PGStatement]).getPrepareThreshold()
      for i <- 0 until prepareThreshold - 1 do
        ps.executeUpdate()
      try
        // Send a value that's too long on the 5th request
        ps.setString(1, "TESTTESTTEST")
        ps.executeUpdate()
      catch
        case e: SQLException =>
          // Expected error: value too long for type character varying(5)
          if PSQLState.STRING_DATA_RIGHT_TRUNCATION.getState() != e.getSQLState then
            throw e
      // Send a valid value on the next request
      ps.setString(1, "TEST")
      ps.executeUpdate()
    }
