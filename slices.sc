//> using scala 3.6.4
//> using dep com.lihaoyi::os-lib:0.11.4

// Slice analysis for the test-driven port (PLAN.md §2.1, §5.3).
//
// 1. Builds the file-level dependency graph of pgjdbc's main sources (vendor/pgjdbc), from imports,
//    same-package simple names, fully-qualified references and class names in string literals
//    (runtime-loaded classes, e.g. ObjectFactory.instantiate / PGProperty defaults).
// 2. Computes strongly connected components (dependency cycles).
// 3. For every test suite (.scala and .ignored) computes the pgjdbc files it reaches: the types it
//    references (directly or through test helpers), plus org.postgresql.Driver, which every
//    DriverManager connection goes through, closed transitively over the graph.
// 4. Joins each file with its re-scale migration status and prints a per-suite ranking.
//
// usage: scala-cli run slices.sc -- [--suite NAME] [--no-strings] [--edges-from FQCN]

import scala.collection.mutable

val root = os.pwd
val mainRoot = root / "vendor" / "pgjdbc" / "pgjdbc" / "src" / "main" / "java"
val testRoot = root / "scala-native-jdbc-postgres-tests" / "src" / "test" / "scala"

val argv = args.toList
def flag(name: String) = argv.contains(name)
def opt(name: String) = argv.sliding(2).collectFirst { case List(`name`, v) => v }
val useStrings = !flag("--no-strings")

// ---------------------------------------------------------------- source scrubbing
/** Removes comments; returns (code without comments and string contents, string literals). */
def scrub(src: String): (String, List[String]) =
  val out = new StringBuilder
  val strings = mutable.ListBuffer.empty[String]
  var i = 0
  val n = src.length
  while i < n do
    val c = src(i)
    if c == '/' && i + 1 < n && src(i + 1) == '/' then
      while i < n && src(i) != '\n' do i += 1
    else if c == '/' && i + 1 < n && src(i + 1) == '*' then
      i += 2
      while i + 1 < n && !(src(i) == '*' && src(i + 1) == '/') do i += 1
      i += 2
    else if c == '"' then
      val tripleQuote = src.startsWith("\"\"\"", i)
      val sb = new StringBuilder
      if tripleQuote then
        i += 3
        while i < n && !src.startsWith("\"\"\"", i) do { sb += src(i); i += 1 }
        i += 3
      else
        i += 1
        while i < n && src(i) != '"' && src(i) != '\n' do
          if src(i) == '\\' && i + 1 < n then { sb += src(i); sb += src(i + 1); i += 2 }
          else { sb += src(i); i += 1 }
        i += 1
      strings += sb.toString
      out ++= "\"\""
    else if c == '\'' && i + 2 < n && (src(i + 2) == '\'' || (src(i + 1) == '\\' && i + 3 < n && src(i + 3) == '\'')) then
      // Java/Scala char literal ('x' or '\n'); Scala symbols/type params are not affected
      i += (if src(i + 1) == '\\' then 4 else 3)
      out ++= "' '"
    else
      out += c
      i += 1
  (out.toString, strings.toList)

val Ident = """\b([A-Z][A-Za-z0-9_]*)\b""".r
val Fqcn = """\borg\.postgresql(?:\.[a-z][a-z0-9_]*)*\.[A-Z][A-Za-z0-9_]*""".r

// ---------------------------------------------------------------- main graph
case class MainFile(rel: String, pkg: String, fqcn: String, simple: String, code: String, strings: List[String])

val mainFiles: Vector[MainFile] =
  os.walk(mainRoot).filter(p => p.ext == "java" && p.last != "package-info.java").sorted.map { p =>
    val (code, strings) = scrub(os.read(p))
    val pkg = """(?m)^\s*package\s+([\w.]+)\s*;""".r.findFirstMatchIn(code).map(_.group(1)).getOrElse("")
    val simple = p.last.stripSuffix(".java")
    MainFile(p.relativeTo(root).toString, pkg, s"$pkg.$simple", simple, code, strings)
  }.toVector

val byFqcn = mainFiles.map(f => f.fqcn -> f).toMap
val byPkg = mainFiles.groupBy(_.pkg)

/** Resolves an fqcn-like string, possibly naming a nested type or member, to a top-level file. */
def resolveFqcn(s: String): Option[String] =
  val parts = s.split('.').toList
  (parts.length to 2 by -1).iterator.map(k => parts.take(k).mkString(".")).find(byFqcn.contains)

/** Simple names visible in a file through imports: name -> fqcn of the top-level file. */
def importScope(code: String): (Map[String, String], Set[String]) =
  val single = mutable.Map.empty[String, String]
  val wildcardPkgs = mutable.Set.empty[String]
  // Java: import a.b.C; import a.b.*; import static a.b.C.m;
  for m <- """(?m)^\s*import\s+(static\s+)?(org\.postgresql[\w.]*?)(\.\*)?\s*;""".r.findAllMatchIn(code) do
    val path = m.group(2)
    if m.group(1) != null then resolveFqcn(path).foreach(f => single(f.split('.').last) = f)
    else if m.group(3) != null then
      if byPkg.contains(path) then wildcardPkgs += path else resolveFqcn(path).foreach(f => single(f.split('.').last) = f)
    else resolveFqcn(path).foreach(f => single(path.split('.').last) = f)
  // Scala: import org.postgresql.x.{A, B as C}; import org.postgresql.x.*; import org.postgresql.x.A
  for m <- """(?m)^\s*import\s+(org\.postgresql[\w.]*)\.\{([^}]*)\}""".r.findAllMatchIn(code) do
    val base = m.group(1)
    m.group(2).split(',').map(_.trim).filter(_.nonEmpty).foreach { sel =>
      val (orig, alias) = sel.split("""\s+as\s+|\s*=>\s*""").toList match
        case List(a, b) => (a.trim, b.trim)
        case _ => (sel, sel)
      if orig == "*" || orig == "_" then { if byPkg.contains(base) then wildcardPkgs += base }
      else resolveFqcn(s"$base.$orig").foreach(f => single(alias) = f)
    }
  for m <- """(?m)^\s*import\s+(org\.postgresql[\w.]*?)(?:\.(\*|_))?\s*$""".r.findAllMatchIn(code) do
    val path = m.group(1)
    if m.group(2) != null then { if byPkg.contains(path) then wildcardPkgs += path else resolveFqcn(path).foreach(f => single(f.split('.').last) = f) }
    else resolveFqcn(path).foreach(f => single(path.split('.').last) = f)
  (single.toMap, wildcardPkgs.toSet)

/** Main-source files referenced from a piece of code in package `pkg` (pkg = "" for tests). */
def references(code: String, strings: List[String], pkg: String, self: Option[String]): (Set[String], Set[String]) =
  val (single, wildcards) = importScope(code)
  val samePkg = byPkg.getOrElse(pkg, Vector.empty).map(f => f.simple -> f.fqcn).toMap
  val wildcardNames = wildcards.toList.flatMap(p => byPkg(p).map(f => f.simple -> f.fqcn)).toMap
  val names = Ident.findAllMatchIn(code).map(_.group(1)).toSet
  val viaNames = names.flatMap(n => single.get(n).orElse(samePkg.get(n)).orElse(wildcardNames.get(n)))
  val viaFqcn = Fqcn.findAllIn(code).flatMap(resolveFqcn).toSet
  val viaStrings =
    if useStrings then strings.flatMap(s => Fqcn.findAllIn(s).flatMap(resolveFqcn)).toSet else Set.empty[String]
  val static = (viaNames ++ viaFqcn) -- self
  (static, viaStrings -- self -- static)

val staticEdges = mutable.Map.empty[String, Set[String]]
val runtimeEdges = mutable.Map.empty[String, Set[String]]
for f <- mainFiles do
  val (s, r) = references(f.code, f.strings, f.pkg, Some(f.fqcn))
  staticEdges(f.fqcn) = s
  runtimeEdges(f.fqcn) = r
def edges(f: String): Set[String] = staticEdges(f) ++ runtimeEdges(f)

// ---------------------------------------------------------------- SCCs (Tarjan, iterative)
def sccs(nodes: Seq[String], next: String => Set[String]): List[List[String]] =
  val index = mutable.Map.empty[String, Int]
  val low = mutable.Map.empty[String, Int]
  val onStack = mutable.Set.empty[String]
  val stack = mutable.Stack.empty[String]
  val result = mutable.ListBuffer.empty[List[String]]
  var counter = 0
  for start <- nodes if !index.contains(start) do
    val work = mutable.Stack[(String, Iterator[String])]()
    index(start) = counter; low(start) = counter; counter += 1
    stack.push(start); onStack += start
    work.push(start -> next(start).iterator)
    while work.nonEmpty do
      val (v, it) = work.top
      if it.hasNext then
        val w = it.next()
        if !index.contains(w) then
          index(w) = counter; low(w) = counter; counter += 1
          stack.push(w); onStack += w
          work.push(w -> next(w).iterator)
        else if onStack(w) then low(v) = low(v) min index(w)
      else
        work.pop()
        if work.nonEmpty then { val u = work.top._1; low(u) = low(u) min low(v) }
        if low(v) == index(v) then
          val comp = mutable.ListBuffer.empty[String]
          var w = ""
          while { w = stack.pop(); onStack -= w; comp += w; w != v } do ()
          result += comp.toList.sorted
  result.toList

def closure(roots: Set[String], next: String => Set[String]): Set[String] =
  val seen = mutable.Set.from(roots)
  val todo = mutable.Queue.from(roots)
  while todo.nonEmpty do
    for w <- next(todo.dequeue()) if !seen(w) do { seen += w; todo += w }
  seen.toSet

// ---------------------------------------------------------------- re-scale status
val rescale =
  val onPath = os.proc("sh", "-c", "command -v re-scale || true").call().out.trim()
  if onPath.nonEmpty then onPath else (os.home / ".local" / "share" / "re-scale" / "0.1.5" / "bin" / "re-scale").toString
val knownStatus = Set("ported", "in_progress", "not_started", "needs_rewrite", "skipped", "blocked")
val status: Map[String, String] =
  os.proc(rescale, "db", "migration", "list").call(cwd = root).out.lines()
    .map(_.trim.split("\\s+").toList)
    .collect { case _ :: src :: rest if src.endsWith(".java") && rest.exists(knownStatus) =>
      val st = rest.find(knownStatus).get
      src.stripPrefix("vendor/pgjdbc/pgjdbc/src/main/java/").stripSuffix(".java").replace('/', '.') -> st
    }.toMap
def st(f: String) = status.getOrElse(f, "untracked")
def done(f: String) = st(f) == "ported"
def short(f: String) = f.stripPrefix("org.postgresql.")

// ---------------------------------------------------------------- tests
case class TestFile(path: os.Path, name: String, enabled: Boolean, isSuite: Boolean, defines: Set[String], code: String, strings: List[String])

val testFiles: Vector[TestFile] =
  os.walk(testRoot, skip = p => p.last == "target" || p.last == "project")
    .filter(p => os.isFile(p) && (p.ext == "scala" || p.ext == "ignored")).sorted.map { p =>
      val (code, strings) = scrub(os.read(p))
      val defines = """\b(?:class|object|trait|enum)\s+([A-Z]\w*)""".r.findAllMatchIn(code).map(_.group(1)).toSet
      val base = p.last.stripSuffix(".scala").stripSuffix(".ignored")
      val isSuite = """extends\s+(?:munit\.)?FunSuite|extends\s+BaseTest|extends\s+\w*Suite\b""".r.findFirstIn(code).isDefined
      TestFile(p, base, p.ext == "scala", isSuite, defines, code, strings)
    }.toVector

// Prefer the enabled copy when both X.scala and X.ignored exist (e.g. TestUtil).
val testByName = testFiles.groupBy(_.name).map((n, fs) => n -> fs.find(_.enabled).getOrElse(fs.head))
val helperDefs: Map[String, TestFile] =
  testByName.values.filterNot(_.isSuite).flatMap(t => t.defines.map(_ -> t)).toMap

def testDirect(t: TestFile): Set[String] =
  val (s, r) = references(t.code, t.strings, "", None)
  s ++ r

/** Helper test files a test file uses, transitively. */
def helpersOf(t: TestFile): Set[TestFile] =
  val seen = mutable.Set.empty[TestFile]
  val todo = mutable.Queue(t)
  while todo.nonEmpty do
    val cur = todo.dequeue()
    val names = Ident.findAllMatchIn(cur.code).map(_.group(1)).toSet
    for n <- names; h <- helperDefs.get(n) if h != t && !seen(h) do { seen += h; todo += h }
  seen.toSet

val driver = "org.postgresql.Driver"
case class SuiteInfo(t: TestFile, direct: Set[String], closure: Set[String], todo: Set[String])

val suites: Vector[SuiteInfo] =
  testByName.values.filter(_.isSuite).toVector.sortBy(_.name).map { t =>
    val direct = (testDirect(t) ++ helpersOf(t).flatMap(testDirect)) + driver
    val cl = closure(direct, edges)
    SuiteInfo(t, direct, cl, cl.filterNot(done))
  }

// ---------------------------------------------------------------- report
val comps = sccs(mainFiles.map(_.fqcn), edges)
val bigComps = comps.filter(_.size > 1).sortBy(-_.size)
val staticComps = sccs(mainFiles.map(_.fqcn), staticEdges).filter(_.size > 1).sortBy(-_.size)
val driverClosure = closure(Set(driver), edges)
val driverStaticClosure = closure(Set(driver), staticEdges)

def statusCounts(fs: Set[String]) =
  fs.toList.groupBy(st).view.mapValues(_.size).toList.sortBy(_._1).map((k, v) => s"$k=$v").mkString(" ")

println(s"=== pgjdbc main graph: ${mainFiles.size} files, ${mainFiles.map(f => edges(f.fqcn).size).sum} edges " +
  s"(${runtimeEdges.values.map(_.size).sum} only via string literals${if useStrings then "" else ", disabled"})")
println(s"re-scale status of all files: ${statusCounts(mainFiles.map(_.fqcn).toSet)}")
println()
println(s"=== Cycles (SCCs with >1 file): ${bigComps.size}; sizes ${bigComps.map(_.size).mkString(", ")}")
println(s"    static edges only (no string literals): sizes ${staticComps.map(_.size).mkString(", ")}")
for c <- bigComps.take(1) do
  println(s"  largest SCC (${c.size} files): ${statusCounts(c.toSet)}")
  for (stt, fs) <- c.groupBy(st).toList.sortBy(_._1) do println(s"    $stt: ${fs.map(short).mkString(", ")}")
for c <- bigComps.drop(1) do println(s"  SCC ${c.size}: ${c.map(short).mkString(", ")}")
println()
println(s"=== Closure of org.postgresql.Driver: ${driverClosure.size} files (static only: ${driverStaticClosure.size}); ${statusCounts(driverClosure)}")
println()

opt("--edges-from").foreach { f =>
  val full = if f.startsWith("org.") then f else s"org.postgresql.$f"
  println(s"=== Edges from $full")
  println(s"  static : ${staticEdges.getOrElse(full, Set.empty).toList.sorted.map(short).mkString(", ")}")
  println(s"  strings: ${runtimeEdges.getOrElse(full, Set.empty).toList.sorted.map(short).mkString(", ")}")
  println()
}

opt("--suite") match
  case Some(name) =>
    suites.find(_.t.name == name) match
      case None => println(s"no suite named $name")
      case Some(s) =>
        println(s"=== ${s.t.name} (${if s.t.enabled then "enabled" else "ignored"})")
        println(s"  helpers: ${helpersOf(s.t).map(_.name).toList.sorted.mkString(", ")}")
        println(s"  direct pgjdbc refs (${s.direct.size}): ${s.direct.toList.sorted.map(short).mkString(", ")}")
        println(s"  closure: ${s.closure.size} files; ${statusCounts(s.closure)}")
        for (stt, fs) <- s.todo.groupBy(st).toList.sortBy(_._1) do
          println(s"  $stt (${fs.size}): ${fs.toList.sorted.map(short).mkString(", ")}")
  case None =>
    println("=== Suites: closure size and files not yet ported in it (sorted by not-ported count)")
    println(f"${"suite"}%-44s ${"state"}%-8s ${"direct"}%6s ${"closure"}%7s ${"todo"}%5s")
    for s <- suites.sortBy(s => (s.todo.size, s.t.name)) do
      println(f"${s.t.name}%-44s ${if s.t.enabled then "enabled" else "ignored"}%-8s ${s.direct.size}%6d ${s.closure.size}%7d ${s.todo.size}%5d")
    val sizes = suites.map(_.closure.size).sorted
    println()
    println(s"closure sizes: min ${sizes.head}, median ${sizes(sizes.size / 2)}, max ${sizes.last} (of ${mainFiles.size} files)")
