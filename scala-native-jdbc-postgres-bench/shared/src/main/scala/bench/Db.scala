package bench

import java.sql.Connection
import java.util.Properties

/** Connection settings, from environment variables. The defaults point at the benchmark server started by
  * `scripts/pg.sh start` (Postgres 16 on the host, port 5440), not at the Docker test server.
  */
object Config {
  private def env(k: String, d: String): String = sys.env.getOrElse(k, d)
  val host: String = env("BENCH_PG_HOST", "localhost")
  val port: Int = env("BENCH_PG_PORT", "5440").toInt
  val db: String = env("BENCH_PG_DB", "test")
  val user: String = env("BENCH_PG_USER", "test")
  val password: String = env("BENCH_PG_PASSWORD", "test")
  def jdbcUrl: String = s"jdbc:postgresql://$host:$port/$db"
  def conninfo: String = s"host=$host port=$port dbname=$db user=$user password=$password"
}

/** The schema and data shared by every end-to-end benchmark, and JDBC helpers. Driven purely through java.sql,
  * so the same code runs against pgjdbc on the JVM and against our driver on Native.
  */
object Db {
  val TableRows = 100000
  val BatchSize = 1000
  val EpochMs = 1704067200000L // 2024-01-01T00:00:00Z

  private val driver = new org.postgresql.Driver()

  def connect(): Connection = {
    val p = new Properties()
    p.setProperty("user", Config.user)
    p.setProperty("password", Config.password)
    val c = driver.connect(Config.jdbcUrl, p)
    if (c == null) throw new IllegalStateException(s"driver rejected ${Config.jdbcUrl}")
    c
  }

  /** Creates and fills `bench_rows` unless it already holds the expected data. Idempotent: every trial calls it. */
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

  /** The key of the `i`-th lookup: a stride through the table, so consecutive operations hit different rows. */
  def key(i: Long, span: Int): Int = 1 + ((i * 7919) % span).toInt
}
