/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.core.{NativeQuery, Parser, ProtocolVersion, ServerVersion, SqlCommand, SqlCommandType}
import org.postgresql.jdbc.EscapeSyntaxCallMode

/** Ported from pgjdbc's core/ParserTest.java.
  *
  * Test cases for the Parser.
  * @author Jeremy Whiting jwhiting@redhat.com
  */
class ParserTests extends munit.FunSuite:

  /** Test to make sure delete command is detected by parser and detected via api. Mix up the case of
    * the command to check detection continues to work.
    */
  test("deleteCommandParsing") {
    val command = new Array[Char](6)
    "DELETE".getChars(0, 6, command, 0)
    assert(Parser.parseDeleteKeyword(command, 0), "Failed to correctly parse upper case command.")
    "DelEtE".getChars(0, 6, command, 0)
    assert(Parser.parseDeleteKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "deleteE".getChars(0, 6, command, 0)
    assert(Parser.parseDeleteKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "delete".getChars(0, 6, command, 0)
    assert(Parser.parseDeleteKeyword(command, 0), "Failed to correctly parse lower case command.")
    "Delete".getChars(0, 6, command, 0)
    assert(Parser.parseDeleteKeyword(command, 0), "Failed to correctly parse mixed case command.")
  }

  /** Test UPDATE command parsing. */
  test("updateCommandParsing") {
    val command = new Array[Char](6)
    "UPDATE".getChars(0, 6, command, 0)
    assert(Parser.parseUpdateKeyword(command, 0), "Failed to correctly parse upper case command.")
    "UpDateE".getChars(0, 6, command, 0)
    assert(Parser.parseUpdateKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "updatE".getChars(0, 6, command, 0)
    assert(Parser.parseUpdateKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "Update".getChars(0, 6, command, 0)
    assert(Parser.parseUpdateKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "update".getChars(0, 6, command, 0)
    assert(Parser.parseUpdateKeyword(command, 0), "Failed to correctly parse lower case command.")
  }

  /** Test MOVE command parsing. */
  test("moveCommandParsing") {
    val command = new Array[Char](4)
    "MOVE".getChars(0, 4, command, 0)
    assert(Parser.parseMoveKeyword(command, 0), "Failed to correctly parse upper case command.")
    "mOVe".getChars(0, 4, command, 0)
    assert(Parser.parseMoveKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "movE".getChars(0, 4, command, 0)
    assert(Parser.parseMoveKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "Move".getChars(0, 4, command, 0)
    assert(Parser.parseMoveKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "move".getChars(0, 4, command, 0)
    assert(Parser.parseMoveKeyword(command, 0), "Failed to correctly parse lower case command.")
  }

  /** Test WITH command parsing. */
  test("withCommandParsing") {
    val command = new Array[Char](4)
    "WITH".getChars(0, 4, command, 0)
    assert(Parser.parseWithKeyword(command, 0), "Failed to correctly parse upper case command.")
    "wITh".getChars(0, 4, command, 0)
    assert(Parser.parseWithKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "witH".getChars(0, 4, command, 0)
    assert(Parser.parseWithKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "With".getChars(0, 4, command, 0)
    assert(Parser.parseWithKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "with".getChars(0, 4, command, 0)
    assert(Parser.parseWithKeyword(command, 0), "Failed to correctly parse lower case command.")
  }

  /** Test SELECT command parsing. */
  test("selectCommandParsing") {
    val command = new Array[Char](6)
    "SELECT".getChars(0, 6, command, 0)
    assert(Parser.parseSelectKeyword(command, 0), "Failed to correctly parse upper case command.")
    "sELect".getChars(0, 6, command, 0)
    assert(Parser.parseSelectKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "selecT".getChars(0, 6, command, 0)
    assert(Parser.parseSelectKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "Select".getChars(0, 6, command, 0)
    assert(Parser.parseSelectKeyword(command, 0), "Failed to correctly parse mixed case command.")
    "select".getChars(0, 6, command, 0)
    assert(Parser.parseSelectKeyword(command, 0), "Failed to correctly parse lower case command.")
  }

  test("escapeProcessing") {
    assertEquals(Parser.replaceProcessing("{d '1999-01-09'}", true, false), "DATE '1999-01-09'")
    assertEquals(Parser.replaceProcessing("{D  '1999-01-09'}", true, false), "DATE '1999-01-09'")
    assertEquals(Parser.replaceProcessing("{t '20:00:03'}", true, false), "TIME '20:00:03'")
    assertEquals(Parser.replaceProcessing("{T '20:00:03'}", true, false), "TIME '20:00:03'")
    assertEquals(
      Parser.replaceProcessing("{ts '1999-01-09 20:11:11.123455'}", true, false),
      "TIMESTAMP '1999-01-09 20:11:11.123455'"
    )
    assertEquals(
      Parser.replaceProcessing("{Ts '1999-01-09 20:11:11.123455'}", true, false),
      "TIMESTAMP '1999-01-09 20:11:11.123455'"
    )

    assertEquals(Parser.replaceProcessing("{fn user()}", true, false), "user")
    assertEquals(Parser.replaceProcessing("{fn cos(1)}", true, false), "cos(1)")
    assertEquals(
      Parser.replaceProcessing("{fn week({d '2005-01-24'})}", true, false),
      "extract(week from DATE '2005-01-24')"
    )

    assertEquals(
      Parser.replaceProcessing("{oj \"T1\" LEFT OUTER JOIN t2 ON \"T1\".id = t2.id}", true, false),
      "\"T1\" LEFT OUTER JOIN t2 ON \"T1\".id = t2.id"
    )

    assertEquals(Parser.replaceProcessing("{escape '_'}", true, false), "ESCAPE '_'")

    // nothing should be changed in that case, no valid escape code
    assertEquals(Parser.replaceProcessing("{obj : 1}", true, false), "{obj : 1}")
  }

  test("modifyJdbcCall") {
    val protocolVersion = ProtocolVersion.fromMajorMinor(3, 0)
    assertEquals(
      Parser.modifyJdbcCall("{ ? = call pack_getValue}", true, ServerVersion.v9_6.getVersionNum(),
        EscapeSyntaxCallMode.SELECT).getSql(),
      "select * from pack_getValue(?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{ ? = call pack_getValue(?) }", true, ServerVersion.v9_6.getVersionNum(),
        EscapeSyntaxCallMode.SELECT).getSql(),
      "select * from pack_getValue(?,?)  as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{ ? = call pack_getValue()}", true, ServerVersion.v9_6.getVersionNum(),
        EscapeSyntaxCallMode.SELECT).getSql(),
      "select * from pack_getValue(?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{ ? = call pack_getValue(?,?,?) }", true, ServerVersion.v9_6.getVersionNum(),
        EscapeSyntaxCallMode.SELECT).getSql(),
      "select * from pack_getValue(?,?,?,?)  as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{ ? = call lower(?)}", true, ServerVersion.v9_6.getVersionNum(),
        EscapeSyntaxCallMode.SELECT).getSql(),
      "select * from lower(?,?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{ ? = call lower(?)}", true, ServerVersion.v9_6.getVersionNum(),
        EscapeSyntaxCallMode.CALL_IF_NO_RETURN).getSql(),
      "select * from lower(?,?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{ ? = call lower(?)}", true, ServerVersion.v9_6.getVersionNum(),
        EscapeSyntaxCallMode.CALL).getSql(),
      "select * from lower(?,?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{call lower(?,?)}", true, ServerVersion.v9_6.getVersionNum(),
        EscapeSyntaxCallMode.SELECT).getSql(),
      "select * from lower(?,?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{call lower(?,?)}", true, ServerVersion.v9_6.getVersionNum(),
        EscapeSyntaxCallMode.CALL_IF_NO_RETURN).getSql(),
      "select * from lower(?,?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{call lower(?,?)}", true, ServerVersion.v9_6.getVersionNum(),
        EscapeSyntaxCallMode.CALL).getSql(),
      "select * from lower(?,?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{ ? = call lower(?)}", true, ServerVersion.v11.getVersionNum(),
        EscapeSyntaxCallMode.SELECT).getSql(),
      "select * from lower(?,?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{ ? = call lower(?)}", true, ServerVersion.v11.getVersionNum(),
        EscapeSyntaxCallMode.CALL_IF_NO_RETURN).getSql(),
      "select * from lower(?,?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{ ? = call lower(?)}", true, ServerVersion.v11.getVersionNum(),
        EscapeSyntaxCallMode.CALL).getSql(),
      "call lower(?,?)"
    )
    assertEquals(
      Parser.modifyJdbcCall("{call lower(?,?)}", true, ServerVersion.v11.getVersionNum(),
        EscapeSyntaxCallMode.SELECT).getSql(),
      "select * from lower(?,?) as result"
    )
    assertEquals(
      Parser.modifyJdbcCall("{call lower(?,?)}", true, ServerVersion.v11.getVersionNum(),
        EscapeSyntaxCallMode.CALL_IF_NO_RETURN).getSql(),
      "call lower(?,?)"
    )
    assertEquals(
      Parser.modifyJdbcCall("{call lower(?,?)}", true, ServerVersion.v11.getVersionNum(),
        EscapeSyntaxCallMode.CALL).getSql(),
      "call lower(?,?)"
    )
  }

  test("unterminatedEscape") {
    assertEquals(Parser.replaceProcessing("{oj ", true, false), "{oj ")
  }

  // pgjdbc: @Disabled(value = "returning in the select clause is hard to distinguish from insert ... returning *")
  test("insertSelectFakeReturning".ignore) {
    val query = "insert test(id, name) select 1, 'value' as RETURNING from test2"
    val qry: java.util.List[NativeQuery] = Parser.parseJdbcSql(query, true, true, true, true, true)
    val returningKeywordPresent = qry.get(0).command.isReturningKeywordPresent()
    assert(!returningKeywordPresent, "Query does not have returning clause " + query)
  }

  test("insertSelectReturning") {
    val query = "insert test(id, name) select 1, 'value' from test2 RETURNING id"
    val qry: java.util.List[NativeQuery] = Parser.parseJdbcSql(query, true, true, true, true, true)
    val returningKeywordPresent = qry.get(0).command.isReturningKeywordPresent()
    assert(returningKeywordPresent, "Query has a returning clause " + query)
  }

  test("insertReturningInWith") {
    val query =
      "with x as (insert into mytab(x) values(1) returning x) insert test(id, name) select 1, 'value' from test2"
    val qry: java.util.List[NativeQuery] = Parser.parseJdbcSql(query, true, true, true, true, true)
    val returningKeywordPresent = qry.get(0).command.isReturningKeywordPresent()
    assert(!returningKeywordPresent, "There's no top-level <<returning>> clause " + query)
  }

  test("insertBatchedReWriteOnConflict") {
    val query = "insert into test(id, name) values (:id,:name) ON CONFLICT (id) DO NOTHING"
    val qry = Parser.parseJdbcSql(query, true, true, true, true, true)
    val command: SqlCommand = qry.get(0).getCommand()
    assertEquals(command.getBatchRewriteValuesBraceOpenPosition(), 34)
    assertEquals(command.getBatchRewriteValuesBraceClosePosition(), 44)
  }

  test("insertBatchedReWriteOnConflictUpdateBind") {
    val query = "insert into test(id, name) values (?,?) ON CONFLICT (id) UPDATE SET name=?"
    val qry = Parser.parseJdbcSql(query, true, true, true, true, true)
    val command: SqlCommand = qry.get(0).getCommand()
    assert(!command.isBatchedReWriteCompatible(), "update set name=? is NOT compatible with insert rewrite")
  }

  test("insertBatchedReWriteOnConflictUpdateConstant") {
    val query = "insert into test(id, name) values (?,?) ON CONFLICT (id) UPDATE SET name='default'"
    val qry = Parser.parseJdbcSql(query, true, true, true, true, true)
    val command: SqlCommand = qry.get(0).getCommand()
    assert(command.isBatchedReWriteCompatible(), "update set name='default' is compatible with insert rewrite")
  }

  test("insertMultiInsert") {
    val query =
      "insert into test(id, name) values (:id,:name),(:id,:name) ON CONFLICT (id) DO NOTHING"
    val qry = Parser.parseJdbcSql(query, true, true, true, true, true)
    val command: SqlCommand = qry.get(0).getCommand()
    assertEquals(command.getBatchRewriteValuesBraceOpenPosition(), 34)
    assertEquals(command.getBatchRewriteValuesBraceClosePosition(), 56)
  }

  test("valuesTableParse") {
    var query = "insert into values_table (id, name) values (?,?)"
    var qry = Parser.parseJdbcSql(query, true, true, true, true, true)
    var command: SqlCommand = qry.get(0).getCommand()
    assertEquals(command.getBatchRewriteValuesBraceOpenPosition(), 43)
    assertEquals(command.getBatchRewriteValuesBraceClosePosition(), 49)

    query = "insert into table_values (id, name) values (?,?)"
    qry = Parser.parseJdbcSql(query, true, true, true, true, true)
    command = qry.get(0).getCommand()
    assertEquals(command.getBatchRewriteValuesBraceOpenPosition(), 43)
    assertEquals(command.getBatchRewriteValuesBraceClosePosition(), 49)
  }

  test("createTableParseWithOnDeleteClause") {
    val returningColumns = Array("*")
    val query =
      "create table \"testTable\" (\"id\" INT SERIAL NOT NULL PRIMARY KEY, \"foreignId\" INT REFERENCES \"otherTable\" (\"id\") ON DELETE NO ACTION)"
    val qry = Parser.parseJdbcSql(query, true, true, true, true, true, returningColumns*)
    val command: SqlCommand = qry.get(0).getCommand()
    assert(!command.isReturningKeywordPresent(), "No returning keyword should be present")
    assertEquals(command.getType(), SqlCommandType.CREATE)
  }

  test("createTableParseWithOnUpdateClause") {
    val returningColumns = Array("*")
    val query =
      "create table \"testTable\" (\"id\" INT SERIAL NOT NULL PRIMARY KEY, \"foreignId\" INT REFERENCES \"otherTable\" (\"id\")) ON UPDATE NO ACTION"
    val qry = Parser.parseJdbcSql(query, true, true, true, true, true, returningColumns*)
    val command: SqlCommand = qry.get(0).getCommand()
    assert(!command.isReturningKeywordPresent(), "No returning keyword should be present")
    assertEquals(command.getType(), SqlCommandType.CREATE)
  }

  test("alterTableParseWithOnDeleteClause") {
    val returningColumns = Array("*")
    val query =
      "alter table \"testTable\" ADD \"foreignId\" INT REFERENCES \"otherTable\" (\"id\") ON DELETE NO ACTION"
    val qry = Parser.parseJdbcSql(query, true, true, true, true, true, returningColumns*)
    val command: SqlCommand = qry.get(0).getCommand()
    assert(!command.isReturningKeywordPresent(), "No returning keyword should be present")
    assertEquals(command.getType(), SqlCommandType.ALTER)
  }

  test("alterTableParseWithOnUpdateClause") {
    val returningColumns = Array("*")
    val query =
      "alter table \"testTable\" ADD \"foreignId\" INT REFERENCES \"otherTable\" (\"id\") ON UPDATE RESTRICT"
    val qry = Parser.parseJdbcSql(query, true, true, true, true, true, returningColumns*)
    val command: SqlCommand = qry.get(0).getCommand()
    assert(!command.isReturningKeywordPresent(), "No returning keyword should be present")
    assertEquals(command.getType(), SqlCommandType.ALTER)
  }

  test("parseV14functions") {
    val returningColumns = Array("*")
    val query = "CREATE OR REPLACE FUNCTION asterisks(n int)\n" +
      "  RETURNS SETOF text\n" +
      "  LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE\n" +
      "BEGIN ATOMIC\n" +
      "SELECT repeat('*', g) FROM generate_series (1, n) g; \n" +
      "END;"
    val qry = Parser.parseJdbcSql(query, true, true, true, true, true, returningColumns*)
    assert(qry != null)
    assertEquals(qry.size(), 1, "There should only be one query returned here")
  }

end ParserTests
