/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.jdbc

import bench.Db
import scala.benchmark.*

import java.math.BigDecimal
import java.sql.{PreparedStatement, ResultSet, Statement}
import java.time.{LocalDate, OffsetDateTime}
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Phase 3 (docs/BENCHMARK.md 3.C): result-set shapes, transfer formats, getter styles, streaming, wide rows. */
object Wide {

  /** Column type codes of `bench_wide` c1..c20 (see `Db.seedE2E`). */
  val Kinds: Array[Char] = "ilsntbdsiDlsntbdsius".toCharArray

  def columns(n: Int): String = n match {
    case 1  => "c1"
    case 4  => "c1, c3, c4, c5"
    case 20 => (1 to 20).map("c" + _).mkString(", ")
    case _  => throw new IllegalArgumentException(n.toString)
  }

  /** The kind codes of the columns selected by `columns(n)`, in order. */
  def kinds(n: Int): Array[Char] = n match {
    case 1  => Array('i')
    case 4  => Array('i', 's', 'n', 't')
    case 20 => Kinds
    case _  => throw new IllegalArgumentException(n.toString)
  }

  /** Reads every column of the current row with its typed getter. */
  def readTyped(rs: ResultSet, kinds: Array[Char]): Long = {
    var sum = 0L
    var i = 0
    while (i < kinds.length) {
      val c = i + 1
      sum += (kinds(i) match {
        case 'i' => rs.getInt(c).toLong
        case 'l' => rs.getLong(c)
        case 's' => rs.getString(c).length.toLong
        case 'n' => rs.getBigDecimal(c).unscaledValue().longValue()
        case 't' => rs.getTimestamp(c).getTime
        case 'b' => if (rs.getBoolean(c)) 1L else 0L
        case 'd' => rs.getDouble(c).toLong
        case 'D' => rs.getDate(c).getTime
        case 'u' => rs.getObject(c, classOf[UUID]).getLeastSignificantBits
      })
      i += 1
    }
    sum
  }

  /** The class `getObject(i, Class)` asks for, per kind. */
  def javaClass(kind: Char): Class[?] = kind match {
    case 'i' => classOf[java.lang.Integer]
    case 'l' => classOf[java.lang.Long]
    case 's' => classOf[String]
    case 'n' => classOf[BigDecimal]
    case 't' => classOf[OffsetDateTime]
    case 'b' => classOf[java.lang.Boolean]
    case 'd' => classOf[java.lang.Double]
    case 'D' => classOf[LocalDate]
    case 'u' => classOf[UUID]
  }
}

/** Shared setup: a prepared `SELECT <cols> FROM bench_wide WHERE id <= ?`, checked once for row count and the sum
  * of c1 (= id). `transfer` = text turns binary transfer off; with binary on, pgjdbc switches a statement to
  * binary results once it is server-prepared (after `prepareThreshold` executions, i.e. during warmup).
  */
abstract class WideQuery extends OnConnection {
  def transferMode: String
  def selectedColumns: Int
  def rowCount: Int

  var ps: PreparedStatement = null
  var kinds: Array[Char] = Array.empty

  override def seed(): Unit = Db.seedE2E()
  override def connectionProps: Seq[(String, String)] =
    if (transferMode == "text") Seq("binaryTransfer" -> "false") else Nil

  override def prepare(): Unit = {
    kinds = Wide.kinds(selectedColumns)
    ps = conn.prepareStatement(s"SELECT ${Wide.columns(selectedColumns)} FROM bench_wide WHERE id <= ?")
    ps.setInt(1, rowCount)
    for (_ <- 1 to 7) {
      val rs = ps.executeQuery()
      var n = 0L
      var c1 = 0L
      while (rs.next()) { n += 1; c1 += rs.getInt(1); Wide.readTyped(rs, kinds) }
      rs.close()
      Db.check("rows", n == rowCount, n)
      Db.check("sum(c1)", c1 == rowCount.toLong * (rowCount + 1) / 2, c1)
    }
  }
}

/** Result shapes: rows × columns (1: int; 4: int, text, numeric, timestamptz; 20: mixed) × text/binary transfer,
  * every value read with its typed getter.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Scan extends WideQuery {
  @Param(Array("1", "100", "10000")) var rows: Int = 0
  @Param(Array("1", "4", "20")) var cols: Int = 0
  @Param(Array("text", "binary")) var transfer: String = ""

  def transferMode = transfer
  def selectedColumns = cols
  def rowCount = rows

  @Benchmark def run(): Long = {
    val rs = ps.executeQuery()
    var sum = 0L
    while (rs.next()) sum += Wide.readTyped(rs, kinds)
    rs.close()
    sum
  }
}

/** Getter styles on 10k rows × 20 columns (binary transfer): typed getters, `getObject(i)`, `getObject(i, Class)`. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Getters extends WideQuery {
  @Param(Array("typed", "getObject", "getObjectClass")) var style: String = ""
  var classes: Array[Class[?]] = Array.empty

  def transferMode = "binary"
  def selectedColumns = 20
  def rowCount = Db.WideRows

  override def prepare(): Unit = {
    super.prepare()
    classes = kinds.map(Wide.javaClass)
  }

  @Benchmark def run(): Long = {
    val rs = ps.executeQuery()
    var sum = 0L
    style match {
      case "typed" =>
        while (rs.next()) sum += Wide.readTyped(rs, kinds)
      case "getObject" =>
        while (rs.next()) {
          var c = 1
          while (c <= 20) { if (rs.getObject(c) != null) sum += 1; c += 1 }
        }
      case "getObjectClass" =>
        while (rs.next()) {
          var c = 1
          while (c <= 20) { if (rs.getObject(c, classes(c - 1)) != null) sum += 1; c += 1 }
        }
    }
    rs.close()
    sum
  }
}

/** A million rows × 4 columns (id, name, amount, created) in one result set, text and binary transfer. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class ScanMillion extends OnConnection {
  @Param(Array("text", "binary")) var transfer: String = ""
  var ps: PreparedStatement = null

  override def seed(): Unit = Db.seedE2E()
  override def connectionProps: Seq[(String, String)] =
    if (transfer == "text") Seq("binaryTransfer" -> "false") else Nil

  override def prepare(): Unit = {
    ps = conn.prepareStatement("SELECT id, name, amount, created FROM bench_million")
    val n = count()
    Db.check("rows", n == Db.MillionRows, n)
  }

  private def count(): Long = {
    val rs = ps.executeQuery()
    var n = 0L
    while (rs.next()) n += 1
    rs.close()
    n
  }

  @Benchmark def run(): Long = {
    val rs = ps.executeQuery()
    var sum = 0L
    while (rs.next())
      sum += rs.getInt(1) + rs.getString(2).length + rs.getBigDecimal(3).unscaledValue().longValue() +
        rs.getTimestamp(4).getTime
    rs.close()
    sum
  }
}

/** 100k rows read all at once (`all`), through a server-side cursor 1000 rows at a time (`cursor`, fetchSize), and
  * with adaptive fetch (`adaptive`: the driver sizes fetches to `maxResultBuffer`). Autocommit is off in all modes
  * (cursors need a transaction); each operation commits.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MILLISECONDS)
class FetchSize extends OnConnection {
  @Param(Array("all", "cursor", "adaptive")) var mode: String = ""
  var ps: PreparedStatement = null

  override def connectionProps: Seq[(String, String)] =
    if (mode == "adaptive") Seq("adaptiveFetch" -> "true", "maxResultBuffer" -> "10M") else Nil

  override def prepare(): Unit = {
    conn.setAutoCommit(false)
    ps = conn.prepareStatement("SELECT id, name, amount, created, flag FROM bench_rows")
    if (mode != "all") ps.setFetchSize(1000)
    val n = { var k = 0L; val rs = ps.executeQuery(); while (rs.next()) k += 1; rs.close(); conn.commit(); k }
    Db.check("rows", n == Db.TableRows, n)
  }

  @Benchmark def run(): Long = {
    val rs = ps.executeQuery()
    var sum = 0L
    while (rs.next()) sum += Rows.read5(rs)
    rs.close()
    conn.commit()
    sum
  }
}

/** One row with a 1 MiB value: bytea (hex-decoded by the driver) or text (UTF-8 decoded). */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class WideRow extends OnConnection {
  @Param(Array("bytea", "text")) var kind: String = ""
  var ps: PreparedStatement = null

  override def seed(): Unit = Db.seedE2E()

  override def prepare(): Unit = {
    ps = conn.prepareStatement(s"SELECT ${if (kind == "bytea") "b" else "t"} FROM bench_blob WHERE id = 1")
    val n = run()
    Db.check("length", n == Db.WideBytes, n)
  }

  @Benchmark def run(): Int = {
    val rs = ps.executeQuery()
    rs.next()
    val n = if (kind == "bytea") rs.getBytes(1).length else rs.getString(1).length
    rs.close()
    n
  }
}

/** Non-default result sets: `scroll` reads 1000 rows backwards through a scroll-insensitive result set; `update`
  * changes one row through an updatable result set (`updateInt` + `updateRow`, which issues an UPDATE by key).
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class ScrollUpdate extends OnConnection {
  @Param(Array("scroll", "update")) var kind: String = ""
  var st: Statement = null
  var ps: PreparedStatement = null
  var i = 0L

  override def seed(): Unit = Db.seedE2E()

  override def prepare(): Unit = kind match {
    case "scroll" =>
      st = conn.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)
      var n = 0
      val rs = st.executeQuery("SELECT id, name, amount, created, flag FROM bench_rows WHERE id <= 1000")
      rs.afterLast()
      while (rs.previous()) n += 1
      rs.close()
      Db.check("rows", n == 1000, n)
    case "update" =>
      ps = conn.prepareStatement(
        "SELECT id, v, name FROM bench_upd WHERE id = ?",
        ResultSet.TYPE_FORWARD_ONLY,
        ResultSet.CONCUR_UPDATABLE
      )
      val before = Db.queryLong(conn, "SELECT v FROM bench_upd WHERE id = 1")
      i = 0 // key(1, ...) below is 7920; use row 1 for the check, then continue the stride
      update(1)
      val after = Db.queryLong(conn, "SELECT v FROM bench_upd WHERE id = 1")
      Db.check("updated v", after == before + 1, s"$before -> $after")
    case other => throw new IllegalArgumentException(other)
  }

  private def update(id: Int): Int = {
    ps.setInt(1, id)
    val rs = ps.executeQuery()
    rs.next()
    val v = rs.getInt(2) + 1
    rs.updateInt(2, v)
    rs.updateRow()
    rs.close()
    v
  }

  @Benchmark def run(): Long =
    if (kind == "scroll") {
      val rs = st.executeQuery("SELECT id, name, amount, created, flag FROM bench_rows WHERE id <= 1000")
      rs.afterLast()
      var sum = 0L
      while (rs.previous()) sum += Rows.read5(rs)
      rs.close()
      sum
    } else {
      i += 1
      update(Db.key(i, Db.UpdRows))
    }
}

/** One column type at a time: 1000 rows of a single `bench_wide` column, typed getter, both transfer formats.
  * Isolates per-type decoding costs that the 20-column `Scan` mixes together.
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class ColumnType extends OnConnection {
  @Param(Array("int", "bigint", "text", "numeric", "timestamptz", "bool", "float8", "date", "uuid")) var tpe: String = ""
  @Param(Array("text", "binary")) var transfer: String = ""
  var ps: PreparedStatement = null
  var kind: Array[Char] = Array.empty

  override def seed(): Unit = Db.seedE2E()
  override def connectionProps: Seq[(String, String)] =
    if (transfer == "text") Seq("binaryTransfer" -> "false") else Nil

  override def prepare(): Unit = {
    val (col, k) = tpe match {
      case "int"         => ("c1", 'i')
      case "bigint"      => ("c2", 'l')
      case "text"        => ("c3", 's')
      case "numeric"     => ("c4", 'n')
      case "timestamptz" => ("c5", 't')
      case "bool"        => ("c6", 'b')
      case "float8"      => ("c7", 'd')
      case "date"        => ("c10", 'D')
      case "uuid"        => ("c19", 'u')
      case other         => throw new IllegalArgumentException(other)
    }
    kind = Array(k)
    ps = conn.prepareStatement(s"SELECT $col FROM bench_wide WHERE id <= 1000")
    for (_ <- 1 to 7) {
      val rs = ps.executeQuery()
      var n = 0
      while (rs.next()) { Wide.readTyped(rs, kind); n += 1 }
      rs.close()
      Db.check("rows", n == 1000, n)
    }
  }

  @Benchmark def run(): Long = {
    val rs = ps.executeQuery()
    var sum = 0L
    while (rs.next()) sum += Wide.readTyped(rs, kind)
    rs.close()
    sum
  }
}

/** `timestamp` and `date` columns, whose wall-clock values are converted in the application's default zone, with that
  * zone fixed (UTC) and with daylight saving time (Europe/Warsaw). The other benchmarks run in the machine's zone on
  * the JVM and in UTC on Native (scala-java-time's default).
  */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class ZonedColumn extends OnConnection {
  @Param(Array("UTC", "Europe/Warsaw")) var zone: String = ""
  @Param(Array("timestamp", "date")) var tpe: String = ""
  @Param(Array("text", "binary")) var transfer: String = ""
  var ps: PreparedStatement = null
  var kind: Array[Char] = Array.empty

  override def seed(): Unit = {
    // before connecting: the driver sends the default zone to the server as the session's TimeZone
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone))
    Db.seedE2E()
  }
  override def connectionProps: Seq[(String, String)] =
    if (transfer == "text") Seq("binaryTransfer" -> "false") else Nil

  override def prepare(): Unit = {
    val (col, k) = tpe match {
      case "timestamp" => ("timestamp '2024-01-01 00:00:00' + id * interval '1 hour'", 't')
      case "date"      => ("c10", 'D')
      case other       => throw new IllegalArgumentException(other)
    }
    kind = Array(k)
    ps = conn.prepareStatement(s"SELECT $col FROM bench_wide WHERE id <= 1000 ORDER BY id")
    for (_ <- 1 to 7) {
      val rs = ps.executeQuery()
      var n = 0
      while (rs.next()) {
        val v = Wide.readTyped(rs, kind)
        // id 1: 2024-01-01 01:00 local time, an hour earlier in UTC in Warsaw (+01:00 in January)
        if (n == 0 && k == 't') Db.check("first", v == 1704070800000L - (if (zone == "UTC") 0L else 3600000L), v)
        n += 1
      }
      rs.close()
      Db.check("rows", n == 1000, n)
    }
  }

  @Benchmark def run(): Long = {
    val rs = ps.executeQuery()
    var sum = 0L
    while (rs.next()) sum += Wide.readTyped(rs, kind)
    rs.close()
    sum
  }
}
