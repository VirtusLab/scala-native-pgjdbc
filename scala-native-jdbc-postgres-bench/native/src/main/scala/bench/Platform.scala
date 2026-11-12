package bench

import libpq.enumerations.{ConnStatusType, ExecStatusType}
import libpq.functions.*
import libpq.structs.{PGconn, PGresult}

import scala.scalanative.unsafe.*

object Platform {
  val name = "Scala Native"
  val jdbcContender = "sn-jdbc (Native)"

  def info(cfg: Config): List[String] = {
    val v = PQlibVersion()
    List(s"libpq ${v / 10000}.${v % 10000}")
  }

  def extraContenders(cfg: Config): List[(String, List[Workload])] =
    List("libpq raw (Native)" -> new RawLibpqWorkloads(cfg).workloads)
}

/** The same workloads written directly against libpq with no JDBC layer:
  * a floor for what any libpq-backed driver could achieve. Values are decoded
  * from text much like a driver would (int parse, UTF-8 string, BigDecimal),
  * except timestamps, which are only decoded to String, not parsed.
  */
final class RawLibpqWorkloads(cfg: Config) {
  import JdbcWorkloads.{BatchSize, EpochMs, TableRows}

  private def connect(): Ptr[PGconn] = {
    val c = Zone(PQconnectdb(toCString(cfg.conninfo)))
    if (PQstatus(c) != ConnStatusType.CONNECTION_OK) {
      val msg = fromCString(PQerrorMessage(c))
      PQfinish(c)
      throw new IllegalStateException(s"libpq connect failed: $msg")
    }
    c
  }

  private def fail(conn: Ptr[PGconn], res: Ptr[PGresult]): Nothing = {
    val msg = fromCString(PQerrorMessage(conn)).trim
    if (res != null) PQclear(res)
    throw new IllegalStateException(s"libpq: $msg")
  }

  private def expect(conn: Ptr[PGconn], res: Ptr[PGresult], st: ExecStatusType): Ptr[PGresult] =
    if (res == null || PQresultStatus(res) != st) fail(conn, res) else res

  private def exec(conn: Ptr[PGconn], sql: String): Unit =
    PQclear(expect(conn, Zone(PQexec(conn, toCString(sql))), ExecStatusType.PGRES_COMMAND_OK))

  private def parseInt(p: CString): Int = {
    var i = 0
    var neg = false
    if (p(0) == '-') { neg = true; i = 1 }
    var n = 0
    while (p(i) != 0) { n = n * 10 + (p(i) - '0'); i += 1 }
    if (neg) -n else n
  }

  private def readRow(res: Ptr[PGresult], r: Int): Long = {
    val id = parseInt(PQgetvalue(res, r, 0))
    val name = fromCString(PQgetvalue(res, r, 1))
    val amount = new java.math.BigDecimal(fromCString(PQgetvalue(res, r, 2)))
    val created = fromCString(PQgetvalue(res, r, 3))
    val flag = !PQgetvalue(res, r, 4) == 't'.toByte
    id.toLong + name.length + amount.unscaledValue().longValue() + created.length + (if (flag) 1 else 0)
  }

  private def consumeRows(res: Ptr[PGresult]): Int = {
    val n = PQntuples(res)
    var r = 0
    while (r < n) { Blackhole.consume(readRow(res, r)); r += 1 }
    n
  }

  private abstract class OnConn(val name: String, val warmup: Int, val iters: Int)
      extends Workload {
    protected var conn: Ptr[PGconn] = null
    override def setup(): Unit = conn = connect()
    override def teardown(): Unit = if (conn != null) PQfinish(conn)
  }

  private val connectW = new Workload {
    val name = "connect"
    val warmup = cfg.n(5)
    val iters = cfg.n(50)
    def op(i: Int): Unit = PQfinish(connect())
  }

  private val select1 = new OnConn("select1", cfg.n(500), cfg.n(5000)) {
    def op(i: Int): Unit = {
      val res = expect(conn, PQexec(conn, c"SELECT 1"), ExecStatusType.PGRES_TUPLES_OK)
      Blackhole.consume(parseInt(PQgetvalue(res, 0, 0)))
      PQclear(res)
    }
  }

  private val pointPrepared = new OnConn("pointPrepared", cfg.n(500), cfg.n(5000)) {
    override def setup(): Unit = {
      super.setup()
      PQclear(expect(conn, PQprepare(conn, c"pt",
        c"SELECT id, name, amount, created, flag FROM bench_rows WHERE id = $$1", 1, null),
        ExecStatusType.PGRES_COMMAND_OK))
    }
    def op(i: Int): Unit = Zone {
      val vals = alloc[CString](1)
      vals(0) = toCString((1 + (i * 7919) % TableRows).toString)
      val res = expect(conn, PQexecPrepared(conn, c"pt", 1, vals, null, null, 0),
        ExecStatusType.PGRES_TUPLES_OK)
      consumeRows(res)
      PQclear(res)
    }
  }

  private val rows100 = new OnConn("rows100", cfg.n(100), cfg.n(2000)) {
    override val rowsPerOp = 100
    override def setup(): Unit = {
      super.setup()
      PQclear(expect(conn, PQprepare(conn, c"rng",
        c"SELECT id, name, amount, created, flag FROM bench_rows WHERE id BETWEEN $$1 AND $$2", 2, null),
        ExecStatusType.PGRES_COMMAND_OK))
    }
    def op(i: Int): Unit = Zone {
      val start = 1 + (i * 7919) % (TableRows - 100)
      val vals = alloc[CString](2)
      vals(0) = toCString(start.toString)
      vals(1) = toCString((start + 99).toString)
      val res = expect(conn, PQexecPrepared(conn, c"rng", 2, vals, null, null, 0),
        ExecStatusType.PGRES_TUPLES_OK)
      consumeRows(res)
      PQclear(res)
    }
  }

  private def largeResultW(name: String, sql: CString, consume: Ptr[PGresult] => Int) =
    new OnConn(name, cfg.n(5), cfg.n(10)) {
      override val rowsPerOp = TableRows
      def op(i: Int): Unit = {
        val res = expect(conn, PQexec(conn, sql), ExecStatusType.PGRES_TUPLES_OK)
        val n = consume(res)
        PQclear(res)
        if (n != TableRows) throw new IllegalStateException(s"expected $TableRows rows, got $n")
      }
    }

  private val largeResult = largeResultW(
    "largeResult",
    c"SELECT id, name, amount, created, flag FROM bench_rows",
    consumeRows
  )

  private val largeResult4col = largeResultW(
    "largeResult4col",
    c"SELECT id, name, amount, flag FROM bench_rows",
    res => {
      val n = PQntuples(res)
      var r = 0
      while (r < n) {
        val name = fromCString(PQgetvalue(res, r, 1))
        val amount = new java.math.BigDecimal(fromCString(PQgetvalue(res, r, 2)))
        Blackhole.consume(
          parseInt(PQgetvalue(res, r, 0)).toLong + name.length +
            amount.unscaledValue().longValue() + (if (!PQgetvalue(res, r, 3) == 't'.toByte) 1 else 0)
        )
        r += 1
      }
      n
    }
  )

  /** Transfer only: libpq receives and parses all 100k rows, nothing is decoded. */
  private val largeResultNoDecode = largeResultW(
    "largeResultNoDecode",
    c"SELECT id, name, amount, created, flag FROM bench_rows",
    res => PQntuples(res)
  )

  private def insertParams(k: Int)(using Zone): Ptr[CString] = {
    val vals = alloc[CString](4)
    vals(0) = toCString(k.toString)
    vals(1) = toCString("row-" + k)
    vals(2) = toCString(java.math.BigDecimal.valueOf(k * 137L, 2).toPlainString)
    vals(3) = toCString(java.time.Instant.ofEpochMilli(EpochMs + k * 60000L).toString)
    vals
  }

  private abstract class BatchInsert(name: String)
      extends OnConn(name, cfg.n(20), cfg.n(20)) {
    override val rowsPerOp = BatchSize
    override def setup(): Unit = {
      super.setup()
      PQclear(expect(conn, PQprepare(conn, c"ins",
        c"INSERT INTO bench_ins (id, name, amount, created) VALUES ($$1, $$2, $$3, $$4)", 4, null),
        ExecStatusType.PGRES_COMMAND_OK))
    }
    override def before(i: Int): Unit = exec(conn, "TRUNCATE bench_ins")
  }

  /** One round trip per row, like the current sn-jdbc engine. */
  private val batchInsertSeq = new BatchInsert("batchInsertSeq1000") {
    def op(i: Int): Unit = {
      exec(conn, "BEGIN")
      var k = 0
      while (k < BatchSize) {
        Zone {
          PQclear(expect(conn, PQexecPrepared(conn, c"ins", 4, insertParams(k), null, null, 0),
            ExecStatusType.PGRES_COMMAND_OK))
        }
        k += 1
      }
      exec(conn, "COMMIT")
    }
  }

  /** All rows in one pipeline and a single sync, like pgjdbc's executeBatch. */
  private val batchInsert = new BatchInsert("batchInsert1000") {
    def op(i: Int): Unit = {
      exec(conn, "BEGIN")
      if (PQenterPipelineMode(conn) != 1) fail(conn, null)
      Zone {
        var k = 0
        while (k < BatchSize) {
          if (PQsendQueryPrepared(conn, c"ins", 4, insertParams(k), null, null, 0) != 1)
            fail(conn, null)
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
      if (ok != BatchSize) throw new IllegalStateException(s"pipeline returned $ok results")
    }
  }

  val workloads: List[Workload] =
    List(connectW, select1, pointPrepared, rows100, largeResult, largeResult4col,
      largeResultNoDecode, batchInsert, batchInsertSeq)
}
