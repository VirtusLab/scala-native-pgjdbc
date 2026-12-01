/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.jdbc

import bench.Db
import scala.benchmark.*

import java.math.BigDecimal
import java.sql.{Connection, PreparedStatement, ResultSet, Statement, Timestamp}
import java.util.concurrent.TimeUnit

/** End-to-end JDBC benchmarks against the benchmark server, identical on both platforms: pgjdbc 42.7.10 on the
  * JVM, our port of it on Native. Each benchmark returns a value derived from everything it read, so no decoding
  * can be optimised away.
  */
object Rows {

  /** Reads every column of a `bench_rows` row through the typed getters. */
  def read5(rs: ResultSet): Long =
    rs.getInt(1).toLong +
      rs.getString(2).length +
      rs.getBigDecimal(3).unscaledValue().longValue() +
      rs.getTimestamp(4).getTime() +
      (if (rs.getBoolean(5)) 1 else 0)

  /** `read5` without the timestamp column (`SELECT id, name, amount, flag`). */
  def read4(rs: ResultSet): Long =
    rs.getInt(1).toLong + rs.getString(2).length +
      rs.getBigDecimal(3).unscaledValue().longValue() +
      (if (rs.getBoolean(4)) 1 else 0)
}

/** One connection held for the whole trial. Subclasses prepare their statements in `prepare()`, called from the
  * single trial `@Setup`: JMH does not specify the order of several `@Setup` methods of the same level.
  */
abstract class OnConnection {
  var conn: Connection = null

  /** Creates the tables the benchmark reads: phase 1's by default, `Db.seedE2E()` for phase 3. */
  def seed(): Unit = Db.seed()

  /** Extra connection properties (e.g. `binaryTransfer`, `autosave`). */
  def connectionProps: Seq[(String, String)] = Nil

  def prepare(): Unit = ()

  @Setup(Level.Trial) def openConnection(): Unit = {
    seed()
    conn = Db.connect(connectionProps*)
    prepare()
  }

  @TearDown(Level.Trial) def closeConnection(): Unit = if (conn != null) conn.close()
}

/** Open and close a connection: TCP connect, startup, SCRAM-SHA-256 authentication, parameter status, close. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Connect {
  @Setup(Level.Trial) def seed(): Unit = Db.seed()

  @Benchmark def run(): Boolean = {
    val c = Db.connect()
    val closed = c.isClosed()
    c.close()
    closed
  }
}

/** The smallest round trip: `SELECT 1` through a `Statement`. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Select1 extends OnConnection {
  var st: Statement = null

  override def prepare(): Unit = st = conn.createStatement()

  @Benchmark def run(): Int = {
    val rs = st.executeQuery("SELECT 1")
    rs.next()
    val v = rs.getInt(1)
    rs.close()
    v
  }
}

/** A primary-key lookup through a `PreparedStatement` (server-prepared after pgjdbc's prepareThreshold of 5). */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class PointPrepared extends OnConnection {
  var ps: PreparedStatement = null
  var i = 0L

  override def prepare(): Unit =
    ps = conn.prepareStatement("SELECT id, name, amount, created, flag FROM bench_rows WHERE id = ?")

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

/** A 100-row range read through a `PreparedStatement`, 5 columns decoded per row. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Rows100 extends OnConnection {
  var ps: PreparedStatement = null
  var i = 0L

  override def prepare(): Unit =
    ps = conn.prepareStatement("SELECT id, name, amount, created, flag FROM bench_rows WHERE id BETWEEN ? AND ?")

  @Benchmark def run(): Long = {
    i += 1
    val start = Db.key(i, Db.TableRows - 100)
    ps.setInt(1, start)
    ps.setInt(2, start + 99)
    val rs = ps.executeQuery()
    var sum = 0L
    while (rs.next()) sum += Rows.read5(rs)
    rs.close()
    sum
  }
}

/** The whole 100k-row table in one result set, all rows decoded. `columns` = 4 leaves out the timestamp. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class LargeResult extends OnConnection {
  @Param(Array("5", "4")) var columns: Int = 0
  var st: Statement = null

  override def prepare(): Unit = st = conn.createStatement()

  @Benchmark def run(): Long = {
    val five = columns == 5
    val rs = st.executeQuery(
      if (five) "SELECT id, name, amount, created, flag FROM bench_rows"
      else "SELECT id, name, amount, flag FROM bench_rows"
    )
    var sum = 0L
    var n = 0
    while (rs.next()) {
      sum += (if (five) Rows.read5(rs) else Rows.read4(rs))
      n += 1
    }
    rs.close()
    if (n != Db.TableRows) throw new IllegalStateException(s"expected ${Db.TableRows} rows, got $n")
    sum
  }
}

/** 1000 rows inserted with `addBatch`/`executeBatch` and committed, into an unlogged table.
  *
  * The table is truncated before each measurement iteration, not before each operation as the old harness did:
  * a per-invocation fixture would put a server round trip between every two measured operations. Within one
  * iteration the table grows by a few hundred thousand rows at most.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class BatchInsert extends OnConnection {
  var ps: PreparedStatement = null

  override def prepare(): Unit = {
    conn.setAutoCommit(false)
    ps = conn.prepareStatement("INSERT INTO bench_ins (id, name, amount, created) VALUES (?, ?, ?, ?)")
  }

  @Setup(Level.Iteration) def truncate(): Unit = {
    val st = conn.createStatement()
    st.execute("TRUNCATE bench_ins")
    st.close()
    conn.commit()
  }

  @Benchmark def run(): Int = {
    var k = 0
    while (k < Db.BatchSize) {
      ps.setInt(1, k)
      ps.setString(2, "row-" + k)
      ps.setBigDecimal(3, BigDecimal.valueOf(k * 137L, 2))
      ps.setTimestamp(4, new Timestamp(Db.EpochMs + k * 60000L))
      ps.addBatch()
      k += 1
    }
    val counts = ps.executeBatch()
    conn.commit()
    if (counts.length != Db.BatchSize) throw new IllegalStateException(s"batch returned ${counts.length} counts")
    counts.length
  }
}
