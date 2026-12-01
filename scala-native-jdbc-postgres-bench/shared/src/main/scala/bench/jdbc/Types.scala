/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.jdbc

import bench.Db
import scala.benchmark.*

import java.math.BigDecimal
import java.sql.{PreparedStatement, ResultSet, Timestamp}
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Phase 3 (docs/BENCHMARK.md 3.C): one value of each common type, decoded (`PointByType`) or sent as a parameter
  * and read back (`Echo`). `bench_types` row `id` holds values computed from `id` (see `Db.seedE2E`), so every
  * result is checked against the expected value.
  */
object TypeValues {
  val Types: Array[String] = Array("int8", "text", "numeric", "timestamptz", "uuid", "bytea", "jsonb")

  def column(tpe: String): String = tpe match {
    case "int8"        => "i8"
    case "text"        => "t"
    case "numeric"     => "n"
    case "timestamptz" => "ts"
    case "uuid"        => "u"
    case "bytea"       => "b"
    case "jsonb"       => "j"
    case other         => throw new IllegalArgumentException(other)
  }

  def md5Hex(s: String): String =
    java.security.MessageDigest.getInstance("MD5").digest(s.getBytes("UTF-8")).map(b => f"${b & 0xff}%02x").mkString

  /** The value `bench_types` holds in column `tpe` of row `id`, as the typed getter returns it. */
  def expected(tpe: String, id: Int): Any = tpe match {
    case "int8"        => id.toLong * 1000003L
    case "text"        => "text-" + id + "y" * (id % 30)
    case "numeric"     => new BigDecimal(id).multiply(new BigDecimal("3.1415")).setScale(4)
    case "timestamptz" => Db.EpochMs + id * 1000L
    case "uuid"        => UUID.fromString(md5Hex(id.toString).replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5"))
    case "bytea"       => md5Hex(id.toString)
    case "jsonb"       => s"""{"id": $id, "name": "n$id"}"""
  }

  /** Reads column `i` of type `tpe` with its typed getter, normalised for comparison with [[expected]]. */
  def read(rs: ResultSet, i: Int, tpe: String): Any = tpe match {
    case "int8"        => rs.getLong(i)
    case "text"        => rs.getString(i)
    case "numeric"     => rs.getBigDecimal(i)
    case "timestamptz" => rs.getTimestamp(i).getTime
    case "uuid"        => rs.getObject(i, classOf[UUID])
    case "bytea"       => rs.getBytes(i).map(b => f"${b & 0xff}%02x").mkString
    case "jsonb"       => rs.getString(i)
  }

  /** A cheap value derived from what `read` would return, for the measured loop (no hex formatting). */
  def consume(rs: ResultSet, i: Int, tpe: String): Long = tpe match {
    case "int8"        => rs.getLong(i)
    case "text"        => rs.getString(i).length
    case "numeric"     => rs.getBigDecimal(i).unscaledValue().longValue()
    case "timestamptz" => rs.getTimestamp(i).getTime
    case "uuid"        => rs.getObject(i, classOf[UUID]).getLeastSignificantBits
    case "bytea"       => rs.getBytes(i).length
    case "jsonb"       => rs.getString(i).length
  }

  /** The parameter value for row `id`, as an application would hold it (computed once, outside the measurement). */
  def param(tpe: String, id: Int): AnyRef = tpe match {
    case "timestamptz" => new Timestamp(expected(tpe, id).asInstanceOf[Long])
    case "bytea"       => hexBytes(md5Hex(id.toString))
    case _             => expected(tpe, id).asInstanceOf[AnyRef]
  }

  /** Binds `v` (from [[param]]) as parameter 1 with the setter an application would use. */
  def bind(ps: PreparedStatement, tpe: String, v: AnyRef): Unit = tpe match {
    case "int8"        => ps.setLong(1, v.asInstanceOf[java.lang.Long].longValue)
    case "text"        => ps.setString(1, v.asInstanceOf[String])
    case "numeric"     => ps.setBigDecimal(1, v.asInstanceOf[BigDecimal])
    case "timestamptz" => ps.setTimestamp(1, v.asInstanceOf[Timestamp])
    case "uuid"        => ps.setObject(1, v)
    case "bytea"       => ps.setBytes(1, v.asInstanceOf[Array[Byte]])
    case "jsonb"       => ps.setString(1, v.asInstanceOf[String])
  }

  def hexBytes(hex: String): Array[Byte] = hex.grouped(2).map(Integer.parseInt(_, 16).toByte).toArray
}

/** A primary-key lookup reading one column of each type through its typed getter. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class PointByType extends OnConnection {
  @Param(Array("int8", "text", "numeric", "timestamptz", "uuid", "bytea", "jsonb")) var tpe: String = ""
  var ps: PreparedStatement = null
  var i = 0L

  override def seed(): Unit = Db.seedE2E()

  override def prepare(): Unit = {
    ps = conn.prepareStatement(s"SELECT ${TypeValues.column(tpe)} FROM bench_types WHERE id = ?")
    // more than prepareThreshold executions, so the check also covers the server-prepared (binary) path
    for (id <- 1 to 7) {
      ps.setInt(1, id)
      val rs = ps.executeQuery()
      rs.next()
      val got = TypeValues.read(rs, 1, tpe)
      Db.check(s"$tpe row $id", got == TypeValues.expected(tpe, id), got)
      rs.close()
    }
  }

  @Benchmark def run(): Long = {
    i += 1
    ps.setInt(1, Db.key(i, Db.TypesRows))
    val rs = ps.executeQuery()
    rs.next()
    val v = TypeValues.consume(rs, 1, tpe)
    rs.close()
    v
  }
}

/** A parameter of each type sent and read back (`SELECT ?::type`): parameter encoding plus result decoding. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
class Echo extends OnConnection {
  @Param(Array("int8", "text", "numeric", "timestamptz", "uuid", "bytea", "jsonb")) var tpe: String = ""
  var ps: PreparedStatement = null
  var params: Array[AnyRef] = Array.empty
  var i = 0L

  override def seed(): Unit = Db.seedE2E()

  override def prepare(): Unit = {
    params = Array.tabulate(Db.TypesRows + 1)(id => TypeValues.param(tpe, id))
    ps = conn.prepareStatement(s"SELECT ?::$tpe")
    for (id <- 1 to 7) {
      TypeValues.bind(ps, tpe, params(id))
      val rs = ps.executeQuery()
      rs.next()
      val got = TypeValues.read(rs, 1, tpe)
      Db.check(s"echo $tpe $id", got == TypeValues.expected(tpe, id), got)
      rs.close()
    }
  }

  @Benchmark def run(): Long = {
    i += 1
    TypeValues.bind(ps, tpe, params(Db.key(i, Db.TypesRows)))
    val rs = ps.executeQuery()
    rs.next()
    val v = TypeValues.consume(rs, 1, tpe)
    rs.close()
    v
  }
}
