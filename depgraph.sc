//> using scala 3.6.4
//> using dep com.lihaoyi::os-lib:0.11.4

import scala.collection.mutable

val root = os.pwd
val files = os.read.lines(root / "pgjdbc.lst").filter(_.nonEmpty).map(root / os.RelPath(_))

// package -> list of files in that package
// file -> (fqcn, set of org.postgresql imports)

case class JavaFile(
  path:    os.Path,
  relPath: String,
  pkg:     String,
  fqcn:    String,      // package + className
  className: String,    // just the class name
  imports: Set[String], // org.postgresql.* imports only (resolved to package or fqcn)
  body:    String        // full source text (for same-package scanning)
)

def extractInfo(path: os.Path): JavaFile =
  val relPath = path.relativeTo(root).toString
  val content = os.read(path)
  val lines   = content.linesIterator.toVector
  val fileName = path.last.stripSuffix(".java")

  var pkg = ""
  val imports = mutable.Set.empty[String]

  for line <- lines do
    val trimmed = line.trim
    if trimmed.startsWith("package ") then
      pkg = trimmed.stripPrefix("package ").stripSuffix(";").trim
    else if trimmed.startsWith("import ") then
      var imp = trimmed.stripPrefix("import ").stripSuffix(";").trim
      // handle static imports
      if imp.startsWith("static ") then
        imp = imp.stripPrefix("static ").trim
      // only keep org.postgresql imports
      if imp.startsWith("org.postgresql") then
        imports += imp

  val fqcn = if pkg.nonEmpty then s"$pkg.$fileName" else fileName
  JavaFile(path, relPath, pkg, fqcn, fileName, imports.toSet, content)

val parsed = files.map(extractInfo)

// Build maps for resolution
// fqcn -> JavaFile
val byFqcn = parsed.map(f => f.fqcn -> f).toMap
// package -> list of fqcns in that package
val byPackage = parsed.groupBy(_.pkg).map((k, v) => k -> v.map(_.fqcn).toSet)

// Resolve an import to set of fqcns it could refer to
def resolve(imp: String): Set[String] =
  if imp.endsWith(".*") then
    val pkg = imp.stripSuffix(".*")
    byPackage.getOrElse(pkg, Set.empty)
  else
    // static import: org.postgresql.foo.Bar.method -> try org.postgresql.foo.Bar
    // class import: org.postgresql.foo.Bar -> exact match
    if byFqcn.contains(imp) then Set(imp)
    else
      // might be a static import like org.postgresql.core.Oid.UNSPECIFIED
      // try stripping last segment
      val parent = imp.lastIndexOf('.')
      if parent > 0 then
        val candidate = imp.substring(0, parent)
        if byFqcn.contains(candidate) then Set(candidate)
        else Set.empty // inner class or unresolvable
      else Set.empty

// Build same-package class name lookup: package -> Map(className -> fqcn)
val samePackageLookup: Map[String, Map[String, String]] =
  parsed.groupBy(_.pkg).map: (pkg, files) =>
    pkg -> files.map(f => f.className -> f.fqcn).toMap

// Word boundary pattern — we look for class names as whole words in source
// This catches: extends Foo, new Foo(), Foo.method(), (Foo), Foo<T>, etc.
def findSamePackageDeps(f: JavaFile): Set[String] =
  val siblings = samePackageLookup.getOrElse(f.pkg, Map.empty) - f.className
  siblings.flatMap: (className, fqcn) =>
    // Match className as a word boundary: preceded/followed by non-alphanumeric
    // Simple regex: \bClassName\b
    val pattern = s"\\b${java.util.regex.Pattern.quote(className)}\\b".r
    if pattern.findFirstIn(f.body).isDefined then Some(fqcn) else None
  .toSet

// Find cross-package FQN references in file body (e.g. org.postgresql.jdbc.PgConnection used without import)
val fqcnPattern = "org\\.postgresql\\.[a-zA-Z_][a-zA-Z0-9_.]*".r
def findFqcnBodyDeps(f: JavaFile): Set[String] =
  fqcnPattern.findAllIn(f.body).flatMap: ref =>
    // Try exact match first, then strip trailing segments (could be method/field access)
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

// Build adjacency list: fqcn -> set of fqcn dependencies (imports + same-package refs + FQN body refs)
val graph = parsed.map: f =>
  val importDeps = f.imports.flatMap(resolve)
  val samePackageDeps = findSamePackageDeps(f)
  val fqcnBodyDeps = findFqcnBodyDeps(f)
  val deps = (importDeps ++ samePackageDeps ++ fqcnBodyDeps) - f.fqcn // remove self-deps
  f.fqcn -> deps

// Print the graph
// Sort by number of dependencies (leaves first)
val sorted = graph.sortBy((fqcn, deps) => (deps.size, fqcn))

println(s"=== pgjdbc dependency graph (${parsed.size} files) ===")
println()

// Stats
val leaves = sorted.filter(_._2.isEmpty)
val maxDeps = sorted.maxBy(_._2.size)
println(s"Leaves (0 internal deps): ${leaves.size}")
println(s"Max deps: ${maxDeps._1} (${maxDeps._2.size} deps)")
println()

// Print full graph
for (fqcn, deps) <- sorted do
  if deps.isEmpty then
    println(s"$fqcn  (leaf)")
  else
    println(s"$fqcn")
    for d <- deps.toList.sorted do
      println(s"  -> $d")

// Also write a DOT file for visualization
val dot = new StringBuilder
dot.append("digraph pgjdbc {\n")
dot.append("  rankdir=LR;\n")
dot.append("  node [shape=box, fontsize=10];\n")
// shorten names for readability: strip org.postgresql. prefix
def short(fqcn: String): String = fqcn.stripPrefix("org.postgresql.")
for (fqcn, deps) <- graph do
  for d <- deps do
    dot.append(s"""  "${short(fqcn)}" -> "${short(d)}";\n""")
dot.append("}\n")
os.write.over(root / "pgjdbc-deps.dot", dot.toString)
println()
println(s"DOT graph written to pgjdbc-deps.dot")
