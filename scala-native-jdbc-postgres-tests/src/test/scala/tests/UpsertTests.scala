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
import java.util.{Arrays, Properties}

import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion

/** Ported from pgjdbc's UpsertTest.java. */
class UpsertTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  // --- Parameterization: BinaryMode x ReWriteBatchedInserts ---
  case class UpsertParams(binaryMode: BinaryMode, insertRewrite: Boolean):
    override def toString: String = s"binary=$binaryMode, insertRewrite=$insertRewrite"

  private val allParams: List[UpsertParams] =
    for
      mode <- List(BinaryMode.Regular, BinaryMode.Force)
      rewrite <- List(false, true)
    yield UpsertParams(mode, rewrite)

  // --- Fixture ---
  private def upsertFixture(params: UpsertParams) = FunFixture[Connection](
    setup = _ =>
      val props = params.binaryMode.connProps
      PGProperty.REWRITE_BATCHED_INSERTS.set(props, params.insertRewrite)
      val c = TestUtil.openDB(props)
      assume(TestUtil.haveMinimumServerVersion(c, ServerVersion.v9_5),
        "upsert tests require PostgreSQL 9.5+")
      TestUtil.createTempTable(c, "test_statement", "i int primary key, t varchar(5)")
      val stmt = c.createStatement()
      stmt.executeUpdate("INSERT INTO test_statement(i, t) VALUES (42, '42')")
      stmt.close()
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "test_statement")
      c.close()
  )

  // --- Helpers (duplicated from BatchExecuteTests since they're private there) ---
  private def executeUpdate(con: Connection, sql: String): Int =
    val ps = con.prepareStatement(sql)
    val count = ps.executeUpdate()
    ps.close()
    count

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
    val fix = upsertFixture(params)
    val suffix = s" ($params)"

    fix.test(s"upsertDoNothingConflict$suffix") { con =>
      val count = executeUpdate(con,
        "INSERT INTO test_statement(i, t) VALUES (42, '42') ON CONFLICT DO NOTHING")
      assertEquals(count, 0,
        "insert on CONFLICT DO NOTHING should report 0 modified rows on CONFLICT")
    }

    fix.test(s"upsertDoNothingNoConflict$suffix") { con =>
      val count = executeUpdate(con,
        "INSERT INTO test_statement(i, t) VALUES (43, '43') ON CONFLICT DO NOTHING")
      assertEquals(count, 1,
        "insert on conflict DO NOTHING should report 1 modified row on plain insert")
    }

    fix.test(s"upsertDoUpdateConflict$suffix") { con =>
      val count = executeUpdate(con,
        "INSERT INTO test_statement(i, t) VALUES (42, '42') ON CONFLICT(i) DO UPDATE SET t='43'")
      assertEquals(count, 1,
        "insert ON CONFLICT DO UPDATE should report 1 modified row on CONFLICT")
    }

    fix.test(s"upsertDoUpdateNoConflict$suffix") { con =>
      val count = executeUpdate(con,
        "INSERT INTO test_statement(i, t) VALUES (43, '43') ON CONFLICT(i) DO UPDATE SET t='43'")
      assertEquals(count, 1,
        "insert on conflict do update should report 1 modified row on plain insert")
    }

    fix.test(s"singleValuedUpsertBatch$suffix") { con =>
      var ps: PreparedStatement = null
      try
        ps = con.prepareStatement(
          "insert into test_statement(i, t) values (?,?) ON CONFLICT (i) DO NOTHING")
        ps.setInt(1, 50)
        ps.setString(2, "50")
        ps.addBatch()
        ps.setInt(1, 53)
        ps.setString(2, "53")
        ps.addBatch()
        val actual = ps.executeBatch()
        assertSimpleInsertBatch(2, actual)
      finally
        TestUtil.closeQuietly(ps)
    }

    fix.test(s"multiValuedUpsertBatch$suffix") { con =>
      var ps: PreparedStatement = null
      try
        ps = con.prepareStatement(
          "insert into test_statement(i, t) values (?,?),(?,?) ON CONFLICT (i) DO NOTHING")
        ps.setInt(1, 50)
        ps.setString(2, "50")
        ps.setInt(3, 51)
        ps.setString(4, "51")
        ps.addBatch()
        ps.setInt(1, 52)
        ps.setString(2, "52")
        ps.setInt(3, 53)
        ps.setString(4, "53")
        ps.addBatch()
        val actual = ps.executeBatch()

        assertBatchResult("2 batched rows, 2-values each", Array(2, 2), actual)

        val st = con.createStatement()
        val rs = st.executeQuery("select count(*) from test_statement where i between 50 and 53")
        rs.next()
        assertEquals(rs.getInt(1), 4, "test_statement should have 4 rows with 'i' of 50..53")
      finally
        TestUtil.closeQuietly(ps)
    }

    fix.test(s"singleValuedUpsertUpdateBatch$suffix") { con =>
      var ps: PreparedStatement = null
      try
        ps = con.prepareStatement(
          "insert into test_statement(i, t) values (?,?) ON CONFLICT (i) DO update set t=?")
        ps.setInt(1, 50)
        ps.setString(2, "50U")
        ps.setString(3, "50U")
        ps.addBatch()
        ps.setInt(1, 53)
        ps.setString(2, "53U")
        ps.setString(3, "53U")
        ps.addBatch()
        val actual = ps.executeBatch()
        assertSimpleInsertBatch(2, actual)
      finally
        TestUtil.closeQuietly(ps)
    }

    fix.test(s"singleValuedUpsertUpdateConstantBatch$suffix") { con =>
      var ps: PreparedStatement = null
      try
        // For reWriteBatchedInserts=YES the following is expected
        // FE=> Parse(stmt=null,query="insert into test_statement(i, t) values ($1,$2),($3,$4) ON CONFLICT (i) DO update set t='DEF'",oids={23,1043,23,1043})
        ps = con.prepareStatement(
          "insert into test_statement(i, t) values (?,?) ON CONFLICT (i) DO update set t='DEF'")
        ps.setInt(1, 50)
        ps.setString(2, "50")
        ps.addBatch()
        ps.setInt(1, 53)
        ps.setString(2, "53")
        ps.addBatch()
        val actual = ps.executeBatch()
        assertSimpleInsertBatch(2, actual)
      finally
        TestUtil.closeQuietly(ps)
    }
