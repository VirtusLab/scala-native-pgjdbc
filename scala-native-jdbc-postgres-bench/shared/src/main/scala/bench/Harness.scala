package bench

import java.util.Arrays

/** One benchmarked operation. `before` runs untimed ahead of every op. */
trait Workload {
  def name: String
  def warmup: Int
  def iters: Int
  def rowsPerOp: Int = 1
  def setup(): Unit = ()
  def before(i: Int): Unit = ()
  def op(i: Int): Unit
  def teardown(): Unit = ()
}

final case class Result(
    contender: String,
    workload: String,
    iters: Int,
    rowsPerOp: Int,
    samplesNs: Array[Long]
) {
  private lazy val sorted = { val s = samplesNs.clone(); Arrays.sort(s); s }
  def pct(p: Double): Long =
    sorted(Math.min(sorted.length - 1, (p * sorted.length).toInt))
  def median: Long = pct(0.5)
  def p95: Long = pct(0.95)
  def mean: Double = samplesNs.sum.toDouble / samplesNs.length
  def opsPerSec: Double = 1e9 / mean
  def rowsPerSec: Double = opsPerSec * rowsPerOp
}

/** Prevents the JIT from eliminating reads whose results are otherwise unused. */
object Blackhole {
  @volatile var sink: Long = 0L
  def consume(v: Long): Unit = sink += v
}

object Harness {
  def run(contender: String, w: Workload): Either[String, Result] =
    try {
      w.setup()
      try {
        var i = 0
        while (i < w.warmup) { w.before(i); w.op(i); i += 1 }
        val samples = new Array[Long](w.iters)
        i = 0
        while (i < w.iters) {
          w.before(w.warmup + i)
          val t0 = System.nanoTime()
          w.op(w.warmup + i)
          samples(i) = System.nanoTime() - t0
          i += 1
        }
        Right(Result(contender, w.name, w.iters, w.rowsPerOp, samples))
      } finally w.teardown()
    } catch {
      case t: Throwable =>
        Left(s"${t.getClass.getName}: ${String.valueOf(t.getMessage).linesIterator.nextOption().getOrElse("")}")
    }

  private def fmtNs(ns: Double): String =
    if (ns >= 1e9) f"${ns / 1e9}%.2f s"
    else if (ns >= 1e6) f"${ns / 1e6}%.2f ms"
    else f"${ns / 1e3}%.1f µs"

  def report(contender: String, w: Workload, r: Either[String, Result]): Unit =
    r match {
      case Right(res) =>
        val rows =
          if (res.rowsPerOp > 1) f"  rows/s=${res.rowsPerSec}%,.0f" else ""
        println(
          f"  ${w.name}%-18s median=${fmtNs(res.median.toDouble)}%10s  p95=${fmtNs(res.p95.toDouble)}%10s  ops/s=${res.opsPerSec}%,10.1f$rows"
        )
        println(
          s"RESULT\t$contender\t${w.name}\t${res.iters}\t${res.rowsPerOp}\t${res.median}\t${res.p95}\t${res.mean.toLong}"
        )
      case Left(err) =>
        println(f"  ${w.name}%-18s FAILED: $err")
        println(s"RESULT\t$contender\t${w.name}\tFAILED\t$err")
    }
}

final case class Config(
    host: String,
    port: Int,
    db: String,
    user: String,
    password: String,
    scale: Double,
    only: Option[Set[String]]
) {
  def jdbcUrl: String = s"jdbc:postgresql://$host:$port/$db"
  def conninfo: String =
    s"host=$host port=$port dbname=$db user=$user password=$password"
  def n(base: Int): Int = Math.max(1, (base * scale).toInt)
  def selected(w: Workload): Boolean = only.forall(_.contains(w.name))
}

object Config {
  def fromEnv(): Config = {
    def env(k: String, d: String) = sys.env.getOrElse(k, d)
    Config(
      host = env("BENCH_PG_HOST", "localhost"),
      port = env("BENCH_PG_PORT", "5432").toInt,
      db = env("BENCH_PG_DB", "test"),
      user = env("BENCH_PG_USER", "test"),
      password = env("BENCH_PG_PASSWORD", "test"),
      scale = env("BENCH_SCALE", "1.0").toDouble,
      only = sys.env
        .get("BENCH_ONLY")
        .map(_.split(",").map(_.trim).filter(_.nonEmpty).toSet)
    )
  }
}
