package bench

import java.math.BigDecimal
import java.sql.{Connection, PreparedStatement, ResultSet, Statement, Timestamp}
import java.util.Properties

/** Workloads driven purely through java.sql, so the identical code runs
  * against real pgjdbc on the JVM and against our driver on Native.
  */
final class JdbcWorkloads(cfg: Config) {
  import JdbcWorkloads.*

  private val driver = new org.postgresql.Driver()

  def connect(): Connection = {
    val p = new Properties()
    p.setProperty("user", cfg.user)
    p.setProperty("password", cfg.password)
    val c = driver.connect(cfg.jdbcUrl, p)
    if (c == null) throw new IllegalStateException(s"driver rejected ${cfg.jdbcUrl}")
    c
  }

  /** Creates and fills `bench_rows` unless it already holds the expected data. */
  def seed(): Unit = {
    val c = connect()
    try {
      val st = c.createStatement()
      try {
        st.execute(
          "CREATE TABLE IF NOT EXISTS bench_rows (id int PRIMARY KEY, name text NOT NULL, " +
            "amount numeric(12,2) NOT NULL, created timestamptz NOT NULL, flag boolean NOT NULL)"
        )
        st.execute(
          "CREATE UNLOGGED TABLE IF NOT EXISTS bench_ins (id int, name text, amount numeric(12,2), created timestamptz)"
        )
        val rs = st.executeQuery("SELECT count(*) FROM bench_rows")
        rs.next()
        val count = rs.getLong(1)
        rs.close()
        if (count != TableRows) {
          println(s"  seeding bench_rows with $TableRows rows (found $count)")
          st.execute("TRUNCATE bench_rows")
          st.execute(
            "INSERT INTO bench_rows SELECT g, 'name-' || g || repeat('x', g % 20), " +
              "(g * 1.37)::numeric(12,2), timestamptz '2024-01-01 00:00:00+00' + g * interval '1 minute', " +
              s"g % 2 = 0 FROM generate_series(1, $TableRows) g"
          )
          st.execute("ANALYZE bench_rows")
        }
      } finally st.close()
    } finally c.close()
  }

  private def readRow(rs: ResultSet): Long =
    rs.getInt(1).toLong +
      rs.getString(2).length +
      rs.getBigDecimal(3).unscaledValue().longValue() +
      rs.getTimestamp(4).getTime() +
      (if (rs.getBoolean(5)) 1 else 0)

  /** Base for workloads that hold one connection for their whole run. */
  private abstract class OnConn(val name: String, val warmup: Int, val iters: Int)
      extends Workload {
    protected var conn: Connection = null
    override def setup(): Unit = conn = connect()
    override def teardown(): Unit = if (conn != null) conn.close()
  }

  private val connectW = new Workload {
    val name = "connect"
    val warmup = cfg.n(5)
    val iters = cfg.n(50)
    def op(i: Int): Unit = connect().close()
  }

  private val select1 = new OnConn("select1", cfg.n(500), cfg.n(5000)) {
    private var st: Statement = null
    override def setup(): Unit = { super.setup(); st = conn.createStatement() }
    def op(i: Int): Unit = {
      val rs = st.executeQuery("SELECT 1")
      rs.next()
      Blackhole.consume(rs.getInt(1))
      rs.close()
    }
  }

  private val pointPrepared = new OnConn("pointPrepared", cfg.n(500), cfg.n(5000)) {
    private var ps: PreparedStatement = null
    override def setup(): Unit = {
      super.setup()
      ps = conn.prepareStatement(
        "SELECT id, name, amount, created, flag FROM bench_rows WHERE id = ?"
      )
    }
    def op(i: Int): Unit = {
      ps.setInt(1, 1 + (i * 7919) % TableRows)
      val rs = ps.executeQuery()
      while (rs.next()) Blackhole.consume(readRow(rs))
      rs.close()
    }
  }

  private val rows100 = new OnConn("rows100", cfg.n(100), cfg.n(2000)) {
    override val rowsPerOp = 100
    private var ps: PreparedStatement = null
    override def setup(): Unit = {
      super.setup()
      ps = conn.prepareStatement(
        "SELECT id, name, amount, created, flag FROM bench_rows WHERE id BETWEEN ? AND ?"
      )
    }
    def op(i: Int): Unit = {
      val start = 1 + (i * 7919) % (TableRows - 100)
      ps.setInt(1, start)
      ps.setInt(2, start + 99)
      val rs = ps.executeQuery()
      while (rs.next()) Blackhole.consume(readRow(rs))
      rs.close()
    }
  }

  private def largeResultW(name: String, sql: String, read: ResultSet => Long) =
    new OnConn(name, cfg.n(5), cfg.n(10)) {
      override val rowsPerOp = TableRows
      private var st: Statement = null
      override def setup(): Unit = { super.setup(); st = conn.createStatement() }
      def op(i: Int): Unit = {
        val rs = st.executeQuery(sql)
        var n = 0
        while (rs.next()) { Blackhole.consume(read(rs)); n += 1 }
        rs.close()
        if (n != TableRows) throw new IllegalStateException(s"expected $TableRows rows, got $n")
      }
    }

  private val largeResult = largeResultW(
    "largeResult",
    "SELECT id, name, amount, created, flag FROM bench_rows",
    readRow
  )

  /** Same as largeResult minus the timestamp column. */
  private val largeResult4col = largeResultW(
    "largeResult4col",
    "SELECT id, name, amount, flag FROM bench_rows",
    rs =>
      rs.getInt(1).toLong + rs.getString(2).length +
        rs.getBigDecimal(3).unscaledValue().longValue() +
        (if (rs.getBoolean(4)) 1 else 0)
  )

  private val batchInsert = new OnConn("batchInsert1000", cfg.n(20), cfg.n(20)) {
    override val rowsPerOp = BatchSize
    private var ps: PreparedStatement = null
    private var truncate: Statement = null
    override def setup(): Unit = {
      super.setup()
      conn.setAutoCommit(false)
      truncate = conn.createStatement()
      ps = conn.prepareStatement(
        "INSERT INTO bench_ins (id, name, amount, created) VALUES (?, ?, ?, ?)"
      )
    }
    override def before(i: Int): Unit = {
      truncate.execute("TRUNCATE bench_ins")
      conn.commit()
    }
    def op(i: Int): Unit = {
      var k = 0
      while (k < BatchSize) {
        ps.setInt(1, k)
        ps.setString(2, "row-" + k)
        ps.setBigDecimal(3, BigDecimal.valueOf(k * 137L, 2))
        ps.setTimestamp(4, new Timestamp(EpochMs + k * 60000L))
        ps.addBatch()
        k += 1
      }
      val counts = ps.executeBatch()
      conn.commit()
      if (counts.length != BatchSize) throw new IllegalStateException(s"batch returned ${counts.length} counts")
    }
  }

  val workloads: List[Workload] =
    List(connectW, select1, pointPrepared, rows100, largeResult, largeResult4col, batchInsert)
}

object JdbcWorkloads {
  val TableRows = 100000
  val BatchSize = 1000
  val EpochMs = 1704067200000L // 2024-01-01T00:00:00Z
}
