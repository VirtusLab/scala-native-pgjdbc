//> using scala 3.6.4
//> using dep com.lihaoyi::os-lib:0.11.4
//> using dep com.lihaoyi::upickle:4.1.0

import scala.collection.mutable
import ujson.*

val root = os.pwd

// Load pgjdbc source types from pgjdbc.lst
val pgjdbcFiles = os.read.lines(root / "pgjdbc.lst").filter(_.nonEmpty)
case class PgType(fqcn: String, className: String, pkg: String)

val pgTypes: Vector[PgType] = pgjdbcFiles.map: line =>
  val stripped = line
    .replaceFirst("vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/", "")
    .replaceFirst("vendor/pgjdbc/pgjdbc/src/main/[^/]+/org/postgresql/", "")
    .replace("/", ".")
    .stripSuffix(".java")
  val lastDot = stripped.lastIndexOf('.')
  val (pkg, className) = if lastDot > 0 then
    (stripped.substring(0, lastDot), stripped.substring(lastDot + 1))
  else ("", stripped)
  PgType(s"org.postgresql.$stripped", className, pkg)
.toVector

// Deduplicate class names that appear in multiple packages — track all of them
val typesByClassName: Map[String, Vector[PgType]] = pgTypes.groupBy(_.className)

// Load test files (both .scala and .ignored — need full picture for dependency analysis)
val testDir = root / "scala-native-jdbc-postgres-tests" / "src" / "test" / "scala" / "tests"
val testFiles = os.list(testDir).filter(p => p.last.endsWith(".scala") || p.last.endsWith(".ignored")).sorted

case class TestFile(path: os.Path, name: String, body: String)
val tests: Vector[TestFile] = testFiles.map: p =>
  val name = if p.last.endsWith(".scala") then p.last.stripSuffix(".scala")
             else p.last.stripSuffix(".ignored")
  TestFile(p, name, os.read(p))
.toVector

// Also load original Java test files for cross-referencing
val javaTestDir = root / "vendor" / "pgjdbc" / "pgjdbc" / "src" / "test" / "java" / "org" / "postgresql" / "test"
val javaTestFiles = if os.exists(javaTestDir) then
  os.walk(javaTestDir).filter(_.last.endsWith(".java")).sorted
else Vector.empty
val javaTests: Vector[TestFile] = javaTestFiles.map: p =>
  TestFile(p, p.last.stripSuffix(".java"), os.read(p))
.toVector

println(s"Loaded ${pgTypes.size} pgjdbc types, ${tests.size} ported tests, ${javaTests.size} original Java tests")
println()

// For each type, find which tests reference it (by class name, word boundary)
// For each test, find which types it references
// We scan both ported Scala tests AND original Java tests

val typeToPortedTests = mutable.Map.empty[String, mutable.Set[String]] // fqcn -> set of test names
val portedTestToTypes = mutable.Map.empty[String, mutable.Set[String]] // test name -> set of fqcns
val typeToJavaTests = mutable.Map.empty[String, mutable.Set[String]]
val javaTestToTypes = mutable.Map.empty[String, mutable.Set[String]]

// Precompile regexes for each unique class name
val classNameRegexes: Map[String, scala.util.matching.Regex] =
  typesByClassName.keys.map: cn =>
    cn -> s"\\b${java.util.regex.Pattern.quote(cn)}\\b".r
  .toMap

// Build fqcn lookup for resolving FQN body references
val byFqcn: Map[String, PgType] = pgTypes.map(t => t.fqcn -> t).toMap

// Find FQN references (org.postgresql.foo.Bar) in body text and resolve to known types
val fqcnPattern = "org\\.postgresql\\.[a-zA-Z_][a-zA-Z0-9_.]*".r
def findFqcnRefs(body: String): Set[String] =
  fqcnPattern.findAllIn(body).flatMap: ref =>
    var candidate = ref
    var found = Set.empty[String]
    while candidate.nonEmpty && found.isEmpty do
      if byFqcn.contains(candidate) then
        found = Set(candidate)
      else
        val lastDot = candidate.lastIndexOf('.')
        candidate = if lastDot > 0 then candidate.substring(0, lastDot) else ""
    found
  .toSet

def scanTestBody(body: String): Set[String] =
  val refs = mutable.Set.empty[String]
  // Class name word-boundary matching
  for (cn, regex) <- classNameRegexes do
    if regex.findFirstIn(body).isDefined then
      typesByClassName(cn).foreach(pt => refs += pt.fqcn)
  // FQN body references (precise, no ambiguity)
  refs ++= findFqcnRefs(body)
  refs.toSet

// Scan ported Scala tests
for test <- tests do
  val refs = scanTestBody(test.body)
  for fqcn <- refs do
    typeToPortedTests.getOrElseUpdate(fqcn, mutable.Set.empty) += test.name
  portedTestToTypes(test.name) = mutable.Set.from(refs)

// Scan original Java tests
for test <- javaTests do
  val refs = scanTestBody(test.body)
  for fqcn <- refs do
    typeToJavaTests.getOrElseUpdate(fqcn, mutable.Set.empty) += test.name
  javaTestToTypes(test.name) = mutable.Set.from(refs)

// Check for command line args
val query = sys.env.get("QUERY").map(_.trim)

query match
  case Some(query) if query.nonEmpty =>
    // Check if it's a test name or a type name
    val isTest = tests.exists(_.name == query) || javaTests.exists(_.name == query)
    val isType = pgTypes.exists(t => t.fqcn == query || t.className == query || t.fqcn.endsWith(s".$query"))

    if isTest then
      println(s"=== Test: $query ===")
      println()
      portedTestToTypes.get(query).foreach: types =>
        println(s"References ${types.size} pgjdbc types (ported Scala test):")
        types.toList.sorted.foreach(t => println(s"  $t"))
      javaTestToTypes.get(query).foreach: types =>
        println(s"References ${types.size} pgjdbc types (original Java test):")
        types.toList.sorted.foreach(t => println(s"  $t"))
    else if isType then
      // Resolve to fqcn
      val fqcns = pgTypes.filter(t => t.fqcn == query || t.className == query || t.fqcn.endsWith(s".$query")).map(_.fqcn)
      for fqcn <- fqcns do
        println(s"=== Type: $fqcn ===")
        println()
        typeToPortedTests.get(fqcn).foreach: ts =>
          println(s"Referenced by ${ts.size} ported Scala tests:")
          ts.toList.sorted.foreach(t => println(s"  $t"))
        typeToJavaTests.get(fqcn).foreach: ts =>
          println(s"Referenced by ${ts.size} original Java tests:")
          ts.toList.sorted.foreach(t => println(s"  $t"))
        println()
    else
      println(s"Not found: $query")
      println("Try a test name (e.g. StatementTests) or type (e.g. PgStatement or org.postgresql.jdbc.PgStatement)")

  case _ =>
    // Default: dump the full bidirectional mapping as JSON
    val result = ujson.Obj(
      "typeToPortedTests" -> ujson.Obj.from(
        typeToPortedTests.toSeq.sortBy(_._1).map((k, v) => k -> ujson.Arr.from(v.toSeq.sorted))
      ),
      "portedTestToTypes" -> ujson.Obj.from(
        portedTestToTypes.toSeq.sortBy(_._1).map((k, v) => k -> ujson.Arr.from(v.toSeq.sorted))
      ),
      "typeToJavaTests" -> ujson.Obj.from(
        typeToJavaTests.toSeq.sortBy(_._1).map((k, v) => k -> ujson.Arr.from(v.toSeq.sorted))
      ),
      "javaTestToTypes" -> ujson.Obj.from(
        javaTestToTypes.toSeq.sortBy(_._1).map((k, v) => k -> ujson.Arr.from(v.toSeq.sorted))
      )
    )
    os.write.over(root / "type-tests.json", ujson.write(result, indent = 2))
    println(s"Full mapping written to type-tests.json")
    println()

    // Print summary stats
    println("=== Types most referenced by ported tests (top 30) ===")
    typeToPortedTests.toSeq.sortBy(-_._2.size).take(30).foreach: (fqcn, ts) =>
      println(f"  ${ts.size}%3d tests  $fqcn")
    println()

    println("=== Ported tests referencing most types (top 30) ===")
    portedTestToTypes.toSeq.sortBy(-_._2.size).take(30).foreach: (test, types) =>
      println(f"  ${types.size}%3d types  $test")
    println()

    println("=== Types with NO ported test coverage ===")
    val uncovered = pgTypes.filter(t => !typeToPortedTests.contains(t.fqcn)).map(_.fqcn).sorted
    uncovered.foreach(t => println(s"  $t"))
    println(s"  (${uncovered.size} types with no ported test coverage)")
