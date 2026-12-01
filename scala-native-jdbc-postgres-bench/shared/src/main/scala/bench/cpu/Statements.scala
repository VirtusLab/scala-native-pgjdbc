/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.cpu

import scala.benchmark.*

import org.postgresql.core.Parser
import org.postgresql.util.MD5Digest

import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.TimeUnit

/** `Parser.parseJdbcSql`: every statement the application prepares or executes passes through it once (or once
  * per cache miss). Shapes cover the lexer's branches: placeholders, quotes and comments, dollar quoting, JDBC
  * escapes and multiple statements.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
class SqlParse {
  @Param(Array("simple", "params", "quoted", "dollar", "escapes", "multi")) var shape: String = ""

  var sql: String = ""

  @Setup(Level.Trial) def prepare(): Unit = {
    sql = shape match {
      case "simple" => "SELECT id, name, amount, created, flag FROM bench_rows WHERE id = ?"
      case "params" =>
        "INSERT INTO bench_ins (id, name, amount, created) VALUES " +
          (1 to 10).map(_ => "(?, ?, ?, ?)").mkString(", ")
      case "quoted" =>
        "SELECT 'it''s a ? not a param', \"Quoted \"\"Col\"\"\" -- comment with ?\n" +
          "FROM t /* block ? comment /* nested */ */ WHERE a = ? AND b = E'\\'?' AND c = ?"
      case "dollar" =>
        "CREATE FUNCTION f(x int) RETURNS int AS $body$ BEGIN RETURN x + 1; -- ? \n END $body$ LANGUAGE plpgsql"
      case "escapes" =>
        "SELECT {fn ucase(name)}, {fn now()} FROM bench_rows WHERE created > {ts '2024-01-01 00:00:00'} " +
          "AND id = ? {limit 10}"
      case "multi" =>
        "BEGIN; UPDATE a SET x = ? WHERE id = ?; DELETE FROM b WHERE id = ?; INSERT INTO c VALUES (?); COMMIT"
      case other => throw new IllegalArgumentException(other)
    }
    val expected = Map("simple" -> 1, "params" -> 40, "quoted" -> 2, "dollar" -> 0, "escapes" -> 1, "multi" -> 4)(shape)
    val qs = Parser.parseJdbcSql(sql, true, true, true, false, false)
    var bound = 0
    qs.forEach(q => bound += q.bindPositions.length)
    Inputs.check(s"parse($shape) placeholders", bound == expected, bound)
  }

  /** What `prepareStatement` does: parse with parameters, split statements, no batch rewrite, no RETURNING. */
  @Benchmark def parse(): AnyRef = Parser.parseJdbcSql(sql, true, true, true, false, false)

  /** JDBC escape processing (`{fn ...}`, `{ts ...}`, `{limit}`), run before parsing when escapes are enabled. */
  @Benchmark def replaceProcessing(): String = Parser.replaceProcessing(sql, true, true)
}

/** The CPU side of authentication. SCRAM-SHA-256 is PostgreSQL's default: the client derives its proof with
  * PBKDF2-HMAC-SHA-256 at the server's iteration count (4096 by default), once per connection.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Auth {
  var password: Array[Char] = "test".toCharArray
  var salt: Array[Byte] = Array.tabulate(16)(i => (i * 7 + 3).toByte)
  var authMessage: String =
    "n=,r=rOprNGfwEbeRWgbNEkqO,r=rOprNGfwEbeRWgbNEkqO%hvYDpWUa2RaTCAfuxFIlj)hNlF$k0," +
      "s=W22ZaJ0SNY7soEsUEjb6gQ==,i=4096,c=biws,r=rOprNGfwEbeRWgbNEkqO%hvYDpWUa2RaTCAfuxFIlj)hNlF$k0"
  var user: Array[Byte] = "test".getBytes(UTF_8)
  var passwordBytes: Array[Byte] = "test".getBytes(UTF_8)
  var md5Salt: Array[Byte] = Array[Byte](1, 2, 3, 4)

  @Setup(Level.Trial) def prepare(): Unit = {
    // expected values computed independently with Python's hashlib/hmac
    val proof = scramClientProof().map(b => f"${b & 0xff}%02x").mkString
    Inputs.check("scramClientProof", proof == "1d1d5924620372ec470ace806b1482fee9b19c73b7a3977ddc2d9634528b5563", proof)
    val md5Text = new String(md5(), UTF_8)
    Inputs.check("md5", md5Text == "md5711ba76bf0ed35b78828edd2ac265177", md5Text)
  }

  @Benchmark def scramClientProof(): Array[Byte] = ScramProof.compute(password, salt, 4096, authMessage)
  @Benchmark def md5(): Array[Byte] = MD5Digest.encode(user, passwordBytes, md5Salt)
}
