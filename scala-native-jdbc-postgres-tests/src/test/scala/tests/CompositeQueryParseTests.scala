package tests

import org.postgresql.core.{NativeQuery, Parser, SqlCommandType}

import java.sql.SQLException
import scala.jdk.CollectionConverters.*

/**
 * Ported from pgjdbc's CompositeQueryParseTest.java.
 */
class CompositeQueryParseTests extends munit.FunSuite:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private def reparse(query: String, standardConformingStrings: Boolean, withParameters: Boolean,
      splitStatements: Boolean): String =
    try
      toString(
        Parser.parseJdbcSql(query, standardConformingStrings, withParameters, splitStatements, false, true))
    catch
      case e: SQLException =>
        throw new IllegalStateException("Parser.parseJdbcSql: " + e.getMessage, e)

  private def toString(queries: java.util.List[NativeQuery]): String =
    val sb = new StringBuilder
    for query <- queries.asScala do
      if sb.nonEmpty then
        sb.append(";/*cut*/\n")
      sb.append(query.nativeSql)
    sb.toString

  test("emptyQuery".ignore) {
    assertEquals(reparse("", true, false, true), "")
  }

  test("whitespaceQuery".ignore) {
    assertEquals(reparse("     ", true, false, true), "")
  }

  test("onlyEmptyQueries".ignore) {
    assertEquals(reparse(";;;;  ;  \n;\n", true, false, true), "")
  }

  test("simpleQuery".ignore) {
    assertEquals(reparse("select 1", true, false, true), "select 1")
  }

  test("simpleBind".ignore) {
    assertEquals(reparse("select ?", true, true, true), "select $1")
  }

  test("unquotedQuestionmark".ignore) {
    assertEquals(
      reparse("select '{\"key\": \"val\"}'::jsonb ? 'key'", true, false, true),
      "select '{\"key\": \"val\"}'::jsonb ? 'key'")
  }

  test("repeatedQuestionmark".ignore) {
    assertEquals(
      reparse("select '{\"key\": \"val\"}'::jsonb ?? 'key'", true, false, true),
      "select '{\"key\": \"val\"}'::jsonb ? 'key'")
  }

  test("quotedQuestionmark".ignore) {
    assertEquals(reparse("select '?'", true, false, true), "select '?'")
  }

  test("doubleQuestionmark".ignore) {
    assertEquals(reparse("select '?', ? ??=> ?", true, true, true), "select '?', $1 ?=> $2")
  }

  test("compositeBasic".ignore) {
    assertEquals(reparse("select 1; select 2", true, false, true), "select 1;/*cut*/\n select 2")
  }

  test("compositeWithBinds".ignore) {
    assertEquals(reparse("select ?; select ?", true, true, true), "select $1;/*cut*/\n select $1")
  }

  test("trailingSemicolon".ignore) {
    assertEquals(reparse("select 1;", true, false, true), "select 1")
  }

  test("trailingSemicolonAndSpace".ignore) {
    assertEquals(reparse("select 1; ", true, false, true), "select 1")
  }

  test("multipleTrailingSemicolons".ignore) {
    assertEquals(reparse("select 1;;;", true, false, true), "select 1")
  }

  test("hasReturning".ignore) {
    val queries1 = Parser.parseJdbcSql("insert into foo (a,b,c) values (?,?,?) RetuRning a", true, true, false, true, true)
    val query1 = queries1.get(0)
    assert(query1.command.isReturningKeywordPresent(), "The parser should find the word returning")

    val queries2 = Parser.parseJdbcSql("insert into foo (a,b,c) values (?,?,?)", true, true, false, true, true)
    val query2 = queries2.get(0)
    assert(!query2.command.isReturningKeywordPresent(), "The parser should not find the word returning")

    val queries3 = Parser.parseJdbcSql("insert into foo (a,b,c) values ('returning',?,?)", true, true, false, true, true)
    val query3 = queries3.get(0)
    assert(!query3.command.isReturningKeywordPresent(), "The parser should not find the word returning as it is in quotes ")
  }

  test("select".ignore) {
    val queries = Parser.parseJdbcSql("select 1 as returning from (update table)", true, true, false, true, true)
    val query = queries.get(0)
    assertEquals(query.command.getType(), SqlCommandType.SELECT, "This is a select ")
    assert(query.command.isReturningKeywordPresent(), "Returning is OK here as it is not an insert command ")
  }

  test("delete".ignore) {
    val queries = Parser.parseJdbcSql("DeLeTe from foo where a=1", true, true, false, true, true)
    val query = queries.get(0)
    assertEquals(query.command.getType(), SqlCommandType.DELETE, "This is a delete command")
  }

  test("multiQueryWithBind".ignore) {
    // braces around (42) are required to puzzle the parser
    val sql = "INSERT INTO inttable(a) VALUES (?);SELECT (42)"
    val queries = Parser.parseJdbcSql(sql, true, true, true, true, true)
    val query0 = queries.get(0)
    assertEquals(
      query0.command.getType().toString + ": " + query0.nativeSql,
      "INSERT: INSERT INTO inttable(a) VALUES ($1)",
      "query(0) of " + sql)
    val query1 = queries.get(1)
    assertEquals(
      query1.command.getType().toString + ": " + query1.nativeSql,
      "SELECT: SELECT (42)",
      "query(1) of " + sql)
  }

  test("move".ignore) {
    val queries = Parser.parseJdbcSql("MoVe NEXT FROM FOO", true, true, false, true, true)
    val query = queries.get(0)
    assertEquals(query.command.getType(), SqlCommandType.MOVE, "This is a move command")
  }

  test("update".ignore) {
    val queries = Parser.parseJdbcSql("update foo set (a=?,b=?,c=?)", true, true, false, true, true)
    val query = queries.get(0)
    assertEquals(query.command.getType(), SqlCommandType.UPDATE, "This is an UPDATE command")
  }

  test("insert".ignore) {
    val queries1 = Parser.parseJdbcSql("InSeRt into foo (a,b,c) values (?,?,?) returning a", true, true, false, true, true)
    val query1 = queries1.get(0)
    assertEquals(query1.command.getType(), SqlCommandType.INSERT, "This is an INSERT command")

    val queries2 = Parser.parseJdbcSql("select 1 as insert", true, true, false, true, true)
    val query2 = queries2.get(0)
    assertEquals(query2.command.getType(), SqlCommandType.SELECT, "This is a SELECT command")
  }

  test("withSelect".ignore) {
    val queries = Parser.parseJdbcSql("with update as (update foo set (a=?,b=?,c=?)) select * from update", true, true, false, true, true)
    val query = queries.get(0)
    assertEquals(query.command.getType(), SqlCommandType.SELECT, "with ... () select")
  }

  test("withInsert".ignore) {
    val queries = Parser.parseJdbcSql("with update as (update foo set (a=?,b=?,c=?)) insert into table(select) values(1)", true, true, false, true, true)
    val query = queries.get(0)
    assertEquals(query.command.getType(), SqlCommandType.INSERT, "with ... () insert")
  }

  test("multipleEmptyQueries".ignore) {
    assertEquals(
      reparse("select 1; ;\t;select 2", true, false, true),
      "select 1;/*cut*/\n" + "select 2")
  }

  test("compositeWithComments".ignore) {
    assertEquals(
      reparse("select 1;/* noop */;select 2", true, false, true),
      "select 1;/*cut*/\n" + "/* noop */;/*cut*/\n" + "select 2")
  }

end CompositeQueryParseTests
