/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

//> using scala 3.3.9
//> using toolkit default
//> using resourceDir dashboard

// Renders benchmark results as a self-contained HTML dashboard (no network access needed to view it).
//
//   scala-cli run scripts/dashboard.scala -- <out.html> <results dir or session dir>...
//
// Each argument after the output path is either one bench.sh session directory (it holds jvm-*.json /
// native-*.json and env.txt) or a directory of sessions (target/bench-results), which is scanned one level deep.
// With several sessions the page gets a session picker and a Native/JVM trend per benchmark.
// The page template is dashboard/template.html; the data is embedded as JSON in place of its DATA marker.

def isSession(d: os.Path): Boolean =
  os.isDir(d) && os.list(d).exists(f => f.ext == "json" && (f.last.startsWith("jvm-") || f.last.startsWith("native-")))

def env(d: os.Path): ujson.Obj =
  val o = ujson.Obj()
  val f = d / "env.txt"
  if os.exists(f) then
    for line <- os.read.lines(f) do
      val i = line.indexOf(':')
      if i > 0 then o(line.take(i).trim) = line.drop(i + 1).trim
  o

def results(d: os.Path): Seq[ujson.Value] =
  os.list(d).filter(f => f.ext == "json" && f.last.contains('-')).sortBy(_.last).flatMap { f =>
    val platform = f.last.takeWhile(_ != '-') // jvm | native
    ujson.read(os.read(f)).arr.map { b =>
      val parts = b("benchmark").str.split('.') // bench.<contender package>.<Class>.<method>
      val pm = b("primaryMetric")
      val params = b.obj.get("params").map(_.obj.toSeq.sortBy(_._1).map((k, v) => s"$k=${v.str}").mkString(", "))
        .getOrElse("")
      ujson.Obj(
        "platform" -> platform,
        "contender" -> parts(1),
        // classes with one benchmark method call it `run`; the others are named Class.method
        "name" -> (if parts(3) == "run" then parts(2) else s"${parts(2)}.${parts(3)}"),
        "params" -> params,
        "unit" -> pm("scoreUnit").str,
        "score" -> pm("score").num,
        // JMH writes NaN as a string when there are too few samples for an interval
        "error" -> (pm("scoreError") match { case ujson.Num(n) if !n.isNaN => ujson.Num(n); case _ => ujson.Null }),
        "raw" -> pm.obj.getOrElse("rawData", ujson.Arr()),
        "forks" -> b("forks"),
        "warmup" -> s"${b("warmupIterations").num.toInt} × ${b("warmupTime").str}",
        "measurement" -> s"${b("measurementIterations").num.toInt} × ${b("measurementTime").str}"
      )
    }
  }

@main def dashboard(out: String, inputs: String*): Unit =
  if inputs.isEmpty then
    System.err.println("usage: dashboard.scala <out.html> <session dir | results dir>...")
    sys.exit(2)
  val sessions = inputs.map(os.Path(_, os.pwd)).flatMap { p =>
    if isSession(p) then Seq(p) else os.list(p).filter(isSession).sortBy(_.last)
  }.distinct
  if sessions.isEmpty then
    System.err.println(s"no benchmark sessions found in: ${inputs.mkString(" ")}")
    sys.exit(1)
  val data = ujson.Arr.from(sessions.map(s => ujson.Obj("id" -> s.last, "env" -> env(s), "results" -> results(s))))
  val template = scala.io.Source.fromResource("template.html").mkString
  val marker = "/*DATA*/null"
  require(template.contains(marker), "template.html lost its DATA marker")
  // "</" cannot appear inside an inline <script>; JSON allows the escaped form
  val json = ujson.write(data).replace("</", "<\\/")
  val target = os.Path(out, os.pwd)
  os.write.over(target, template.replace(marker, json), createFolders = true)
  System.err.println(s"wrote $target (${sessions.size} session(s))")
