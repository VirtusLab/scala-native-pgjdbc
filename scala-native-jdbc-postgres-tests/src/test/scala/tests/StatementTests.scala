/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.time.Duration
import java.util.{Properties, Random}
import java.util.concurrent.*
import java.util.concurrent.atomic.{AtomicInteger, AtomicReference}

import org.postgresql.Driver
import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion
import org.postgresql.jdbc.PgStatement
import org.postgresql.util.{LazyCleaner, LazyCleanerImpl, PSQLState}

/**
 * Ported from pgjdbc's StatementTest.java.
 */
class StatementTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  // Helper fixture: connection + test tables
  val stmtConn: FunFixture[Connection] = FunFixture[Connection](
    setup = _ => {
      val c = TestUtil.openDB()
      TestUtil.createTempTable(c, "test_statement", "i int")
      TestUtil.createTempTable(c, "escapetest",
        "ts timestamp, d date, t time, \")\" varchar(5), \"\"\"){a}'\" text ")
      TestUtil.createTempTable(c, "comparisontest", "str1 varchar(5), str2 varchar(15)")
      TestUtil.execute(c, "CREATE TABLE IF NOT EXISTS test_lock (name text)")
      val stmt = c.createStatement()
      stmt.executeUpdate(TestUtil.insertSQL("comparisontest", "str1,str2", "'_abcd','_found'"))
      stmt.executeUpdate(TestUtil.insertSQL("comparisontest", "str1,str2", "'%abcd','%found'"))
      stmt.close()
      c
    },
    teardown = c => {
      // Drop escapetest first (has rule referencing test_statement)
      TestUtil.dropTable(c, "escapetest")
      TestUtil.dropTable(c, "test_statement")
      TestUtil.dropTable(c, "comparisontest")
      TestUtil.dropTable(c, "test_lock")
      TestUtil.execute(c, "DROP FUNCTION IF EXISTS notify_loop()")
      TestUtil.execute(c, "DROP FUNCTION IF EXISTS notify_then_sleep()")
      c.close()
    }
  )

  // --- close ---
  stmtConn.test("close - statements should not be re-used after close") { con =>
    val stmt = con.createStatement()
    stmt.close()
    intercept[SQLException] {
      stmt.getResultSet()
    }
  }

  // --- resultSetClosed ---
  stmtConn.test("resultSetClosed - closing statement closes its result set") { con =>
    val stmt = con.createStatement()
    val rs = stmt.executeQuery("select 1")
    stmt.close()
    assert(rs.isClosed())
  }

  // --- doubleClose ---
  stmtConn.test("doubleClose - closing a Statement twice is not an error") { con =>
    val stmt = con.createStatement()
    stmt.close()
    stmt.close()
  }

  // --- multiExecute ---
  stmtConn.test("multiExecute - execute with multiple statements") { con =>
    val stmt = con.createStatement()
    assert(stmt.execute("SELECT 1 as a; UPDATE test_statement SET i=1; SELECT 2 as b, 3 as c"))

    var rs = stmt.getResultSet()
    assert(rs.next())
    assertEquals(rs.getInt(1), 1)
    rs.close()

    assert(!stmt.getMoreResults())
    assertEquals(stmt.getUpdateCount(), 0)

    assert(stmt.getMoreResults())
    rs = stmt.getResultSet()
    assert(rs.next())
    assertEquals(rs.getInt(1), 2)
    rs.close()

    assert(!stmt.getMoreResults())
    assertEquals(stmt.getUpdateCount(), -1)
    stmt.close()
  }

  // --- emptyQuery ---
  stmtConn.test("emptyQuery - execute empty string") { con =>
    val stmt = con.createStatement()
    stmt.execute("")
    assertEquals(stmt.getResultSet(), null)
    assert(!stmt.getMoreResults())
  }

  // --- updateCount ---
  stmtConn.test("updateCount - various update counts") { con =>
    val stmt = con.createStatement()

    var count = stmt.executeUpdate("INSERT INTO test_statement VALUES (3)")
    assertEquals(count, 1)
    count = stmt.executeUpdate("INSERT INTO test_statement VALUES (3)")
    assertEquals(count, 1)

    count = stmt.executeUpdate("UPDATE test_statement SET i=4")
    assertEquals(count, 2)

    count = stmt.executeUpdate("CREATE TEMP TABLE another_table (a int)")
    assertEquals(count, 0)

    // Server >= 9.0 (all modern PG)
    count = stmt.executeUpdate("CREATE TEMP TABLE yet_another_table AS SELECT x FROM generate_series(1,10) x")
    assertEquals(count, 10)
  }

  // --- escapeProcessing ---
  stmtConn.test("escapeProcessing - JDBC escape syntax") { con =>
    val stmt = con.createStatement()

    var count = stmt.executeUpdate("insert into escapetest (ts) values ({ts '1900-01-01 00:00:00'})")
    assertEquals(count, 1)

    count = stmt.executeUpdate("insert into escapetest (d) values ({d '1900-01-01'})")
    assertEquals(count, 1)

    count = stmt.executeUpdate("insert into escapetest (t) values ({t '00:00:00'})")
    assertEquals(count, 1)

    var rs = stmt.executeQuery("select {fn version()} as version")
    assert(rs.next())

    // check nested and multiple escaped functions
    rs = stmt.executeQuery("select {fn version()} as version, {fn log({fn log(3.0)})} as log")
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(2), Math.log(Math.log(3)), 0.00001)

    stmt.executeUpdate("UPDATE escapetest SET \")\" = 'a', \"\"\"){a}'\" = 'b'")

    // check "difficult" values
    rs = stmt.executeQuery(
      """select {fn concat(')',escapetest.")")} as concat"""
      + ", {fn concat('{','}')} "
      + """, {fn concat('''','"')} """
      + ", {fn concat(\"\"\"){a}'\", '''}''')} "
      + " FROM escapetest")
    assert(rs.next())
    assertEquals(rs.getString(1), ")a")
    assertEquals(rs.getString(2), "{}")
    assertEquals(rs.getString(3), "'\"")
    assertEquals(rs.getString(4), "b'}'")

    count = stmt.executeUpdate("create temp table b (i int)")
    assertEquals(count, 0)

    rs = stmt.executeQuery("select * from {oj test_statement a left outer join b on (a.i=b.i)} ")
    assert(!rs.next())

    // test escape character
    rs = stmt.executeQuery("select str2 from comparisontest where str1 like '|_abcd' {escape '|'} ")
    assert(rs.next())
    assertEquals(rs.getString(1), "_found")

    rs = stmt.executeQuery("select str2 from comparisontest where str1 like '|%abcd' {escape '|'} ")
    assert(rs.next())
    assertEquals(rs.getString(1), "%found")
  }

  // --- preparedFunction ---
  stmtConn.test("preparedFunction - prepared statement with escape function") { con =>
    val pstmt = con.prepareStatement("SELECT {fn concat('a', ?)}")
    pstmt.setInt(1, 5)
    val rs = pstmt.executeQuery()
    assert(rs.next())
    assertEquals(rs.getString(1), "a5")
  }

  // --- dollarInComment ---
  stmtConn.test("dollarInComment - dollar sign in comment with escape function") { con =>
    val pstmt = con.prepareStatement("SELECT /* $ */ {fn curdate()}")
    val rs = pstmt.executeQuery()
    assert(rs.next())
    assertNotEquals(rs.getString(1), null, "{fn curdate()} should be not null")
  }

  // --- dollarInCommentTwoComments ---
  stmtConn.test("dollarInCommentTwoComments - two dollar comments with escape function") { con =>
    val pstmt = con.prepareStatement("SELECT /* $ *//* $ */ {fn curdate()}")
    val rs = pstmt.executeQuery()
    assert(rs.next())
    assertNotEquals(rs.getString(1), null, "{fn curdate()} should be not null")
  }

  // --- numericFunctions ---
  stmtConn.test("numericFunctions - JDBC numeric escape functions") { con =>
    val stmt = con.createStatement()

    var rs = stmt.executeQuery("select {fn abs(-2.3)} as abs ")
    assert(rs.next())
    assertEqualsDouble(rs.getFloat(1).toDouble, 2.3, 0.00001)

    rs = stmt.executeQuery("select {fn acos(-0.6)} as acos ")
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(1), Math.acos(-0.6), 0.00001)

    rs = stmt.executeQuery("select {fn asin(-0.6)} as asin ")
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(1), Math.asin(-0.6), 0.00001)

    rs = stmt.executeQuery("select {fn atan(-0.6)} as atan ")
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(1), Math.atan(-0.6), 0.00001)

    rs = stmt.executeQuery("select {fn atan2(-2.3,7)} as atan2 ")
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(1), Math.atan2(-2.3, 7), 0.00001)

    rs = stmt.executeQuery("select {fn ceiling(-2.3)} as ceiling ")
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(1), -2.0, 0.00001)

    rs = stmt.executeQuery("select {fn cos(-2.3)} as cos, {fn cot(-2.3)} as cot ")
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(1), Math.cos(-2.3), 0.00001)
    assertEqualsDouble(rs.getDouble(2), 1.0 / Math.tan(-2.3), 0.00001)

    rs = stmt.executeQuery("select {fn degrees({fn pi()})} as degrees ")
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(1), 180.0, 0.00001)

    rs = stmt.executeQuery(
      "select {fn exp(-2.3)}, {fn floor(-2.3)}"
      + ", {fn log(2.3)},{fn log10(2.3)},{fn mod(3,2)}")
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(1), Math.exp(-2.3), 0.00001)
    assertEqualsDouble(rs.getDouble(2), -3.0, 0.00001)
    assertEqualsDouble(rs.getDouble(3), Math.log(2.3), 0.00001)
    assertEqualsDouble(rs.getDouble(4), Math.log(2.3) / Math.log(10), 0.00001)
    assertEqualsDouble(rs.getDouble(5), 1.0, 0.00001)

    rs = stmt.executeQuery(
      "select {fn pi()}, {fn power(7,-2.3)}"
      + ", {fn radians(-180)},{fn round(3.1294,2)}")
    assert(rs.next())
    assertEqualsDouble(rs.getDouble(1), Math.PI, 0.00001)
    assertEqualsDouble(rs.getDouble(2), Math.pow(7, -2.3), 0.00001)
    assertEqualsDouble(rs.getDouble(3), -Math.PI, 0.00001)
    assertEqualsDouble(rs.getDouble(4), 3.13, 0.00001)

    rs = stmt.executeQuery(
      "select {fn sign(-2.3)}, {fn sin(-2.3)}"
      + ", {fn sqrt(2.3)},{fn tan(-2.3)},{fn truncate(3.1294,2)}")
    assert(rs.next())
    assertEquals(rs.getInt(1), -1)
    assertEqualsDouble(rs.getDouble(2), Math.sin(-2.3), 0.00001)
    assertEqualsDouble(rs.getDouble(3), Math.sqrt(2.3), 0.00001)
    assertEqualsDouble(rs.getDouble(4), Math.tan(-2.3), 0.00001)
    assertEqualsDouble(rs.getDouble(5), 3.12, 0.00001)
  }

  // --- stringFunctions ---
  stmtConn.test("stringFunctions - JDBC string escape functions") { con =>
    val stmt = con.createStatement()
    var rs = stmt.executeQuery(
      "select {fn ascii(' test')},{fn char(32)}"
      + ",{fn concat('ab','cd')}"
      + ",{fn lcase('aBcD')},{fn left('1234',2)},{fn length('123 ')}"
      + ",{fn locate('bc','abc')},{fn locate('bc','abc',3)}")
    assert(rs.next())
    assertEquals(rs.getInt(1), 32)
    assertEquals(rs.getString(2), " ")
    assertEquals(rs.getString(3), "abcd")
    assertEquals(rs.getString(4), "abcd")
    assertEquals(rs.getString(5), "12")
    assertEquals(rs.getInt(6), 3)
    assertEquals(rs.getInt(7), 2)
    assertEquals(rs.getInt(8), 0)

    rs = stmt.executeQuery(
      "SELECT {fn insert('abcdef',3,2,'xxxx')}"
      + ",{fn replace('abcdbc','bc','x')}")
    assert(rs.next())
    assertEquals(rs.getString(1), "abxxxxef")
    assertEquals(rs.getString(2), "axdx")

    rs = stmt.executeQuery(
      "select {fn ltrim(' ab')},{fn repeat('ab',2)}"
      + ",{fn right('abcde',2)},{fn rtrim('ab ')}"
      + ",{fn space(3)},{fn substring('abcd',2,2)}"
      + ",{fn ucase('aBcD')}")
    assert(rs.next())
    assertEquals(rs.getString(1), "ab")
    assertEquals(rs.getString(2), "abab")
    assertEquals(rs.getString(3), "de")
    assertEquals(rs.getString(4), "ab")
    assertEquals(rs.getString(5), "   ")
    assertEquals(rs.getString(6), "bc")
    assertEquals(rs.getString(7), "ABCD")
  }

  // --- dateFuncWithParam ---
  stmtConn.test("dateFuncWithParam - timestampadd with parameters") { con =>
    val ps = con.prepareStatement(
      "SELECT {fn timestampadd(SQL_TSI_QUARTER, ? ,{fn now()})}, {fn timestampadd(SQL_TSI_MONTH, ?, {fn now()})} ")
    ps.setInt(1, 4)
    ps.setInt(2, 12)
    val rs = ps.executeQuery()
    assert(rs.next())
    assertEquals(rs.getTimestamp(1), rs.getTimestamp(2))
  }

  // --- dateFunctions ---
  stmtConn.test("dateFunctions - JDBC date/time escape functions") { con =>
    val stmt = con.createStatement()
    var rs = stmt.executeQuery(
      "select {fn curdate()},{fn curtime()}"
      + ",{fn dayname({fn now()})}, {fn dayofmonth({fn now()})}"
      + ",{fn dayofweek({ts '2005-01-17 12:00:00'})},{fn dayofyear({fn now()})}"
      + ",{fn hour({fn now()})},{fn minute({fn now()})}"
      + ",{fn month({fn now()})}"
      + ",{fn monthname({fn now()})},{fn quarter({fn now()})}"
      + ",{fn second({fn now()})},{fn week({fn now()})}"
      + ",{fn year({fn now()})} ")
    assert(rs.next())
    // 2005-01-17 was Monday => dayofweek should be 2 (Sunday=1)
    assertEquals(rs.getInt(5), 2)

    // timestampdiff tests
    // SECOND
    rs = stmt.executeQuery(
      "select {fn timestampdiff(SQL_TSI_SECOND,{fn now()},{fn timestampadd(SQL_TSI_SECOND,3,{fn now()})})} ")
    assert(rs.next())
    assertEquals(rs.getInt(1), 3)

    // MINUTE
    rs = stmt.executeQuery(
      "select {fn timestampdiff(SQL_TSI_MINUTE,{fn now()},{fn timestampadd(SQL_TSI_MINUTE,3,{fn now()})})} ")
    assert(rs.next())
    assertEquals(rs.getInt(1), 3)

    // HOUR
    rs = stmt.executeQuery(
      "select {fn timestampdiff(SQL_tsi_HOUR,{fn now()},{fn timestampadd(SQL_TSI_HOUR,3,{fn now()})})} ")
    assert(rs.next())
    assertEquals(rs.getInt(1), 3)

    // DAY
    rs = stmt.executeQuery(
      "select {fn timestampdiff(SQL_TSI_DAY,{fn now()},{fn timestampadd(SQL_TSI_DAY,-3,{fn now()})})} ")
    assert(rs.next())
    val res = rs.getInt(1)
    assert(res == -3 || res == -2,
      s"CAST(-3 || ' day' as interval)+now()-now() is expected to return -3 or -2. Actual value is $res")
  }

  // --- systemFunctions ---
  stmtConn.test("systemFunctions - JDBC system escape functions") { con =>
    val stmt = con.createStatement()
    var rs = stmt.executeQuery(
      "select {fn ifnull(null,'2')}"
      + ",{fn user()} ")
    assert(rs.next())
    assertEquals(rs.getString(1), "2")
    assertEquals(rs.getString(2), TestUtil.getUser())

    rs = stmt.executeQuery("select {fn database()} ")
    assert(rs.next())
    assertEquals(rs.getString(1), TestUtil.getDatabase())
  }

  // --- warningsAreCleared ---
  stmtConn.test("warningsAreCleared - executing another query clears warnings") { con =>
    val stmt = con.createStatement()
    // Will generate a NOTICE: for primary key index creation
    stmt.execute("CREATE TEMP TABLE unused (a int primary key)")
    stmt.executeQuery("SELECT 1")
    // Executing another query should clear the warning from the first one.
    assertEquals(stmt.getWarnings(), null)
    stmt.close()
  }

  // --- parsingSemiColons ---
  stmtConn.test("parsingSemiColons - multiple rule actions in one statement") { con =>
    val stmt = con.createStatement()
    stmt.execute(
      "CREATE RULE r1 AS ON INSERT TO escapetest DO (DELETE FROM test_statement ; INSERT INTO test_statement VALUES (1); INSERT INTO test_statement VALUES (2); );")
    stmt.executeUpdate("INSERT INTO escapetest(ts) VALUES (NULL)")
    val rs = stmt.executeQuery("SELECT i from test_statement ORDER BY i")
    assert(rs.next())
    assertEquals(rs.getInt(1), 1)
    assert(rs.next())
    assertEquals(rs.getInt(1), 2)
    assert(!rs.next())
  }

  // --- parsingDollarQuotes ---
  stmtConn.test("parsingDollarQuotes - dollar-quoted strings") { con =>
    val st = con.createStatement()

    var rs = st.executeQuery("SELECT '$a$ ; $a$'")
    assert(rs.next())
    assertEquals(rs.getObject(1), "$a$ ; $a$")
    rs.close()

    rs = st.executeQuery("SELECT $$;$$")
    assert(rs.next())
    assertEquals(rs.getObject(1), ";")
    rs.close()

    rs = st.executeQuery("SELECT $OR$$a$'$b$a$$OR$ WHERE '$a$''$b$a$'=$OR$$a$'$b$a$$OR$OR ';'=''")
    assert(rs.next())
    assertEquals(rs.getObject(1), "$a$'$b$a$")
    assert(!rs.next())
    rs.close()

    rs = st.executeQuery("SELECT $B$;$b$B$")
    assert(rs.next())
    assertEquals(rs.getObject(1), ";$b")
    rs.close()

    rs = st.executeQuery("SELECT $c$c$;$c$")
    assert(rs.next())
    assertEquals(rs.getObject(1), "c$;")
    rs.close()

    rs = st.executeQuery("SELECT $A0$;$A0$ WHERE ''=$t$t$t$ OR ';$t$'=';$t$'")
    assert(rs.next())
    assertEquals(rs.getObject(1), ";")
    assert(!rs.next())
    rs.close()

    st.executeQuery("SELECT /* */$$;$$/**//*;*/").close()
    st.executeQuery("SELECT /* */--;\n$$a$$/**/--\n--;\n").close()

    st.close()
  }

  // --- unbalancedParensParseError ---
  stmtConn.test("unbalancedParensParseError - unbalanced parentheses cause parse error") { con =>
    val stmt = con.createStatement()
    intercept[SQLException] {
      stmt.executeQuery("SELECT i FROM test_statement WHERE (1 > 0)) ORDER BY i")
    }
  }

  // --- executeUpdateFailsOnSelect ---
  stmtConn.test("executeUpdateFailsOnSelect - executeUpdate with SELECT throws") { con =>
    val stmt = con.createStatement()
    intercept[SQLException] {
      stmt.executeUpdate("SELECT 1")
    }
  }

  // --- executeUpdateFailsOnMultiStatementSelect ---
  stmtConn.test("executeUpdateFailsOnMultiStatementSelect - executeUpdate with multi-statement SELECT throws") { con =>
    val stmt = con.createStatement()
    intercept[SQLException] {
      stmt.executeUpdate("/* */; SELECT 1")
    }
  }

  // --- setQueryTimeout ---
  stmtConn.test("setQueryTimeout - query is cancelled after timeout") { con =>
    val stmt = con.createStatement()
    var cancelReceived = false
    val start = System.nanoTime()
    try {
      stmt.setQueryTimeout(1)
      stmt.execute("select pg_sleep(10)")
    } catch {
      case sqle: SQLException =>
        if sqle.getSQLState() == "57014" then
          cancelReceived = true
    }
    val duration = System.nanoTime() - start
    assert(cancelReceived, "Query should have been cancelled since timeout was 1 sec")
    assert(duration < TimeUnit.SECONDS.toNanos(5),
      s"Cancel should have happened quickly, duration was ${duration / 1000000}ms")
  }

  // --- longQueryTimeout ---
  stmtConn.test("longQueryTimeout - setQueryTimeout with MAX_VALUE") { con =>
    val stmt = con.createStatement()
    stmt.setQueryTimeout(Integer.MAX_VALUE)
    assertEquals(stmt.getQueryTimeout(), Integer.MAX_VALUE,
      "setQueryTimeout(Integer.MAX_VALUE)")
    stmt.setQueryTimeout(Integer.MAX_VALUE - 1)
    assertEquals(stmt.getQueryTimeout(), Integer.MAX_VALUE - 1,
      "setQueryTimeout(Integer.MAX_VALUE-1)")
  }

  // --- setQueryTimeoutWithSleep ---
  stmtConn.test("setQueryTimeoutWithSleep - timeout starts at execute not at setQueryTimeout") { con =>
    val stmt = con.createStatement()
    try {
      stmt.setQueryTimeout(1)
      Thread.sleep(3000)
      stmt.execute("select pg_sleep(5)")
      fail("statement should have been canceled by query timeout")
    } catch {
      case sqle: SQLException =>
        assert(sqle.getSQLState() == "57014",
          s"Expected cancel state 57014, got ${sqle.getSQLState()}")
    }
  }

  // --- setQueryTimeoutOnPrepared ---
  stmtConn.test("setQueryTimeoutOnPrepared - timeout works on every execution of prepared statement") { con =>
    val pstmt = con.prepareStatement("select pg_sleep(5)")
    pstmt.setQueryTimeout(1)
    for i <- 1 to 3 do
      try {
        pstmt.executeQuery()
        fail(s"statement should have been canceled by query timeout (execution #$i)")
      } catch {
        case sqle: SQLException =>
          assert(sqle.getSQLState() == "57014",
            s"Expected cancel state 57014, got ${sqle.getSQLState()}")
      }
  }

  // --- setQueryTimeoutWithoutExecute ---
  stmtConn.test("setQueryTimeoutWithoutExecute - timeout on one statement does not affect another") { con =>
    val stmt1 = con.createStatement()
    stmt1.setQueryTimeout(1)
    val stmt2 = con.createStatement()
    val rs = stmt2.executeQuery("SELECT pg_sleep(2)")
    // stmt2 should complete without being affected by stmt1's timeout
  }

  // --- resultSetTwice ---
  stmtConn.test("resultSetTwice - getResultSet returns same result set") { con =>
    val stmt = con.createStatement()
    val rs = stmt.executeQuery("select {fn abs(-2.3)} as abs ")
    assertNotEquals(rs, null)
    val rsOther = stmt.getResultSet()
    assertNotEquals(rsOther, null)
  }

  // --- javaScriptFunction ---
  stmtConn.test("javaScriptFunction - dollar-quoted JavaScript protects curly braces") { con =>
    val str = "  var _modules = {};\n" +
      "  var _current_stack = [];\n" +
      "\n" +
      "  // modules start\n" +
      "  _modules[\"/root/aidbox/fhirbase/src/core\"] = {\n" +
      "  init:  function(){\n" +
      "    var exports = {};\n" +
      "    _current_stack.push({file: \"core\", dir: \"/root/aidbox/fhirbase/src\"})\n" +
      "    var module = {exports: exports};"

    var ps: PreparedStatement = null
    try {
      ps = con.prepareStatement("select $JAVASCRIPT$" + str + "$JAVASCRIPT$")
      val rs = ps.executeQuery()
      rs.next()
      assertEquals(rs.getString(1), str, "JavaScript code has been protected with $JAVASCRIPT$")
    } finally {
      TestUtil.closeQuietly(ps)
    }
  }

  // --- unterminatedDollarQuotes ---
  stmtConn.test("unterminatedDollarQuotes - unterminated dollar quotes cause syntax error") { con =>
    ensureSyntaxException(con, "dollar quotes",
      "CREATE OR REPLACE FUNCTION update_on_change() RETURNS TRIGGER AS $$\nBEGIN")
  }

  // --- unterminatedNamedDollarQuotes ---
  stmtConn.test("unterminatedNamedDollarQuotes - unterminated named dollar quotes cause syntax error") { con =>
    ensureSyntaxException(con, "dollar quotes",
      "CREATE OR REPLACE FUNCTION update_on_change() RETURNS TRIGGER AS $ABC$\nBEGIN")
  }

  // --- unterminatedComment ---
  stmtConn.test("unterminatedComment - unterminated block comment causes syntax error") { con =>
    ensureSyntaxException(con, "block comment",
      "CREATE OR REPLACE FUNCTION update_on_change() RETURNS TRIGGER AS /* $$\nBEGIN $$")
  }

  // --- unterminatedLiteral ---
  stmtConn.test("unterminatedLiteral - unterminated string literal causes syntax error") { con =>
    ensureSyntaxException(con, "string literal",
      "CREATE OR REPLACE FUNCTION update_on_change() 'RETURNS TRIGGER AS $$\nBEGIN $$")
  }

  // --- unterminatedIdentifier ---
  stmtConn.test("unterminatedIdentifier - unterminated identifier causes syntax error") { con =>
    ensureSyntaxException(con, "string literal",
      "CREATE OR REPLACE FUNCTION \"update_on_change() RETURNS TRIGGER AS $$\nBEGIN $$")
  }

  // --- shortQueryTimeout ---
  stmtConn.test("shortQueryTimeout - millisecond timeout does not break subsequent queries") { con =>
    val deadLine = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
    val stmt = con.createStatement()
    stmt.asInstanceOf[PgStatement].setQueryTimeoutMs(1)
    val stmt2 = con.createStatement()
    while System.nanoTime() < deadLine do
      try {
        stmt.executeQuery("select 1;")
      } catch {
        case e: SQLException =>
          assertEquals(e.getSQLState(), PSQLState.QUERY_CANCELED.getState(),
            s"Query is expected to be cancelled via st.close(), got ${e.getMessage()}")
      }
      // Must never time out.
      stmt2.executeQuery("select 1;")
  }

  // --- multipleCancels ---
  stmtConn.test("multipleCancels - multiple statements with timeouts share timer correctly") { _ =>
    val sharedTimer = Driver.getSharedTimer()

    val connA = TestUtil.openDB()
    val connB = TestUtil.openDB()
    try {
      val stmtA = connA.createStatement()
      val stmtB = connB.createStatement()
      try {
        assertEquals(sharedTimer.getRefCount(), 0)
        stmtA.setQueryTimeout(1)
        stmtB.setQueryTimeout(1)
        try {
          stmtA.executeQuery("SELECT pg_sleep(2)")
          fail("statement should have been canceled by query timeout since the sleep should take 2 sec and the timeout was 1 sec")
        } catch {
          case e: SQLException =>
            assertEquals(e.getSQLState(), PSQLState.QUERY_CANCELED.getState(),
              "Query is expected to be cancelled since the sleep should take 2 sec and the timeout was 1 sec")
        }
        assertEquals(sharedTimer.getRefCount(), 1)
        try {
          stmtB.executeQuery("SELECT pg_sleep(2)")
          fail("statement should have been canceled by query timeout since the sleep should take 2 sec and the timeout was 1 sec")
        } catch {
          case e: SQLException =>
            assertEquals(e.getSQLState(), PSQLState.QUERY_CANCELED.getState(),
              "Query is expected to be cancelled since the sleep should take 2 sec and the timeout was 1 sec")
        }
      } finally {
        TestUtil.closeQuietly(stmtA)
        TestUtil.closeQuietly(stmtB)
      }
    } finally {
      TestUtil.closeDB(connA)
      TestUtil.closeDB(connB)
    }
    assertEquals(sharedTimer.getRefCount(), 0)
  }

  // --- cancelQueryWithBrokenNetwork ---
  stmtConn.test("cancelQueryWithBrokenNetwork - cancel does not hang when network is broken") { _ =>
    val executor = Executors.newCachedThreadPool()
    val proxyServer = new StrangeProxyServer(TestUtil.getServer(), TestUtil.getPort().toInt)
    try {
      val props = new Properties()
      props.setProperty("cancelSignalTimeout", "1")
      val conn = TestUtil.openDB("localhost", proxyServer.getServerPort(), props)
      try {
        val stmt = conn.createStatement()
        executor.submit(new Callable[Void] {
          override def call(): Void = { stmt.execute("select pg_sleep(60)"); null }
        })
        Thread.sleep(1000)
        proxyServer.stopForwardingAllClients()
        stmt.cancel()
        // Network is still inaccessible, so abort connection to allow cleanup
        conn.abort(executor)
      } finally {
        // conn may already be aborted, close quietly
        try conn.close() catch case _: Exception => ()
      }
    } finally {
      proxyServer.close()
      executor.shutdownNow()
    }
  }

  // --- closeInProgressStatement ---
  stmtConn.test("closeInProgressStatement - closing statement from another thread cancels it") { con =>
    closeInProgressStatementImpl(con)
  }

  // --- closeInProgressStatementProtocol32 ---
  stmtConn.test("closeInProgressStatementProtocol32 - close in progress works with protocol 3.2") { con =>
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11),
      "Requires server version >= 11")

    val props = new Properties()
    PGProperty.PROTOCOL_VERSION.set(props, "3.2")
    val con32 = TestUtil.openDB(props)
    try {
      closeInProgressStatementImpl(con32)
    } finally {
      TestUtil.closeDB(con32)
    }
  }

  // --- concurrentIsValid ---
  stmtConn.test("concurrentIsValid - concurrent isValid and queries from multiple threads") { con =>
    val executor = Executors.newCachedThreadPool()
    try {
      val results = new java.util.ArrayList[Future[_]]()
      val rnd = new Random()
      for i <- 0 until 10 do
        val future = executor.submit(new Runnable {
          override def run(): Unit =
            try {
              for j <- 0 until 50 do
                con.isValid(2)
                val ps = con.prepareStatement("select * from generate_series(1,?) as x(id)")
                try {
                  val limit = rnd.nextInt(10)
                  ps.setInt(1, limit)
                  val r = ps.executeQuery()
                  try {
                    var cnt = 0
                    val callName = s"generate_series(1, $limit) in thread ${Thread.currentThread().getName()}"
                    while r.next() do
                      cnt += 1
                      assertEquals(cnt, r.getInt(1), s"$callName, row $cnt")
                    assertEquals(limit, cnt, s"$callName number of rows")
                  } finally {
                    r.close()
                  }
                } finally {
                  ps.close()
                }
            } catch {
              case e: SQLException => throw new RuntimeException(e)
            }
        })
        results.add(future)

      val iter = results.iterator()
      while iter.hasNext() do
        try {
          iter.next().get()
        } catch {
          case e: ExecutionException => throw e.getCause()
        }
    } finally {
      executor.shutdown()
      executor.awaitTermination(10, TimeUnit.SECONDS)
    }
  }

  // --- fastCloses ---
  stmtConn.test("fastCloses - racing close from another thread does not crash") { con =>
    val executor = Executors.newSingleThreadExecutor()
    con.createStatement().execute("SET SESSION client_min_messages = 'NOTICE'")
    con.createStatement()
      .execute("CREATE OR REPLACE FUNCTION notify_then_sleep() RETURNS VOID AS "
        + "$BODY$ "
        + "BEGIN "
        + "RAISE NOTICE 'start';"
        + "EXECUTE pg_sleep(1);"
        + "END "
        + "$BODY$ "
        + "LANGUAGE plpgsql;")
    val cnt = new java.util.HashMap[String, Integer]()
    val rnd = new Random()
    for i <- 0 until 1000 do
      val st = con.createStatement()
      executor.submit(new Callable[Void] {
        override def call(): Void = {
          val s = rnd.nextInt(10)
          if s > 8 then
            try {
              Thread.sleep(s - 9)
            } catch {
              case _: InterruptedException => return null
            }
          st.close()
          null
        }
      })
      var rs: ResultSet = null
      var sqlState = "0"
      try {
        rs = st.executeQuery("select 1")
      } catch {
        case e: SQLException =>
          sqlState = e.getSQLState()
          if PSQLState.OBJECT_NOT_IN_STATE.getState() != sqlState
            && PSQLState.QUERY_CANCELED.getState() != sqlState then
            assertEquals(e.getSQLState(), PSQLState.QUERY_CANCELED.getState(),
              s"Query is expected to be cancelled via st.close(), got ${e.getMessage()}")
      } finally {
        TestUtil.closeQuietly(rs)
        TestUtil.closeQuietly(st)
      }
      val v = cnt.get(sqlState)
      val newVal: Integer = (if v == null then 0 else v.intValue()) + 1
      cnt.put(sqlState, newVal)

    executor.shutdown()
  }

  // --- sideStatementFinalizers ---
  stmtConn.test("sideStatementFinalizers - concurrent GC-triggered close does not cause ConcurrentModificationException") { con =>
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)

    val leaks = new AtomicInteger()
    val cleanupFailure = new AtomicReference[Throwable]()
    val cleaners = new java.util.ArrayList[LazyCleaner]()
    for i <- 0 until 16 do
      cleaners.add(new LazyCleanerImpl(s"pgjdbc-test-cleaner-$i", Duration.ofSeconds(2)))

    var q = 0
    while System.nanoTime() < deadline || leaks.get() < 10000 do
      for i <- 0 until 100 do
        val ps = con.prepareStatement(s"select ${i + q}")
        ps.close()

      val nextId = q
      val cleanerId = ThreadLocalRandom.current().nextInt(cleaners.size())
      val ps = con.prepareStatement(s"select /*leak*/ $nextId")
      cleaners.get(cleanerId).register(new Object(), { leak =>
        try {
          ps.close()
        } catch {
          case t: Throwable =>
            cleanupFailure.compareAndSet(null, t)
        }
        leaks.incrementAndGet()
      })
      q += 1

    if cleanupFailure.get() != null then
      throw new IllegalStateException("Detected failure in cleanup thread", cleanupFailure.get())
  }

  // --- warningsAreAvailableAsap ---
  stmtConn.test("warningsAreAvailableAsap - warnings are readable while statement executes") { con =>
    val outerLockCon = TestUtil.openDB()
    try {
      outerLockCon.setAutoCommit(false)
      outerLockCon.createStatement().execute("LOCK TABLE test_lock IN ACCESS EXCLUSIVE MODE;")
      con.createStatement()
        .execute("CREATE OR REPLACE FUNCTION notify_then_sleep() RETURNS VOID AS "
          + "$BODY$ "
          + "BEGIN "
          + "RAISE NOTICE 'Test 1'; "
          + "RAISE NOTICE 'Test 2'; "
          + "LOCK TABLE test_lock IN ACCESS EXCLUSIVE MODE; "
          + "END "
          + "$BODY$ "
          + "LANGUAGE plpgsql;")
      con.createStatement().execute("SET SESSION client_min_messages = 'NOTICE'")
      con.createStatement().execute("SET SESSION statement_timeout = 1000")
      val preparedStatement = con.prepareStatement("SELECT notify_then_sleep()")
      val warningReader = new Callable[Void] {
        override def call(): Void = {
          while true do
            val warning = preparedStatement.getWarnings()
            if warning != null then
              assertEquals(warning.getMessage(), "Test 1",
                "First warning received not first notice raised")
              val next = warning.getNextWarning()
              if next != null then
                assertEquals(next.getMessage(), "Test 2",
                  "Second warning received not second notice raised")
                outerLockCon.commit()
                return null
            Thread.sleep(0) // break loop on InterruptedException
          null
        }
      }
      val executorService = Executors.newSingleThreadExecutor()
      try {
        val future = executorService.submit(warningReader)
        preparedStatement.execute()
        future.get(2, TimeUnit.SECONDS)
      } finally {
        executorService.shutdownNow()
      }
    } finally {
      TestUtil.closeDB(outerLockCon)
    }
  }

  // --- concurrentWarningReadAndClear ---
  stmtConn.test("concurrentWarningReadAndClear - concurrent warning read and clear works correctly") { con =>
    val iterations = 1000
    con.createStatement()
      .execute("CREATE OR REPLACE FUNCTION notify_loop() RETURNS VOID AS "
        + "$BODY$ "
        + "BEGIN "
        + "FOR i IN 1.. " + iterations + " LOOP "
        + "  RAISE NOTICE 'Warning %', i; "
        + "END LOOP; "
        + "END "
        + "$BODY$ "
        + "LANGUAGE plpgsql;")
    con.createStatement().execute("SET SESSION client_min_messages = 'NOTICE'")
    val statement = con.prepareStatement("SELECT notify_loop()")
    val warningReader = new Callable[Void] {
      override def call(): Void = {
        var lastProcessed: SQLWarning = null
        var warnings = 0
        while warnings < iterations do
          var warn = statement.getWarnings()
          if lastProcessed != null && lastProcessed.getNextWarning() != null then
            warn = lastProcessed.getNextWarning()
          if warn != null then
            warnings += 1
            assertEquals(warn.getMessage(), s"Warning $warnings",
              "Received warning out of expected order")
            lastProcessed = warn
            if warn eq statement.getWarnings() then
              statement.clearWarnings()
          else
            Thread.sleep(10)
        assertEquals(lastProcessed.getMessage(), s"Warning $iterations",
          "Didn't receive expected last warning")
        null
      }
    }
    val executor = Executors.newSingleThreadExecutor()
    try {
      val warningReaderThread = executor.submit(warningReader)
      statement.execute()
      warningReaderThread.get(2, TimeUnit.SECONDS)
    } finally {
      executor.shutdownNow()
    }
  }

  // --- helpers ---

  private def closeInProgressStatementImpl(con: Connection): Unit =
    val executor = Executors.newSingleThreadExecutor()
    try {
      val outerLockCon = TestUtil.openDB()
      try {
        outerLockCon.setAutoCommit(false)
        outerLockCon.createStatement().execute("LOCK TABLE test_lock IN ACCESS EXCLUSIVE MODE;")

        con.createStatement().execute("SET SESSION client_min_messages = 'NOTICE'")
        con.createStatement()
          .execute("CREATE OR REPLACE FUNCTION notify_then_sleep() RETURNS VOID AS "
            + "$BODY$ "
            + "BEGIN "
            + "RAISE NOTICE 'start';"
            + "LOCK TABLE test_lock IN ACCESS EXCLUSIVE MODE;"
            + "END "
            + "$BODY$ "
            + "LANGUAGE plpgsql;")
        var cancels = 0
        scala.util.boundary {
          for i <- 0 until 100 do
            val st = con.createStatement()
            executor.submit(new Callable[Void] {
              override def call(): Void = {
                val start = System.nanoTime()
                while st.getWarnings() == null do
                  val dt = System.nanoTime() - start
                  if dt > TimeUnit.SECONDS.toNanos(10) then
                    throw new IllegalStateException("Expected to receive a notice within 10 seconds")
                st.close()
                null
              }
            })
            st.setQueryTimeout(120)
            try {
              st.execute("select notify_then_sleep()")
            } catch {
              case e: SQLException =>
                assertEquals(e.getSQLState(), PSQLState.QUERY_CANCELED.getState(),
                  s"Query is expected to be cancelled via st.close(), got ${e.getMessage()}")
                cancels += 1
                scala.util.boundary.break()
            } finally {
              TestUtil.closeQuietly(st)
            }
        }
        assertNotEquals(cancels, 0, "At least one QUERY_CANCELED state is expected")
      } finally {
        TestUtil.closeDB(outerLockCon)
      }
    } finally {
      executor.shutdown()
    }

  private def ensureSyntaxException(con: Connection, errorType: String, sql: String): Unit =
    var ps: PreparedStatement = null
    try {
      ps = con.prepareStatement(sql)
      ps.executeUpdate()
      fail(s"Query with unterminated $errorType should fail")
    } catch {
      case e: SQLException =>
        assertEquals(e.getSQLState(), "42601",
          s"Query should fail with unterminated $errorType")
    } finally {
      TestUtil.closeQuietly(ps)
    }
end StatementTests
