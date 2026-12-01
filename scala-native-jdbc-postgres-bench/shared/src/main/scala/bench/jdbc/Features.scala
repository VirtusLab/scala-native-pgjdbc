/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.jdbc

import bench.Db
import org.postgresql.PGConnection
import scala.benchmark.*

import java.sql.{CallableStatement, Connection, PreparedStatement, ResultSet, Statement, Types}
import java.util.concurrent.TimeUnit

/** Phase 3 (docs/BENCHMARK.md 3.C): callable statements, metadata, LISTEN/NOTIFY, SSL, concurrency. */

/** `outParams`: `{call bench_out(?, ?, ?)}` with two OUT parameters; `refcursor`: a function returning a refcursor
  * over 100 rows, read through the ResultSet the driver opens for it (in a transaction, as refcursors need).
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Callable extends OnConnection {
  @Param(Array("outParams", "refcursor")) var kind: String = ""
  var cs: CallableStatement = null
  var i = 0L

  override def seed(): Unit = Db.seedE2E()

  override def prepare(): Unit = kind match {
    case "outParams" =>
      cs = conn.prepareCall("{call bench_out(?, ?, ?)}")
      cs.registerOutParameter(2, Types.INTEGER)
      cs.registerOutParameter(3, Types.VARCHAR)
      cs.setInt(1, 21)
      cs.execute()
      Db.check("out params", cs.getInt(2) == 42 && cs.getString(3) == "r21", s"${cs.getInt(2)}, ${cs.getString(3)}")
    case "refcursor" =>
      conn.setAutoCommit(false)
      cs = conn.prepareCall("{? = call bench_cursor(?)}")
      cs.registerOutParameter(1, Types.OTHER)
      cs.setInt(2, 100)
      val n = run()
      Db.check("refcursor rows", n == 100, n)
    case other => throw new IllegalArgumentException(other)
  }

  @Benchmark def run(): Long =
    if (kind == "outParams") {
      i += 1
      cs.setInt(1, i.toInt)
      cs.execute()
      cs.getInt(2).toLong + cs.getString(3).length
    } else {
      cs.execute()
      val rs = cs.getObject(1).asInstanceOf[ResultSet]
      var n = 0L
      while (rs.next()) { Rows.read5(rs); n += 1 }
      rs.close()
      conn.commit()
      n
    }
}

/** `DatabaseMetaData` calls: catalog queries plus the driver's client-side processing of their results. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Metadata extends OnConnection {
  @Param(Array("tables", "columns", "primaryKeys")) var call: String = ""

  override def seed(): Unit = Db.seedE2E()

  override def prepare(): Unit = {
    val n = run()
    call match {
      case "tables"      => Db.check("bench tables", n >= 9, n)
      case "columns"     => Db.check("bench_wide columns", n == 21, n)
      case "primaryKeys" => Db.check("bench_rows key columns", n == 1, n)
    }
  }

  @Benchmark def run(): Int = {
    val md = conn.getMetaData()
    val rs = call match {
      case "tables"      => md.getTables(null, "public", "bench%", Array("TABLE"))
      case "columns"     => md.getColumns(null, "public", "bench_wide", "%")
      case "primaryKeys" => md.getPrimaryKeys(null, "public", "bench_rows")
    }
    var n = 0
    while (rs.next()) { rs.getString(3); n += 1 }
    rs.close()
    n
  }
}

/** LISTEN/NOTIFY between two connections: `latency` sends one notification and waits for it on the listener
  * (`getNotifications(timeout)`); `burst` sends 100 in one statement and drains them all.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Notify {
  @Param(Array("latency", "burst")) var kind: String = ""
  var listener: Connection = null
  var pg: PGConnection = null
  var sender: Connection = null
  var st: Statement = null

  @Setup(Level.Trial) def open(): Unit = {
    Db.seed()
    listener = Db.connect()
    Db.exec(listener, "LISTEN bench_ch")
    pg = listener.unwrap(classOf[PGConnection])
    sender = Db.connect()
    st = sender.createStatement()
    val n = run()
    Db.check("notifications", n == (if (kind == "latency") 1 else 100), n)
  }

  @TearDown(Level.Trial) def close(): Unit = {
    if (sender != null) sender.close()
    if (listener != null) listener.close()
  }

  @Benchmark def run(): Int = {
    val expected = if (kind == "latency") 1 else 100
    if (kind == "latency") st.execute("NOTIFY bench_ch, 'x'")
    else st.execute("SELECT pg_notify('bench_ch', g::text) FROM generate_series(1, 100) g")
    var got = 0
    var waits = 0
    while (got < expected) {
      val ns = pg.getNotifications(1000)
      if (ns != null) got += ns.length
      waits += 1
      if (waits > 100) throw new IllegalStateException(s"only $got of $expected notifications arrived")
    }
    got
  }
}

/** Queries over TLS (`sslmode=require`): `select1` is the per-round-trip record-layer cost, `rows10k` the
  * throughput of decrypting a 10k-row result. Pair with `Select1` and `Scan`/`FetchSize` for the plain-TCP cost.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class SslQuery extends OnConnection {
  @Param(Array("select1", "rows10k")) var kind: String = ""
  var ps: PreparedStatement = null

  override def connectionProps: Seq[(String, String)] = Seq("sslmode" -> "require")

  override def prepare(): Unit = {
    val ssl = Db.queryLong(conn, "SELECT CASE WHEN ssl THEN 1 ELSE 0 END FROM pg_stat_ssl WHERE pid = pg_backend_pid()")
    Db.check("ssl in use", ssl == 1, ssl)
    ps = conn.prepareStatement(
      if (kind == "select1") "SELECT 1" else "SELECT id, name, amount, created, flag FROM bench_rows WHERE id <= 10000"
    )
  }

  @Benchmark def run(): Long = {
    val rs = ps.executeQuery()
    var sum = 0L
    if (kind == "select1") { rs.next(); sum = rs.getInt(1) }
    else while (rs.next()) sum += Rows.read5(rs)
    rs.close()
    sum
  }
}

/** Concurrency: N threads, each with its own connection, doing primary-key lookups. Reported as the average time
  * per operation per thread: flat as N grows means the driver scales (locks, shared timers, GC under parallel
  * allocation); the server's own contention is in both platforms' numbers alike.
  */
abstract class ConcurrentLookup extends OnConnection {
  var ps: PreparedStatement = null
  var i = 0L

  override def prepare(): Unit =
    ps = conn.prepareStatement("SELECT id, name, amount, created, flag FROM bench_rows WHERE id = ?")

  def lookup(): Long = {
    i += 1
    ps.setInt(1, Db.key(i + Thread.currentThread().getId * 104729, Db.TableRows))
    val rs = ps.executeQuery()
    var sum = 0L
    while (rs.next()) sum += Rows.read5(rs)
    rs.close()
    sum
  }
}

@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Concurrent1 extends ConcurrentLookup {
  @Benchmark @Threads(1) def run(): Long = lookup()
}

@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Concurrent4 extends ConcurrentLookup {
  @Benchmark @Threads(4) def run(): Long = lookup()
}

@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Concurrent8 extends ConcurrentLookup {
  @Benchmark @Threads(8) def run(): Long = lookup()
}

@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Concurrent16 extends ConcurrentLookup {
  @Benchmark @Threads(16) def run(): Long = lookup()
}
