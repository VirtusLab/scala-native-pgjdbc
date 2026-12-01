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

/** Phase 3 libpq floors, for the workloads libpq expresses directly. Names and parameters match `bench.jdbc` so the
  * report pairs them. Binary transfer is JDBC-only here (libpq would need hand-written binary decoders), so the
  * scans exist with `transfer=text` only.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class ConnectAuth {
  @Param(Array("trust", "md5", "scram", "scramSsl")) var auth: String = ""
  var conninfo: String = ""

  @Setup(Level.Trial) def prepare(): Unit = {
    Db.seed()
    conninfo = auth match {
      case "trust"    => Config.conninfo("bench_trust", "", "disable")
      case "md5"      => Config.conninfo("bench_md5", "test", "disable")
      case "scram"    => Config.conninfo(Config.user, Config.password, "disable")
      case "scramSsl" => Config.conninfo(Config.user, Config.password, "require")
      case other      => throw new IllegalArgumentException(other)
    }
    val c = open()
    Db.check(s"$auth ssl", (PQsslInUse(c) == 1) == (auth == "scramSsl"), PQsslInUse(c))
    PQfinish(c)
  }

  private def open(): Ptr[PGconn] = {
    val c = Zone(PQconnectdb(toCString(conninfo)))
    if (PQstatus(c) != ConnStatusType.CONNECTION_OK) {
      val msg = fromCString(PQerrorMessage(c))
      PQfinish(c)
      throw new IllegalStateException(s"libpq connect failed: $msg")
    }
    c
  }

  @Benchmark def run(): Int = {
    val c = open()
    val s = PQstatus(c).value.toInt
    PQfinish(c)
    s
  }
}

object WideText {
  def parseLong(p: CString): Long = {
    var i = 0
    var neg = false
    if (p(0) == '-') { neg = true; i = 1 }
    var n = 0L
    while (p(i) != 0) { n = n * 10 + (p(i) - '0'); i += 1 }
    if (neg) -n else n
  }

  /** Decodes every column of row `r` from text, per `bench.jdbc.Wide` kind codes (timestamps and dates stay text). */
  def read(res: Ptr[PGresult], r: Int, kinds: Array[Char]): Long = {
    var sum = 0L
    var i = 0
    while (i < kinds.length) {
      val v = PQgetvalue(res, r, i)
      sum += (kinds(i) match {
        case 'i' | 'l' => parseLong(v)
        case 's'       => fromCString(v).length.toLong
        case 'n'       => new java.math.BigDecimal(fromCString(v)).unscaledValue().longValue()
        case 't' | 'D' => fromCString(v).length.toLong
        case 'b'       => if (!v == 't'.toByte) 1L else 0L
        case 'd'       => java.lang.Double.parseDouble(fromCString(v)).toLong
        case 'u'       => java.util.UUID.fromString(fromCString(v)).getLeastSignificantBits
      })
      i += 1
    }
    sum
  }
}

/** `bench.jdbc.Scan` on libpq: a prepared statement, text results decoded per column. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Scan extends OnConnection {
  @Param(Array("1", "100", "10000")) var rows: Int = 0
  @Param(Array("1", "4", "20")) var cols: Int = 0
  @Param(Array("text")) var transfer: String = ""
  var kinds: Array[Char] = Array.empty
  var param: CString = null
  val zone: Zone = Zone.open()

  override def prepare(): Unit = {
    Db.seedE2E()
    kinds = bench.jdbc.Wide.kinds(cols)
    Pq.prepare(conn, c"scan", toCString(s"SELECT ${bench.jdbc.Wide.columns(cols)} FROM bench_wide WHERE id <= $$1")(using zone), 1)
    param = toCString(rows.toString)(using zone)
    val res = exec()
    Db.check("rows", PQntuples(res) == rows, PQntuples(res))
    PQclear(res)
  }

  private def exec(): Ptr[PGresult] = {
    val vals = stackalloc[CString](1)
    vals(0) = param
    Pq.expect(conn, PQexecPrepared(conn, c"scan", 1, vals, null, null, 0), ExecStatusType.PGRES_TUPLES_OK)
  }

  @Benchmark def run(): Long = {
    val res = exec()
    val n = PQntuples(res)
    var r = 0
    var sum = 0L
    while (r < n) { sum += WideText.read(res, r, kinds); r += 1 }
    PQclear(res)
    sum
  }
}

/** `bench.jdbc.ScanMillion` on libpq, text results. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class ScanMillion extends OnConnection {
  @Param(Array("text")) var transfer: String = ""
  val kinds: Array[Char] = Array('i', 's', 'n', 't')

  override def prepare(): Unit = {
    Db.seedE2E()
    Pq.prepare(conn, c"million", c"SELECT id, name, amount, created FROM bench_million", 0)
  }

  @Benchmark def run(): Long = {
    val res = Pq.expect(conn, PQexecPrepared(conn, c"million", 0, null, null, null, 0), ExecStatusType.PGRES_TUPLES_OK)
    val n = PQntuples(res)
    var r = 0
    var sum = 0L
    while (r < n) { sum += WideText.read(res, r, kinds); r += 1 }
    PQclear(res)
    sum
  }
}
