/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.libpq

import bench.{Config, Db}
import _root_.libpq.enumerations.{ConnStatusType, ExecStatusType}
import _root_.libpq.functions.*
import _root_.libpq.structs.{PGconn, PGresult}
import scala.benchmark.*

import java.util.concurrent.TimeUnit
import scala.scalanative.unsafe.*

/** The end-to-end workloads of `bench.jdbc`, written directly against libpq with no JDBC layer: a floor for what any
  * driver could achieve against the same server. Benchmark names match `bench.jdbc` so the report can pair them.
  * Values are decoded from text much like a driver would (int parse, UTF-8 string, BigDecimal), except timestamps,
  * which are only decoded to a String, not parsed.
  */
object Pq {
  def connect(): Ptr[PGconn] = {
    val c = Zone(PQconnectdb(toCString(Config.conninfo)))
    if (PQstatus(c) != ConnStatusType.CONNECTION_OK) {
      val msg = fromCString(PQerrorMessage(c))
      PQfinish(c)
      throw new IllegalStateException(s"libpq connect failed: $msg")
    }
    c
  }

  def fail(conn: Ptr[PGconn], res: Ptr[PGresult]): Nothing = {
    val msg = fromCString(PQerrorMessage(conn)).trim
    if (res != null) PQclear(res)
    throw new IllegalStateException(s"libpq: $msg")
  }

  def expect(conn: Ptr[PGconn], res: Ptr[PGresult], st: ExecStatusType): Ptr[PGresult] =
    if (res == null || PQresultStatus(res) != st) fail(conn, res) else res

  def exec(conn: Ptr[PGconn], sql: String): Unit =
    PQclear(expect(conn, Zone(PQexec(conn, toCString(sql))), ExecStatusType.PGRES_COMMAND_OK))

  def prepare(conn: Ptr[PGconn], name: CString, sql: CString, nParams: Int): Unit =
    PQclear(expect(conn, PQprepare(conn, name, sql, nParams, null), ExecStatusType.PGRES_COMMAND_OK))

  def parseInt(p: CString): Int = {
    var i = 0
    var neg = false
    if (p(0) == '-') { neg = true; i = 1 }
    var n = 0
    while (p(i) != 0) { n = n * 10 + (p(i) - '0'); i += 1 }
    if (neg) -n else n
  }

  def read5(res: Ptr[PGresult], r: Int): Long = {
    val id = parseInt(PQgetvalue(res, r, 0))
    val name = fromCString(PQgetvalue(res, r, 1))
    val amount = new java.math.BigDecimal(fromCString(PQgetvalue(res, r, 2)))
    val created = fromCString(PQgetvalue(res, r, 3))
    val flag = !PQgetvalue(res, r, 4) == 't'.toByte
    id.toLong + name.length + amount.unscaledValue().longValue() + created.length + (if (flag) 1 else 0)
  }

  def read4(res: Ptr[PGresult], r: Int): Long = {
    val name = fromCString(PQgetvalue(res, r, 1))
    val amount = new java.math.BigDecimal(fromCString(PQgetvalue(res, r, 2)))
    parseInt(PQgetvalue(res, r, 0)).toLong + name.length + amount.unscaledValue().longValue() +
      (if (!PQgetvalue(res, r, 3) == 't'.toByte) 1 else 0)
  }

  def sumRows(res: Ptr[PGresult]): Long = {
    val n = PQntuples(res)
    var r = 0
    var sum = 0L
    while (r < n) { sum += read5(res, r); r += 1 }
    sum
  }

  def insertParams(k: Int)(using Zone): Ptr[CString] = {
    val vals = alloc[CString](4)
    vals(0) = toCString(k.toString)
    vals(1) = toCString("row-" + k)
    vals(2) = toCString(java.math.BigDecimal.valueOf(k * 137L, 2).toPlainString)
    vals(3) = toCString(java.time.Instant.ofEpochMilli(Db.EpochMs + k * 60000L).toString)
    vals
  }
}

import Pq.*

/** One libpq connection held for the whole trial (statements prepared in `prepare()`, see bench.jdbc.OnConnection). */
abstract class OnConnection {
  var conn: Ptr[PGconn] = null

  def prepare(): Unit = ()

  @Setup(Level.Trial) def openConnection(): Unit = {
    Db.seed()
    conn = Pq.connect()
    prepare()
  }

  @TearDown(Level.Trial) def closeConnection(): Unit = if (conn != null) PQfinish(conn)
}

@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Connect {
  @Setup(Level.Trial) def seed(): Unit = Db.seed()

  @Benchmark def run(): Int = {
    val c = Pq.connect()
    val status = PQstatus(c).value.toInt
    PQfinish(c)
    status
  }
}

@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Select1 extends OnConnection {
  @Benchmark def run(): Int = {
    val res = expect(conn, PQexec(conn, c"SELECT 1"), ExecStatusType.PGRES_TUPLES_OK)
    val v = parseInt(PQgetvalue(res, 0, 0))
    PQclear(res)
    v
  }
}

@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class PointPrepared extends OnConnection {
  var i = 0L

  override def prepare(): Unit =
    Pq.prepare(conn, c"pt", c"SELECT id, name, amount, created, flag FROM bench_rows WHERE id = $$1", 1)

  @Benchmark def run(): Long = Zone {
    i += 1
    val vals = alloc[CString](1)
    vals(0) = toCString(Db.key(i, Db.TableRows).toString)
    val res = expect(conn, PQexecPrepared(conn, c"pt", 1, vals, null, null, 0), ExecStatusType.PGRES_TUPLES_OK)
    val sum = sumRows(res)
    PQclear(res)
    sum
  }
}

@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Rows100 extends OnConnection {
  var i = 0L

  override def prepare(): Unit =
    Pq.prepare(conn, c"rng", c"SELECT id, name, amount, created, flag FROM bench_rows WHERE id BETWEEN $$1 AND $$2", 2)

  @Benchmark def run(): Long = Zone {
    i += 1
    val start = Db.key(i, Db.TableRows - 100)
    val vals = alloc[CString](2)
    vals(0) = toCString(start.toString)
    vals(1) = toCString((start + 99).toString)
    val res = expect(conn, PQexecPrepared(conn, c"rng", 2, vals, null, null, 0), ExecStatusType.PGRES_TUPLES_OK)
    val sum = sumRows(res)
    PQclear(res)
    sum
  }
}

@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class LargeResult extends OnConnection {
  @Param(Array("5", "4")) var columns: Int = 0

  @Benchmark def run(): Long = {
    val five = columns == 5
    val sql =
      if (five) c"SELECT id, name, amount, created, flag FROM bench_rows"
      else c"SELECT id, name, amount, flag FROM bench_rows"
    val res = expect(conn, PQexec(conn, sql), ExecStatusType.PGRES_TUPLES_OK)
    val n = PQntuples(res)
    var r = 0
    var sum = 0L
    while (r < n) { sum += (if (five) read5(res, r) else read4(res, r)); r += 1 }
    PQclear(res)
    if (n != Db.TableRows) throw new IllegalStateException(s"expected ${Db.TableRows} rows, got $n")
    sum
  }
}

/** Transfer only: libpq receives and parses all 100k rows, nothing is decoded (no JDBC counterpart). */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class LargeResultNoDecode extends OnConnection {
  @Benchmark def run(): Int = {
    val res = expect(conn, PQexec(conn, c"SELECT id, name, amount, created, flag FROM bench_rows"),
      ExecStatusType.PGRES_TUPLES_OK)
    val n = PQntuples(res)
    PQclear(res)
    n
  }
}

/** Shared by the two insert benchmarks: prepared insert, table truncated before each measurement iteration. */
abstract class Inserting extends OnConnection {
  override def prepare(): Unit =
    Pq.prepare(conn, c"ins", c"INSERT INTO bench_ins (id, name, amount, created) VALUES ($$1, $$2, $$3, $$4)", 4)

  @Setup(Level.Iteration) def truncate(): Unit = exec(conn, "TRUNCATE bench_ins")
}

/** All 1000 rows in one pipeline with a single sync, as pgjdbc's executeBatch sends them. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class BatchInsert extends Inserting {
  @Benchmark def run(): Int = {
    exec(conn, "BEGIN")
    if (PQenterPipelineMode(conn) != 1) fail(conn, null)
    Zone {
      var k = 0
      while (k < Db.BatchSize) {
        if (PQsendQueryPrepared(conn, c"ins", 4, insertParams(k), null, null, 0) != 1) fail(conn, null)
        k += 1
      }
    }
    if (PQpipelineSync(conn) != 1) fail(conn, null)
    var ok = 0
    var error: String = null
    var synced = false
    while (!synced) {
      val r = PQgetResult(conn)
      if (r != null) {
        val st = PQresultStatus(r)
        if (st == ExecStatusType.PGRES_PIPELINE_SYNC) synced = true
        else if (st == ExecStatusType.PGRES_COMMAND_OK) ok += 1
        else if (error == null) error = fromCString(PQerrorMessage(conn)).trim
        PQclear(r)
      }
    }
    if (PQexitPipelineMode(conn) != 1) fail(conn, null)
    if (error != null) throw new IllegalStateException(s"pipeline: $error")
    exec(conn, "COMMIT")
    if (ok != Db.BatchSize) throw new IllegalStateException(s"pipeline returned $ok results")
    ok
  }
}

/** One round trip per row inside a transaction: what a driver without pipelining would cost (no JDBC
  * counterpart; shows how much pgjdbc's batch pipelining saves).
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class BatchInsertSeq extends Inserting {
  @Benchmark def run(): Int = {
    exec(conn, "BEGIN")
    var k = 0
    while (k < Db.BatchSize) {
      Zone {
        PQclear(expect(conn, PQexecPrepared(conn, c"ins", 4, insertParams(k), null, null, 0),
          ExecStatusType.PGRES_COMMAND_OK))
      }
      k += 1
    }
    exec(conn, "COMMIT")
    k
  }
}
