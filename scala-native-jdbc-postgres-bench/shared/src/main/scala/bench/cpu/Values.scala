/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package bench.cpu

import scala.benchmark.*

import org.postgresql.core.{Encoding, Provider, Utils}
import org.postgresql.jdbc.{PgResultSet, TimestampUtils}
import org.postgresql.util.{ByteConverter, NumberParser, PGbytea}

import java.math.BigDecimal
import java.nio.charset.StandardCharsets.UTF_8
import java.sql.Timestamp
import java.time.LocalDateTime
import java.util.{GregorianCalendar, TimeZone}
import java.util.concurrent.TimeUnit

/** Client-CPU microbenchmarks (docs/BENCHMARK.md section 3.A): the driver's own value handling, no server and no
  * I/O. The same source runs pgjdbc's classes on the JVM and our port of them on Native.
  *
  * Methods named `jdk*` do the equivalent work with the JDK alone (the Scala Native javalib on Native). When the
  * driver method and its `jdk*` twin are slower on Native by the same factor, the cost is in the runtime library,
  * not in the port.
  *
  * Inputs live in state fields, so nothing is a compile-time constant, and every method returns its result.
  */
object Inputs {

  /** The text forms the server sends for one `bench_rows` row (see `bench.Db.seed`). */
  val IntText: Array[Byte] = "73019".getBytes(UTF_8)
  val NumericText = "100036.03"
  val TimestamptzText = "2024-02-20 16:59:00+00"
  val TimestampText = "2024-02-20 16:59:00"

  def utc: Provider[TimeZone] = new Provider[TimeZone] {
    def get(): TimeZone = TimeZone.getTimeZone("UTC")
  }

  /** Fails the trial when a benchmarked operation returns a wrong result: a benchmark that silently takes an
    * error or fallback path would measure the wrong thing.
    */
  def check(what: String, ok: Boolean, got: => Any): Unit =
    if (!ok) throw new IllegalStateException(s"sanity check failed: $what returned $got")

  /** Text of `size` UTF-8 bytes (roughly) built from a repeating sample. */
  def text(kind: String, size: Int): String = {
    val sample = kind match {
      case "ascii" => "The quick brown fox jumps over the lazy dog. 0123456789 "
      case "cjk"   => "数据库连接驱动程序性能测试データベース接続ドライバー"
      case other   => throw new IllegalArgumentException(other)
    }
    val sb = new java.lang.StringBuilder
    while (sb.toString.getBytes(UTF_8).length < size) sb.append(sample)
    var s = sb.toString
    while (s.getBytes(UTF_8).length > size) s = s.substring(0, s.length - 1)
    s
  }
}

/** UTF-8 decoding (every text column of every row goes through it) and encoding (every string parameter). */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
class Utf8 {
  @Param(Array("ascii", "cjk")) var text: String = ""
  @Param(Array("16", "1024")) var size: Int = 0

  var str: String = ""
  var bytes: Array[Byte] = Array.emptyByteArray
  val encoding: Encoding = Encoding.getDatabaseEncoding("UTF8")

  @Setup(Level.Trial) def prepare(): Unit = {
    str = Inputs.text(text, size)
    bytes = str.getBytes(UTF_8)
    Inputs.check("decode", decode() == str, decode())
    Inputs.check("encode", java.util.Arrays.equals(encode(), bytes), encode().length)
  }

  @Benchmark def decode(): String = encoding.decode(bytes, 0, bytes.length)
  @Benchmark def jdkDecode(): String = new String(bytes, 0, bytes.length, UTF_8)
  @Benchmark def encode(): Array[Byte] = encoding.encode(str)
  @Benchmark def jdkEncode(): Array[Byte] = str.getBytes(UTF_8)
}

/** Parsing the text values of one `bench_rows` row the way `PgResultSet`'s getters do. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
class Decode {
  var intBytes: Array[Byte] = Inputs.IntText.clone()
  var intText: String = new String(Inputs.IntText, UTF_8)
  var numeric: String = Inputs.NumericText
  var numericBinary: Array[Byte] = ByteConverter.numeric(new BigDecimal(Inputs.NumericText))
  var timestamptz: String = Inputs.TimestamptzText
  var timestamp: String = Inputs.TimestampText
  var timestampBinary: Array[Byte] = new Array[Byte](8)
  var dateBinary: Array[Byte] = new Array[Byte](4)
  val ts = new TimestampUtils(false, Inputs.utc)

  @Setup(Level.Trial) def prepare(): Unit = {
    // 2024-02-20 16:59:00 UTC in microseconds since 2000-01-01, the binary timestamptz wire form
    ByteConverter.int8(timestampBinary, 0, (1708448340L - 946684800L) * 1000000L)
    val epochMs = 1708448340000L
    // 2024-02-20 in days since 2000-01-01, the binary date wire form
    ByteConverter.int4(dateBinary, 0, 8816)
    Inputs.check("int", int() == 73019L, int())
    Inputs.check("numericText", numericText() == new BigDecimal("100036.03"), numericText())
    Inputs.check("numericBin", numericBin() == new BigDecimal("100036.03"), numericBin())
    Inputs.check("timestampText", timestampText().getTime == epochMs, timestampText())
    Inputs.check("timestampBin", timestampBin().getTime == epochMs, timestampBin())
    Inputs.check("localDateTime", localDateTime() == LocalDateTime.of(2024, 2, 20, 16, 59), localDateTime())
    Inputs.check("offsetDateTime", offsetDateTime().toInstant.toEpochMilli == epochMs, offsetDateTime())
    Inputs.check("jdkCalendar", jdkCalendar() == epochMs, jdkCalendar())
    Inputs.check("dateBin", dateBin().toString == "2024-02-20", dateBin())
  }

  /** `getInt` on a text column. */
  @Benchmark def int(): Long = NumberParser.getFastLong(intBytes, Int.MinValue.toLong, Int.MaxValue.toLong)
  @Benchmark def jdkInt(): Int = Integer.parseInt(intText)

  /** `getBigDecimal` on a text numeric, the slow path through the string. */
  @Benchmark def numericText(): BigDecimal = PgResultSet.toBigDecimal(numeric)
  @Benchmark def jdkNumericText(): BigDecimal = new BigDecimal(numeric)
  @Benchmark def numericBin(): Number = ByteConverter.numeric(numericBinary)

  /** `getTimestamp` on a text timestamptz. */
  @Benchmark def timestampText(): Timestamp = ts.toTimestamp(null, timestamptz)
  @Benchmark def timestampBin(): Timestamp = ts.toTimestampBin(null, timestampBinary, true)
  /** `getDate` on a binary date column with the default calendar (the JVM's default time zone). */
  @Benchmark def dateBin(): java.sql.Date = ts.toDateBin(null, dateBinary)
  @Benchmark def localDateTime(): LocalDateTime = ts.toLocalDateTime(timestamp)
  @Benchmark def offsetDateTime(): java.time.OffsetDateTime = ts.toOffsetDateTime(timestamptz)

  /** The calendar arithmetic `toTimestamp` relies on, with the JDK alone. */
  @Benchmark def jdkCalendar(): Long = {
    val c = new GregorianCalendar(TimeZone.getTimeZone("UTC"))
    c.clear()
    c.set(2024, 1, 20, 16, 59, 0)
    c.getTimeInMillis
  }
}

/** Rendering parameter values as the driver sends them. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
class Encode {
  var timestamp: Timestamp = new Timestamp(1708448340000L)
  var localDateTime: LocalDateTime = LocalDateTime.of(2024, 2, 20, 16, 59, 0, 123456000)
  var amount: BigDecimal = new BigDecimal(Inputs.NumericText)
  var literal: String = "O'Reilly said: \"it's\" \\ fine, isn't it? " * 2
  val ts = new TimestampUtils(false, Inputs.utc)

  @Setup(Level.Trial) def prepare(): Unit = {
    // toString(null, ts) formats in the JVM's default time zone: check the instant, not the text
    Inputs.check("timestampText", ts.toTimestamp(null, timestampText()).getTime == timestamp.getTime, timestampText())
    Inputs.check("localDateTimeText", localDateTimeText() == "2024-02-20 16:59:00.123456", localDateTimeText())
    Inputs.check("numericBin", ByteConverter.numeric(numericBin()) == amount, numericBin().length)
    // standard_conforming_strings on (the third argument): quotes are doubled, backslashes stay as they are
    Inputs.check("escapeLiteral", escapeLiteral().toString == literal.replace("'", "''"),
      escapeLiteral())
  }

  /** `setTimestamp`. */
  @Benchmark def timestampText(): String = ts.toString(null, timestamp)
  /** `setObject(LocalDateTime)`. */
  @Benchmark def localDateTimeText(): String = ts.toString(localDateTime)
  /** `setBigDecimal` in binary transfer. */
  @Benchmark def numericBin(): Array[Byte] = ByteConverter.numeric(amount)
  /** `setBigDecimal` in text transfer is `toString`, the JDK's work alone. */
  @Benchmark def jdkNumericText(): String = amount.toString
  /** Client-side literal escaping (`Utils.escapeLiteral`, used for simple-query parameters and DDL helpers). */
  @Benchmark def escapeLiteral(): java.lang.StringBuilder = Utils.escapeLiteral(null, literal, true)
}

/** bytea in hex form, as the server sends it, decoded to bytes; and bytes rendered to the hex literal. */
@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
class Bytea {
  @Param(Array("64", "65536")) var size: Int = 0

  var raw: Array[Byte] = Array.emptyByteArray
  var hex: Array[Byte] = Array.emptyByteArray

  @Setup(Level.Trial) def prepare(): Unit = {
    raw = Array.tabulate(size)(i => (i * 31).toByte)
    hex = ("\\x" + raw.map(b => f"${b & 0xff}%02x").mkString).getBytes(UTF_8)
    Inputs.check("decodeHex", java.util.Arrays.equals(decodeHex(), raw), decodeHex().length)
    Inputs.check("encodeHex", encodeHex() == new String(hex, UTF_8), encodeHex().take(20))
  }

  @Benchmark def decodeHex(): Array[Byte] = PGbytea.toBytes(hex)
  @Benchmark def encodeHex(): String = PGbytea.toPGString(raw)
}
