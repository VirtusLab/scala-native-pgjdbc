/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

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

  /** libpq connection string. SSL and GSS encryption off, as in [[Db.connect]]: the benchmark server has SSL on
    * (for the SSL benchmarks) and libpq's default `sslmode=prefer` would otherwise use it.
    */
  def conninfo: String = conninfo(user, password, "disable")
  def conninfo(user: String, password: String, sslmode: String): String =
    // values quoted: libpq reads `password= sslmode=x` (an empty password) as password "sslmode=x"
    s"host=$host port=$port dbname=$db user='$user' password='$password' sslmode=$sslmode gssencmode=disable"
}

/** The schema and data shared by every end-to-end benchmark, and JDBC helpers. Driven purely through java.sql,
  * so the same code runs against pgjdbc on the JVM and against our driver on Native.
  */
object Db {
  val TableRows = 100000
  val BatchSize = 1000
  val EpochMs = 1704067200000L // 2024-01-01T00:00:00Z

  private val driver = new org.postgresql.Driver()

  /** A connection as the default benchmark user, with `sslmode=disable`: the benchmark server has SSL on (for the
    * SSL benchmarks), and the drivers' default `sslmode=prefer` would otherwise use it. `extra` sets further
    * connection properties (and may override these).
    */
  def connect(extra: (String, String)*): Connection = {
    val p = new Properties()
    p.setProperty("user", Config.user)
    p.setProperty("password", Config.password)
    p.setProperty("sslmode", "disable")
    for ((k, v) <- extra) p.setProperty(k, v)
    val c = driver.connect(Config.jdbcUrl, p)
    if (c == null) throw new IllegalStateException(s"driver rejected ${Config.jdbcUrl}")
    c
  }

  /** Runs `body` on a fresh connection, then closes it. */
  def withConnection[A](body: Connection => A): A = {
    val c = connect()
    try body(c)
    finally c.close()
  }

  /** The first column of the first row of `sql`, as a Long. */
  def queryLong(c: Connection, sql: String): Long = {
    val st = c.createStatement()
    try {
      val rs = st.executeQuery(sql)
      rs.next()
      val v = rs.getLong(1)
      rs.close()
      v
    } finally st.close()
  }

  def queryString(c: Connection, sql: String): String = {
    val st = c.createStatement()
    try {
      val rs = st.executeQuery(sql)
      rs.next()
      val v = rs.getString(1)
      rs.close()
      v
    } finally st.close()
  }

  def exec(c: Connection, sql: String): Unit = {
    val st = c.createStatement()
    try st.execute(sql)
    finally st.close()
  }

  /** Fails the trial when a benchmark's first result is wrong: a benchmark that silently takes an error or
    * fallback path would measure the wrong thing.
    */
  def check(what: String, ok: Boolean, got: => Any): Unit =
    if (!ok) throw new IllegalStateException(s"sanity check failed: $what: got $got")

  /** Creates and fills `bench_rows` unless it already holds the expected data. Idempotent: every trial calls it. */
  def seed(): Unit = synchronized {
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

  /** Phase 3 schema (docs/BENCHMARK.md section 3.C), version-stamped so a trial's seed is one query once done.
    * Every table is filled deterministically from generate_series, so benchmarks can check their results against
    * values computed in SQL.
    */
  val SchemaVersion = "phase3-v1"
  val TypesRows = 10000
  val WideRows = 10000
  val MillionRows = 1000000
  val UpdRows = 10000
  val WideBytes = 1 << 20

  def seedE2E(): Unit = synchronized {
    seed()
    withConnection { c =>
      exec(c, "CREATE TABLE IF NOT EXISTS bench_meta (k text PRIMARY KEY, v text NOT NULL)")
      val st = c.createStatement()
      val rs = st.executeQuery("SELECT v FROM bench_meta WHERE k = 'schema'")
      val current = if (rs.next()) rs.getString(1) else ""
      rs.close()
      st.close()
      if (current != SchemaVersion) {
        val ddl = Seq(
          "DROP TABLE IF EXISTS bench_types, bench_wide, bench_million, bench_upd, bench_copy, bench_ret, bench_blob",
          // one column per commonly used type (point lookups, parameter echo)
          "CREATE TABLE bench_types (id int PRIMARY KEY, i8 bigint, t text, n numeric(18,4), ts timestamptz, " +
            "u uuid, b bytea, j jsonb)",
          "INSERT INTO bench_types SELECT g, g::bigint * 1000003, 'text-' || g || repeat('y', g % 30), " +
            "(g * 3.1415)::numeric(18,4), timestamptz '2024-01-01 00:00:00+00' + g * interval '1 second', " +
            "md5(g::text)::uuid, decode(md5(g::text), 'hex'), jsonb_build_object('id', g, 'name', 'n' || g) " +
            s"FROM generate_series(1, $TypesRows) g",
          // 20 columns of mixed types (result-set shapes)
          "CREATE TABLE bench_wide (id int PRIMARY KEY, c1 int, c2 bigint, c3 text, c4 numeric(12,2), " +
            "c5 timestamptz, c6 boolean, c7 float8, c8 text, c9 int, c10 date, c11 bigint, c12 text, " +
            "c13 numeric(12,2), c14 timestamptz, c15 boolean, c16 float8, c17 text, c18 int, c19 uuid, c20 text)",
          "INSERT INTO bench_wide SELECT g, g, g::bigint * 31, 'name-' || g, (g * 1.37)::numeric(12,2), " +
            "timestamptz '2024-01-01 00:00:00+00' + g * interval '1 minute', g % 2 = 0, g * 0.25, " +
            "repeat('abc', 1 + g % 10), g % 1000, date '2024-01-01' + g % 365, g::bigint * 7, 'v' || g, " +
            "(g * 2.5)::numeric(12,2), timestamptz '2020-06-01 12:00:00+00' + g * interval '1 hour', g % 3 = 0, " +
            "g / 3.0, 'label-' || (g % 50), g * 3, md5(g::text)::uuid, 'end' " +
            s"FROM generate_series(1, $WideRows) g",
          // a million rows of the bench_rows shape
          "CREATE TABLE bench_million (id int PRIMARY KEY, name text NOT NULL, amount numeric(12,2) NOT NULL, " +
            "created timestamptz NOT NULL)",
          "INSERT INTO bench_million SELECT g, 'name-' || g, (g * 1.37)::numeric(12,2), " +
            "timestamptz '2024-01-01 00:00:00+00' + g * interval '1 second' " +
            s"FROM generate_series(1, $MillionRows) g",
          // updates and deletes by key
          "CREATE TABLE bench_upd (id int PRIMARY KEY, v int NOT NULL, name text NOT NULL)",
          s"INSERT INTO bench_upd SELECT g, 0, 'u' || g FROM generate_series(1, $UpdRows) g",
          // COPY IN target and generated keys
          "CREATE UNLOGGED TABLE bench_copy (id int, name text, amount numeric(12,2), created timestamptz)",
          "CREATE UNLOGGED TABLE bench_ret (id serial PRIMARY KEY, name text)",
          // one wide row of each kind: 1 MiB bytea, 1 MiB text
          "CREATE TABLE bench_blob (id int PRIMARY KEY, b bytea, t text)",
          s"INSERT INTO bench_blob VALUES (1, decode(repeat('0123456789abcdef', ${WideBytes / 8}), 'hex'), " +
            s"repeat('x', $WideBytes))",
          // callable statements
          "CREATE OR REPLACE FUNCTION bench_out(a int, OUT x int, OUT y text) AS " +
            "$$ SELECT a * 2, 'r' || a $$ LANGUAGE sql",
          "CREATE OR REPLACE FUNCTION bench_cursor(n int) RETURNS refcursor AS $$ DECLARE c refcursor; BEGIN " +
            "OPEN c FOR SELECT id, name, amount, created, flag FROM bench_rows WHERE id <= n ORDER BY id; " +
            "RETURN c; END $$ LANGUAGE plpgsql",
          "ANALYZE",
          s"INSERT INTO bench_meta VALUES ('schema', '$SchemaVersion') " +
            "ON CONFLICT (k) DO UPDATE SET v = EXCLUDED.v"
        )
        ddl.foreach(exec(c, _))
      }
    }
  }

  /** The key of the `i`-th lookup: a stride through the table, so consecutive operations hit different rows. */
  def key(i: Long, span: Int): Int = 1 + ((i * 7919) % span).toInt
}
