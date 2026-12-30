/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

//> using scala 3.3.9
//> using toolkit default

// Merges the JSON results of one bench.sh session (jvm-<group>.json, native-<group>.json) into a markdown report:
// calibration canaries first, then the end-to-end benchmarks (package jdbc) with pgjdbc on the JVM, our driver on
// Native, the Native/JVM time ratio and the raw libpq floor, then the client-CPU microbenchmarks (package cpu).
//
//   scala-cli run scripts/report.scala -- <results dir>

case class Row(platform: String, contender: String, name: String, params: String, mode: String, unit: String,
    score: Double, error: Double):
  def lo: Double = score - (if error.isNaN then 0 else error)
  def hi: Double = score + (if error.isNaN then 0 else error)
  def show: String =
    if error.isNaN then f"$score%.3f" else f"$score%.3f ± ${error}%.3f"

@main def report(dir: String): Unit =
  val base = os.Path(dir, os.pwd)
  val rows = os.list(base).filter(_.ext == "json").flatMap { f =>
    val platform = f.last.takeWhile(_ != '-') // jvm | native
    ujson.read(os.read(f)).arr.map { b =>
      val full = b("benchmark").str // bench.<package>.<Class>.<method>
      val parts = full.split('.')
      // classes with one benchmark method call it `run`; the others are named Class.method
      val name = if parts(3) == "run" then parts(2) else s"${parts(2)}.${parts(3)}"
      val pm = b("primaryMetric")
      val params = b.obj.get("params").map(_.obj.toSeq.sortBy(_._1).map((k, v) => s"$k=${v.str}").mkString(", "))
        .getOrElse("")
      val err = pm("scoreError") match
        case ujson.Num(n) => n
        case _            => Double.NaN
      Row(platform, parts(1), name, params, b("mode").str, pm("scoreUnit").str, pm("score").num, err)
    }
  }

  println("# JVM vs Native benchmark report\n")
  val env = base / "env.txt"
  if os.exists(env) then
    println("```")
    print(os.read(env))
    println("```\n")
    os.read.lines(env).find(_.startsWith("power:")).map(_.stripPrefix("power:").trim) match
      case Some("AC Power") | None => ()
      case Some(p) => println(s"> **Preliminary session:** power source was $p, not AC.\n")

  // Calibration canaries: known expected values (docs/BENCHMARK.md section 1)
  println("## Calibration canaries\n")
  println("| Canary | Params | Expected | JVM | Native | Verdict |")
  println("|---|---|---|---|---|---|")
  for (key, group) <- rows.filter(_.contender == "calib").groupBy(r => (r.name, r.params)).toSeq.sortBy(_._1) do
    val jvm = group.find(_.platform == "jvm")
    val nat = group.find(_.platform == "native")
    val expected: Option[Double] =
      if key._1 == "Spin" then key._2.stripPrefix("nanos=").toDoubleOption.map(_ / 1000.0) else None
    val verdict = (key._1, jvm, nat) match
      case ("Spin", Some(j), Some(n)) =>
        val e = expected.get
        // tolerance: 2%, but at least 0.05 us, the order of one clock read (the spin's own overhead)
        val dev = Seq(j.score, n.score).map(s => math.abs(s - e)).max
        if dev <= math.max(0.02 * e, 0.05) then f"ok (max deviation ${dev / e * 100}%.1f%%)"
        else f"**FAILED** (deviation ${dev / e * 100}%.1f%%)"
      case ("Loopback", Some(j), Some(n)) =>
        val dev = math.abs(j.score - n.score) / math.min(j.score, n.score)
        if dev <= 0.10 then f"ok (platforms within ${dev * 100}%.1f%%)" else f"**CHECK** (platforms differ by ${dev * 100}%.1f%%)"
      case _ => "incomplete"
    val unit = group.head.unit
    println(s"| ${key._1} | ${key._2} | ${expected.fold("same on both")(e => f"$e%.3f $unit")} | " +
      s"${jvm.fold("—")(_.show)} | ${nat.fold("—")(_.show)} | $verdict |")

  def ratio(jvm: Option[Row], nat: Option[Row]): String = (jvm, nat) match
    case (Some(j), Some(n)) if j.error.isNaN || n.error.isNaN => "n/a (fewer than 3 samples)"
    case (Some(j), Some(n)) =>
      if n.hi < j.lo || j.hi < n.lo then f"**${n.score / j.score}%.2f**" else "≈"
    case _ => "—"

  // End-to-end
  val e2e = rows.filter(r => r.contender == "jdbc" || r.contender == "libpq")
  if e2e.nonEmpty then
    println("\n## End to end\n")
    println("Time per operation (lower is better). Native/JVM < 1 means our driver is faster. A ratio is shown only")
    println("when the 99.9% confidence intervals do not overlap; otherwise `≈`. Raw libpq is the same workload")
    println("written against libpq on Native: for small queries it is the server-and-transport floor; for row-heavy ones")
    println("it also includes Native-side text decoding (LargeResultNoDecode shows the transfer alone).\n")
    println("| Benchmark | Params | Unit | pgjdbc (JVM) | ours (Native) | Native/JVM | raw libpq (Native) |")
    println("|---|---|---|---|---|---|---|")
    for (key, group) <- e2e.groupBy(r => (r.name, r.params)).toSeq.sortBy(_._1) do
      val jvm = group.find(r => r.platform == "jvm" && r.contender == "jdbc")
      val nat = group.find(r => r.platform == "native" && r.contender == "jdbc")
      val pq = group.find(_.contender == "libpq")
      println(s"| ${key._1} | ${key._2} | ${group.head.unit} | ${jvm.fold("—")(_.show)} | ${nat.fold("—")(_.show)} | " +
        s"${ratio(jvm, nat)} | ${pq.fold("—")(_.show)} |")


  // Client CPU
  val cpu = rows.filter(_.contender == "cpu")
  if cpu.nonEmpty then
    println("\n## Client CPU (no server)\n")
    println("pgjdbc's classes on the JVM against our port of them on Native, in memory. `jdk*` methods do the same")
    println("work with the JDK alone (Scala Native's javalib on Native): when a driver method and its `jdk*` twin")
    println("have the same Native/JVM ratio, the cost is in the runtime library, not in the port.\n")
    println("| Benchmark | Params | Unit | JVM | Native | Native/JVM |")
    println("|---|---|---|---|---|---|")
    for (key, group) <- cpu.groupBy(r => (r.name, r.params)).toSeq.sortBy(_._1) do
      val jvm = group.find(_.platform == "jvm")
      val nat = group.find(_.platform == "native")
      println(s"| ${key._1} | ${key._2} | ${group.head.unit} | ${jvm.fold("—")(_.show)} | ${nat.fold("—")(_.show)} | " +
        s"${ratio(jvm, nat)} |")
