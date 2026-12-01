/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.jdbc

import bench.{Config, Db}
import scala.benchmark.*

import java.sql.{Connection, PreparedStatement, SQLException}
import java.util.Properties
import java.util.concurrent.TimeUnit
import javax.sql.PooledConnection

/** Phase 3 (docs/BENCHMARK.md 3.C): connections, query protocol modes, timeouts and cancel. */

/** Open and close a connection with each authentication method. `scramSsl` adds a TLS handshake
  * (`sslmode=require`, no certificate verification): our OpenSSL-backed socket against the JDK's TLS.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class ConnectAuth {
  @Param(Array("trust", "md5", "scram", "scramSsl")) var auth: String = ""

  var props: Seq[(String, String)] = Nil

  @Setup(Level.Trial) def prepare(): Unit = {
    Db.seed()
    props = auth match {
      case "trust"    => Seq("user" -> "bench_trust", "password" -> "")
      case "md5"      => Seq("user" -> "bench_md5", "password" -> "test")
      case "scram"    => Nil
      case "scramSsl" => Seq("sslmode" -> "require")
      case other      => throw new IllegalArgumentException(other)
    }
    val c = Db.connect(props*)
    try {
      val user = Db.queryString(c, "SELECT current_user")
      val ssl = Db.queryLong(c, "SELECT CASE WHEN ssl THEN 1 ELSE 0 END FROM pg_stat_ssl WHERE pid = pg_backend_pid()")
      Db.check(s"$auth user", user == (if (auth == "trust") "bench_trust" else if (auth == "md5") "bench_md5" else "test"), user)
      Db.check(s"$auth ssl", (ssl == 1L) == (auth == "scramSsl"), ssl)
    } finally c.close()
  }

  @Benchmark def run(): Boolean = {
    val c = Db.connect(props*)
    val closed = c.isClosed()
    c.close()
    closed
  }
}

/** A logical connection from a `PGConnectionPoolDataSource`'s pooled connection: checkout and close, no network
  * connect. pgjdbc's pooled connection resets nothing on the server, so this is the driver-side cost of a pool.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class PooledCheckout {
  var pooled: PooledConnection = null

  @Setup(Level.Trial) def open(): Unit = {
    Db.seed()
    val ds = new org.postgresql.ds.PGConnectionPoolDataSource()
    ds.setURL(Config.jdbcUrl + "?sslmode=disable")
    ds.setUser(Config.user)
    ds.setPassword(Config.password)
    pooled = ds.getPooledConnection()
  }

  @TearDown(Level.Trial) def close(): Unit = if (pooled != null) pooled.close()

  @Benchmark def run(): Boolean = {
    val c = pooled.getConnection()
    val ro = c.isReadOnly()
    c.close()
    ro
  }
}

/** `Connection.isValid`: what pools call before handing out a connection (an empty query round trip). */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class IsValid extends OnConnection {
  @Benchmark def run(): Boolean = conn.isValid(5)
}

/** A primary-key lookup under each query protocol: `extended` is the default (unnamed statements for the first
  * 4 executions, then a server-prepared one), `unnamed` never server-prepares (`prepareThreshold=0`), `simple`
  * inlines the parameters into a simple query (`preferQueryMode=simple`).
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class ProtocolMode {
  @Param(Array("extended", "unnamed", "simple")) var mode: String = ""

  var conn: Connection = null
  var ps: PreparedStatement = null
  var i = 0L

  @Setup(Level.Trial) def open(): Unit = {
    Db.seed()
    conn = mode match {
      case "extended" => Db.connect()
      case "unnamed"  => Db.connect("prepareThreshold" -> "0")
      case "simple"   => Db.connect("preferQueryMode" -> "simple")
      case other      => throw new IllegalArgumentException(other)
    }
    ps = conn.prepareStatement("SELECT id, name, amount, created, flag FROM bench_rows WHERE id = ?")
    ps.setInt(1, 42)
    val rs = ps.executeQuery()
    Db.check("lookup", rs.next() && rs.getInt(1) == 42 && rs.getString(2).startsWith("name-42"), "row 42")
    rs.close()
  }

  @TearDown(Level.Trial) def close(): Unit = if (conn != null) conn.close()

  @Benchmark def run(): Long = {
    i += 1
    ps.setInt(1, Db.key(i, Db.TableRows))
    val rs = ps.executeQuery()
    var sum = 0L
    while (rs.next()) sum += Rows.read5(rs)
    rs.close()
    sum
  }
}

/** The overhead of a query timeout on a fast query: `timeout` = 10 arms and disarms the driver's cancel timer
  * around every execution (`SharedTimer`, our `java.util.Timer` shim on Native); 0 does not.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class QueryTimeout extends OnConnection {
  @Param(Array("0", "10")) var timeout: Int = 0
  var ps: PreparedStatement = null

  override def prepare(): Unit = {
    ps = conn.prepareStatement("SELECT 1")
    ps.setQueryTimeout(timeout)
  }

  @Benchmark def run(): Int = {
    val rs = ps.executeQuery()
    rs.next()
    val v = rs.getInt(1)
    rs.close()
    v
  }
}

/** Cancel latency: `pg_sleep(5)` with a 1-second query timeout. Each operation takes about 1 s; the time above
  * 1000 ms is the driver's timer firing, the cancel request on a new connection, and the error reaching the caller.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class CancelLatency extends OnConnection {
  var ps: PreparedStatement = null

  override def prepare(): Unit = {
    ps = conn.prepareStatement("SELECT pg_sleep(5)")
    ps.setQueryTimeout(1)
  }

  @Benchmark def run(): String =
    try {
      ps.executeQuery().close()
      throw new IllegalStateException("pg_sleep(5) was not cancelled after 1 s")
    } catch {
      case e: SQLException =>
        // 57014 = query_canceled
        if (e.getSQLState != "57014") throw e
        e.getSQLState
    }
}
