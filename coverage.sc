//> using scala 3.6.4
//> using dep com.lihaoyi::os-lib:0.11.4
//> using dep org.jacoco:org.jacoco.core:0.8.13
//> using dep org.postgresql:postgresql:42.7.10

// Per-suite runtime coverage of real pgjdbc, for choosing porting slices (PLAN.md §2.2, §5.3).
//
// Input: scala-native-jdbc-postgres-coverage/target/coverage/<Suite>.exec, produced by
//   sbtn scala-native-jdbc-postgres-coverage/test
// Output (stdout): which pgjdbc source files each suite executes, joined with re-scale status,
// and a greedy slice ordering. Also writes target/coverage/methods.tsv:
//   suite  source_file  class  method  descriptor  covered_lines
//
// usage: scala-cli run coverage.sc -- [--suite NAME] [--file org.postgresql.x.Y] [--outcomes LOG]

import org.jacoco.core.analysis.{Analyzer, CoverageBuilder, ICounter, IClassCoverage}
import org.jacoco.core.tools.ExecFileLoader
import scala.jdk.CollectionConverters.*
import scala.collection.mutable

val root = os.pwd
val covDir = root / "scala-native-jdbc-postgres-coverage" / "target" / "coverage"
val argv = args.toList
def opt(name: String) = argv.sliding(2).collectFirst { case List(`name`, v) => v }

val pgjdbcJar = os.Path(classOf[org.postgresql.Driver].getProtectionDomain.getCodeSource.getLocation.toURI)
val vendorMain = root / "vendor" / "pgjdbc" / "pgjdbc" / "src" / "main" / "java"
val vendorFiles: Set[String] =
  os.walk(vendorMain).filter(_.ext == "java").map(_.relativeTo(vendorMain).toString.stripSuffix(".java").replace('/', '.')).toSet

// ---------------------------------------------------------------- re-scale status
val knownStatus = Set("ported", "in_progress", "not_started", "needs_rewrite", "skipped", "blocked")
val rescale =
  val onPath = os.proc("sh", "-c", "command -v re-scale || true").call().out.trim()
  if onPath.nonEmpty then onPath else (os.home / ".local" / "share" / "re-scale" / "0.1.5" / "bin" / "re-scale").toString
val status: Map[String, String] =
  os.proc(rescale, "db", "migration", "list").call(cwd = root).out.lines()
    .map(_.trim.split("\\s+").toList)
    .collect { case _ :: src :: rest if src.endsWith(".java") && rest.exists(knownStatus) =>
      src.stripPrefix("vendor/pgjdbc/pgjdbc/src/main/java/").stripSuffix(".java").replace('/', '.') -> rest.find(knownStatus).get
    }.toMap
def st(f: String) = if vendorFiles(f) then status.getOrElse(f, "untracked") else "not-in-vendor"
def done(f: String) = st(f) == "ported"
def short(f: String) = f.stripPrefix("org.postgresql.")

// ---------------------------------------------------------------- analysis
case class MethodCov(sourceFile: String, cls: String, method: String, desc: String, lines: Int)

def sourceFileOf(c: IClassCoverage): String =
  val pkg = c.getPackageName.replace('/', '.')
  val src = Option(c.getSourceFileName).map(_.stripSuffix(".java")).getOrElse(c.getName.split('/').last.takeWhile(_ != '$'))
  s"$pkg.$src"

def analyse(exec: os.Path): Vector[MethodCov] =
  val loader = new ExecFileLoader()
  loader.load(exec.toIO)
  val builder = new CoverageBuilder()
  val analyzer = new Analyzer(loader.getExecutionDataStore, builder)
  // multi-release jar: analyse only base classes (META-INF/versions/* duplicate names)
  val zip = new java.util.zip.ZipFile(pgjdbcJar.toIO)
  try
    for e <- zip.entries.asScala if e.getName.endsWith(".class") && !e.getName.startsWith("META-INF/") do
      val in = zip.getInputStream(e)
      try analyzer.analyzeClass(in, e.getName) finally in.close()
  finally zip.close()
  builder.getClasses.asScala.toVector.flatMap { c =>
    val file = sourceFileOf(c)
    c.getMethods.asScala.toVector.collect {
      case m if m.getInstructionCounter.getCoveredCount > 0 =>
        MethodCov(file, c.getName.replace('/', '.'), m.getName, m.getDesc, m.getLineCounter.getCoveredCount)
    }
  }

val execs = os.list(covDir).filter(_.ext == "exec").sortBy(_.last)
if execs.isEmpty then sys.error(s"no .exec files in $covDir; run: sbtn scala-native-jdbc-postgres-coverage/test")

val perSuite: Map[String, Vector[MethodCov]] =
  execs.map(e => e.last.stripSuffix(".exec") -> analyse(e)).toMap
val suiteFiles: Map[String, Set[String]] = perSuite.view.mapValues(_.map(_.sourceFile).toSet).toMap

os.write.over(
  covDir / "methods.tsv",
  ("suite\tsource_file\tclass\tmethod\tdescriptor\tcovered_lines" +:
    perSuite.toSeq.sortBy(_._1).flatMap((s, ms) => ms.map(m => s"$s\t${m.sourceFile}\t${m.cls}\t${m.method}\t${m.desc}\t${m.lines}")))
    .mkString("\n") + "\n"
)

// optional: test outcomes from the sbt log, to tell suites that ran from suites that failed on the JVM
val outcomes: Map[String, String] = opt("--outcomes").map(os.Path(_, root)).filter(os.exists).map { log =>
  val Line = """.*\b(tests\.\w+|org\.postgresql\.test\.\w+(?:\.\w+)*):?\s*$""".r
  val text = os.read.lines(log).map(_.replaceAll("\u001b\\[[0-9;]*m", ""))
  // munit prints "tests.FooTests:" then "  + name" / "==> X name"; count per suite
  val counts = mutable.Map.empty[String, (Int, Int)]
  var cur: Option[String] = None
  for l <- text do
    """^(?:\[info\]\s*)?([\w.]+Tests?|[\w.]+Test):\s*$""".r.findFirstMatchIn(l) match
      case Some(m) => cur = Some(m.group(1).split('.').last)
      case None =>
        cur.foreach { s =>
          val (p, f) = counts.getOrElse(s, (0, 0))
          if """^(?:\[info\]\s*)?\s*\+ """.r.findFirstIn(l).isDefined then counts(s) = (p + 1, f)
          else if l.contains("==> X ") then counts(s) = (p, f + 1)
        }
  counts.view.mapValues((p, f) => s"$p/${p + f}").toMap
}.getOrElse(Map.empty)

def statusCounts(fs: Iterable[String]) =
  fs.toList.groupBy(st).view.mapValues(_.size).toList.sortBy(_._1).map((k, v) => s"$k=$v").mkString(" ")

// ---------------------------------------------------------------- report
val allExecuted = suiteFiles.values.flatten.toSet
println(s"=== ${execs.size} suites with coverage; pgjdbc jar ${pgjdbcJar.last}")
println(s"files executed by any suite: ${allExecuted.size} (${statusCounts(allExecuted)})")
val neverExecuted = vendorFiles -- allExecuted
println(s"vendor files never executed by any suite: ${neverExecuted.size} (${statusCounts(neverExecuted)})")
val notInVendor = allExecuted.filterNot(vendorFiles)
if notInVendor.nonEmpty then println(s"  executed but not in vendor sources: ${notInVendor.toList.sorted.map(short).mkString(", ")}")
// The core = files executed by every suite that opens a connection (unit suites never connect).
val coreAnchor = opt("--core-anchor").getOrElse("org.postgresql.core.v3.ConnectionFactoryImpl")
val connecting = suiteFiles.filter(_._2(coreAnchor))
val common: Set[String] = if connecting.isEmpty then Set.empty else connecting.values.reduce(_ intersect _)
println(s"suites executing $coreAnchor: ${connecting.size} of ${suiteFiles.size} (the rest are unit suites)")
println(s"files executed by EVERY connecting suite (the unavoidable core): ${common.size}; ${statusCounts(common)}")
for (stt, group) <- common.groupBy(st).toList.sortBy(_._1) do
  println(s"  $stt (${group.size}): ${group.toList.sorted.map(short).mkString(", ")}")
println()

(opt("--suite"), opt("--file")) match
  case (Some(name), _) =>
    val ms = perSuite.getOrElse(name, sys.error(s"no coverage for $name"))
    val fs = suiteFiles(name)
    println(s"=== $name: ${fs.size} files, ${ms.size} methods; ${statusCounts(fs)}")
    for (stt, group) <- fs.groupBy(st).toList.sortBy(_._1) do
      println(s"  $stt (${group.size}): ${group.toList.sorted.map(short).mkString(", ")}")
  case (_, Some(file)) =>
    val full = if file.startsWith("org.") then file else s"org.postgresql.$file"
    val users = perSuite.toList.flatMap((s, ms) => ms.filter(_.sourceFile == full).map(s -> _))
    val byMethod = users.groupBy((_, m) => s"${m.cls.split('.').last}.${m.method}").view.mapValues(_.map(_._1).distinct).toList.sortBy(-_._2.size)
    println(s"=== $full (${st(full)}): executed by ${users.map(_._1).distinct.size} suites, ${byMethod.size} distinct methods")
    for (m, ss) <- byMethod do println(f"  ${ss.size}%4d  $m")
  case _ =>
    println("=== Per suite: pgjdbc files executed, and how many of them are not ported yet")
    println(f"${"suite"}%-46s ${"jvm"}%-9s ${"files"}%5s ${"todo"}%5s  not-ported files outside the common core")
    for (s, fs) <- suiteFiles.toList.sortBy((s, fs) => (fs.count(!done(_)), s)) do
      val extra = (fs -- common).filterNot(done).toList.sorted.map(short)
      println(f"$s%-46s ${outcomes.getOrElse(s, "")}%-9s ${fs.size}%5d ${fs.count(!done(_))}%5d  ${extra.mkString(", ")}")
    println()
    // Greedy slice order: repeatedly pick the suite that needs the fewest additional not-ported files
    println("=== Greedy order: next suite = fewest additional not-ported files (common core counted as Slice 1)")
    val portedSoFar = mutable.Set.from(common.filterNot(done))
    var remaining = suiteFiles.filter(_._2.nonEmpty)
    var step = 0
    while remaining.nonEmpty do
      val (s, fs) = remaining.minBy((s, fs) => ((fs.filterNot(done) -- portedSoFar).size, s))
      val add = (fs.filterNot(done) -- portedSoFar).toList.sorted
      step += 1
      println(f"$step%3d  $s%-46s +${add.size}%-3d ${add.map(short).mkString(", ")}")
      portedSoFar ++= add
      remaining -= s
