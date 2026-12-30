/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.jdbc

import bench.{Config, Db}
import org.postgresql.PGConnection
import org.postgresql.largeobject.LargeObjectManager
import scala.benchmark.*

import java.io.{ByteArrayInputStream, OutputStream}
import java.math.BigDecimal
import java.nio.charset.StandardCharsets.UTF_8
import java.sql.{Connection, PreparedStatement, Statement, Timestamp}
import java.util.concurrent.TimeUnit
import javax.sql.XAConnection
import javax.transaction.xa.{XAResource, Xid}

/** Phase 3 (docs/BENCHMARK.md 3.C): writes, COPY, transactions, XA, large objects. */
object Writes {
  val InsertSql = "INSERT INTO bench_ins (id, name, amount, created) VALUES (?, ?, ?, ?)"

  def bindRow(ps: PreparedStatement, k: Int): Unit = {
    ps.setInt(1, k)
    ps.setString(2, "row-" + k)
    ps.setBigDecimal(3, BigDecimal.valueOf(k * 137L, 2))
    ps.setTimestamp(4, new Timestamp(Db.EpochMs + k * 60000L))
  }

  /** `bench_rows`-shaped COPY data for `n` rows, in COPY text or CSV format. */
  def copyData(n: Int, csv: Boolean): Array[Byte] = {
    val sb = new java.lang.StringBuilder
    val sep = if (csv) ',' else '\t'
    for (k <- 1 to n) {
      sb.append(k).append(sep).append("name-").append(k).append(sep)
        .append(BigDecimal.valueOf(k * 137L, 2).toPlainString).append(sep)
        .append("2024-01-01 00:00:00+00").append('\n')
    }
    sb.toString.getBytes(UTF_8)
  }
}

/** One row inserted per operation through a prepared statement, with autocommit (one transaction per row) or
  * inside a transaction committed at the end of each iteration. The table is truncated before each iteration.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class InsertSingle extends OnConnection {
  @Param(Array("autocommit", "transaction")) var mode: String = ""
  var ps: PreparedStatement = null
  var k = 0

  override def prepare(): Unit = {
    conn.setAutoCommit(mode == "autocommit")
    ps = conn.prepareStatement(Writes.InsertSql)
  }

  @Setup(Level.Iteration) def truncate(): Unit = {
    Db.exec(conn, "TRUNCATE bench_ins")
    if (!conn.getAutoCommit) conn.commit()
  }

  @TearDown(Level.Iteration) def commit(): Unit = {
    if (!conn.getAutoCommit) conn.commit()
    val n = Db.queryLong(conn, "SELECT count(*) FROM bench_ins")
    Db.check("inserted rows", n == k, s"$n rows for $k inserts")
    k = 0
  }

  @Benchmark def run(): Int = {
    k += 1
    Writes.bindRow(ps, k)
    ps.executeUpdate()
  }
}

/** `executeBatch` of `size` rows and a commit, with `reWriteBatchedInserts` off (one Bind/Execute per row) and on
  * (rows folded into multi-row INSERTs). The table is truncated before each iteration.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Batch extends OnConnection {
  @Param(Array("10", "100", "1000")) var size: Int = 0
  @Param(Array("false", "true")) var rewrite: String = ""
  var ps: PreparedStatement = null

  override def connectionProps: Seq[(String, String)] = Seq("reWriteBatchedInserts" -> rewrite)

  override def prepare(): Unit = {
    conn.setAutoCommit(false)
    ps = conn.prepareStatement(Writes.InsertSql)
    truncate()
    run()
    val n = Db.queryLong(conn, "SELECT count(*) FROM bench_ins")
    Db.check("batch rows", n == size, n)
  }

  @Setup(Level.Iteration) def truncate(): Unit = {
    Db.exec(conn, "TRUNCATE bench_ins")
    conn.commit()
  }

  @Benchmark def run(): Int = {
    var k = 0
    while (k < size) {
      Writes.bindRow(ps, k)
      ps.addBatch()
      k += 1
    }
    val counts = ps.executeBatch()
    conn.commit()
    counts.length
  }
}

/** An INSERT returning its generated key (`RETURN_GENERATED_KEYS`, which pgjdbc turns into `RETURNING *`). */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Returning extends OnConnection {
  var ps: PreparedStatement = null

  override def seed(): Unit = Db.seedE2E()

  override def prepare(): Unit = {
    ps = conn.prepareStatement("INSERT INTO bench_ret (name) VALUES (?)", Statement.RETURN_GENERATED_KEYS)
    truncate()
    Db.check("first key", run() == 1, "id != 1")
  }

  @Setup(Level.Iteration) def truncate(): Unit = Db.exec(conn, "TRUNCATE bench_ret RESTART IDENTITY")

  @Benchmark def run(): Int = {
    ps.setString(1, "r")
    ps.executeUpdate()
    val keys = ps.getGeneratedKeys()
    keys.next()
    val id = keys.getInt(1)
    keys.close()
    id
  }
}

/** `update`: an UPDATE by primary key; `deleteInsert`: a DELETE by key and the INSERT that restores the row (the
  * table stays the same size). Autocommit.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class UpdateDelete extends OnConnection {
  @Param(Array("update", "deleteInsert")) var op: String = ""
  var upd: PreparedStatement = null
  var del: PreparedStatement = null
  var ins: PreparedStatement = null
  var i = 0L

  override def seed(): Unit = Db.seedE2E()

  override def prepare(): Unit = {
    upd = conn.prepareStatement("UPDATE bench_upd SET v = v + 1 WHERE id = ?")
    del = conn.prepareStatement("DELETE FROM bench_upd WHERE id = ?")
    ins = conn.prepareStatement("INSERT INTO bench_upd (id, v, name) VALUES (?, 0, ?)")
    Db.check("affected rows", run() == (if (op == "update") 1 else 2), "not one row")
  }

  @Benchmark def run(): Int = {
    i += 1
    val id = Db.key(i, Db.UpdRows)
    if (op == "update") {
      upd.setInt(1, id)
      upd.executeUpdate()
    } else {
      del.setInt(1, id)
      val d = del.executeUpdate()
      ins.setInt(1, id)
      ins.setString(2, "u" + id)
      d + ins.executeUpdate()
    }
  }
}

/** COPY through `CopyManager`, 10k `bench_rows`-shaped rows (~0.4 MB) per operation: `inText`/`inCsv` stream a byte
  * array, `inRows` writes row by row with `CopyIn.writeToCopy`, `outText`/`outCsv` copy out to a counting stream.
  * Copy-in targets are truncated before each operation.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class Copy extends OnConnection {
  @Param(Array("inText", "inCsv", "inRows", "outText", "outCsv")) var kind: String = ""
  val Rows = 10000
  var data: Array[Byte] = Array.empty
  var rowBytes: Array[Array[Byte]] = Array.empty
  var copy: org.postgresql.copy.CopyManager = null

  override def seed(): Unit = Db.seedE2E()

  override def prepare(): Unit = {
    copy = conn.unwrap(classOf[PGConnection]).getCopyAPI()
    data = Writes.copyData(Rows, kind == "inCsv")
    rowBytes = new String(data, UTF_8).split("\n").map(l => (l + "\n").getBytes(UTF_8))
    truncate()
    val n = run()
    Db.check("copied rows", n == Rows, n)
    if (kind.startsWith("in")) {
      val c = Db.queryLong(conn, "SELECT count(*) FROM bench_copy")
      Db.check("table rows", c == Rows, c)
    }
  }

  @Setup(Level.Invocation) def truncate(): Unit = if (kind.startsWith("in")) Db.exec(conn, "TRUNCATE bench_copy")

  /** Discards the copied-out bytes; `copyOut` returns the row count, which the check verifies. */
  private val sink = new OutputStream {
    override def write(b: Int): Unit = ()
    override def write(b: Array[Byte], off: Int, len: Int): Unit = ()
  }

  @Benchmark def run(): Long = kind match {
    case "inText" => copy.copyIn("COPY bench_copy FROM STDIN", new ByteArrayInputStream(data))
    case "inCsv"  => copy.copyIn("COPY bench_copy FROM STDIN (FORMAT csv)", new ByteArrayInputStream(data))
    case "inRows" =>
      val in = copy.copyIn("COPY bench_copy FROM STDIN")
      var r = 0
      while (r < rowBytes.length) { val b = rowBytes(r); in.writeToCopy(b, 0, b.length); r += 1 }
      in.endCopy()
    case "outText" =>
      copy.copyOut(s"COPY (SELECT id, name, amount, created FROM bench_rows WHERE id <= $Rows) TO STDOUT", sink)
    case "outCsv" =>
      copy.copyOut(
        s"COPY (SELECT id, name, amount, created FROM bench_rows WHERE id <= $Rows) TO STDOUT (FORMAT csv)",
        sink
      )
  }
}

/** Transaction overhead around a trivial query: `commit` (SELECT 1 + COMMIT), `savepoint` (SAVEPOINT, SELECT 1,
  * RELEASE, COMMIT through the JDBC savepoint API), `autosave` (SELECT 1 + COMMIT with `autosave=always`, which makes
  * the driver set a savepoint before every query).
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Txn extends OnConnection {
  @Param(Array("commit", "savepoint", "autosave")) var kind: String = ""
  var ps: PreparedStatement = null

  override def connectionProps: Seq[(String, String)] =
    if (kind == "autosave") Seq("autosave" -> "always") else Nil

  override def prepare(): Unit = {
    conn.setAutoCommit(false)
    ps = conn.prepareStatement("SELECT 1")
    Db.check("result", run() == 1, "not 1")
  }

  @Benchmark def run(): Int = {
    val sp = if (kind == "savepoint") conn.setSavepoint() else null
    val rs = ps.executeQuery()
    rs.next()
    val v = rs.getInt(1)
    rs.close()
    if (sp != null) conn.releaseSavepoint(sp)
    conn.commit()
    v
  }
}

/** A two-phase commit through `PGXADataSource`: start, one INSERT, end, prepare, commit. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Xa {
  var xaConn: XAConnection = null
  var res: XAResource = null
  var conn: Connection = null
  var ps: PreparedStatement = null
  var n = 0L
  val runId: Long = System.nanoTime()

  final class BenchXid(id: Long) extends Xid {
    def getFormatId(): Int = 4242
    def getGlobalTransactionId(): Array[Byte] = s"bench-$runId-$id".getBytes(UTF_8)
    def getBranchQualifier(): Array[Byte] = Array[Byte](1)
  }

  @Setup(Level.Trial) def open(): Unit = {
    Db.seed()
    val ds = new org.postgresql.xa.PGXADataSource()
    ds.setURL(Config.jdbcUrl + "?sslmode=disable")
    ds.setUser(Config.user)
    ds.setPassword(Config.password)
    xaConn = ds.getXAConnection()
    res = xaConn.getXAResource()
    conn = xaConn.getConnection()
    ps = conn.prepareStatement(Writes.InsertSql)
    Db.withConnection(c => Db.exec(c, "TRUNCATE bench_ins"))
    run()
    Db.withConnection { c =>
      val rows = Db.queryLong(c, "SELECT count(*) FROM bench_ins")
      val left = Db.queryLong(c, "SELECT count(*) FROM pg_prepared_xacts")
      Db.check("xa commit", rows == 1 && left == 0, s"$rows rows, $left prepared left")
    }
  }

  @TearDown(Level.Trial) def close(): Unit = if (xaConn != null) xaConn.close()

  @Benchmark def run(): Int = {
    n += 1
    val xid = new BenchXid(n)
    res.start(xid, XAResource.TMNOFLAGS)
    Writes.bindRow(ps, n.toInt)
    ps.executeUpdate()
    res.end(xid, XAResource.TMSUCCESS)
    val vote = res.prepare(xid)
    res.commit(xid, false)
    vote
  }
}

/** Large objects, 1 MiB: `write` creates one, writes it and unlinks it (so the database does not grow), `read`
  * reads one back. Each operation is one transaction (large objects need one).
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class LargeObjects extends OnConnection {
  @Param(Array("write", "read")) var op: String = ""
  var lom: LargeObjectManager = null
  val payload: Array[Byte] = Array.tabulate(Db.WideBytes)(i => (i * 31).toByte)
  val buf = new Array[Byte](Db.WideBytes)
  var readOid = 0L

  override def prepare(): Unit = {
    conn.setAutoCommit(false)
    lom = conn.unwrap(classOf[PGConnection]).getLargeObjectAPI()
    readOid = lom.createLO()
    val lo = lom.open(readOid, LargeObjectManager.WRITE)
    lo.write(payload)
    lo.close()
    conn.commit()
    val n = { val lo2 = lom.open(readOid, LargeObjectManager.READ); val k = readAll(lo2); lo2.close(); conn.commit(); k }
    Db.check("read back", n == payload.length && java.util.Arrays.equals(buf, payload), n)
  }

  private def readAll(lo: org.postgresql.largeobject.LargeObject): Int = {
    var off = 0
    var r = 0
    while ({ r = lo.read(buf, off, buf.length - off); r > 0 }) off += r
    off
  }

  @TearDown(Level.Trial) def unlinkRead(): Unit = {
    lom.unlink(readOid)
    conn.commit()
  }

  @Benchmark def run(): Int =
    if (op == "write") {
      val oid = lom.createLO()
      val lo = lom.open(oid, LargeObjectManager.WRITE)
      lo.write(payload)
      lo.close()
      lom.unlink(oid)
      conn.commit()
      payload.length
    } else {
      val lo = lom.open(readOid, LargeObjectManager.READ)
      val n = readAll(lo)
      lo.close()
      conn.commit()
      n
    }
}
