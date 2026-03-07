//> using scala 3.6.4
//> using dep com.lihaoyi::os-lib:0.11.4
//> using dep com.lihaoyi::upickle:4.1.0

import scala.collection.mutable

val root = os.pwd

// Load dep graph
val depDot = os.read(root / "pgjdbc-deps.dot")
val edgePattern = """"([^"]+)" -> "([^"]+)"""".r
val allEdges: Vector[(String, String)] = edgePattern.findAllMatchIn(depDot).map: m =>
  (s"org.postgresql.${m.group(1)}", s"org.postgresql.${m.group(2)}")
.toVector

// Wave 5 types (the 30 cyclic bridge types)
// Classified as: interface, abstract, enum, or class
val wave5Types: Map[String, String] = Map(
  "org.postgresql.PGConnection"                      -> "interface",
  "org.postgresql.PGProperty"                        -> "enum",
  "org.postgresql.Driver"                            -> "class",
  "org.postgresql.copy.CopyIn"                       -> "interface",
  "org.postgresql.copy.CopyOperation"                -> "interface",
  "org.postgresql.copy.CopyOut"                      -> "interface",
  "org.postgresql.core.BaseConnection"               -> "interface",
  "org.postgresql.core.BaseStatement"                -> "interface",
  "org.postgresql.core.CachedQuery"                  -> "class",
  "org.postgresql.core.Field"                        -> "class",
  "org.postgresql.core.NativeQuery"                  -> "class",
  "org.postgresql.core.Oid"                          -> "class",
  "org.postgresql.core.ParameterList"                -> "interface",
  "org.postgresql.core.Parser"                       -> "class",
  "org.postgresql.core.Query"                        -> "interface",
  "org.postgresql.core.QueryExecutor"                -> "interface",
  "org.postgresql.core.ResultCursor"                 -> "interface",
  "org.postgresql.core.ResultHandlerBase"            -> "class",
  "org.postgresql.core.v3.QueryExecutorImpl"         -> "class",
  "org.postgresql.core.v3.SimpleParameterList"       -> "class",
  "org.postgresql.core.v3.SimpleQuery"               -> "class",
  "org.postgresql.ds.PGConnectionPoolDataSource"     -> "class",
  "org.postgresql.ds.common.BaseDataSource"          -> "abstract",
  "org.postgresql.jdbc.PgArray"                      -> "class",
  "org.postgresql.jdbc.PgConnection"                 -> "class",
  "org.postgresql.jdbc.PgResultSet"                  -> "class",
  "org.postgresql.jdbc.PgStatement"                  -> "class",
  "org.postgresql.jdbc.TimestampUtils"               -> "class",
  "org.postgresql.largeobject.LargeObject"           -> "class",
  "org.postgresql.largeobject.LargeObjectManager"    -> "class",
)

val wave5Set = wave5Types.keySet

// Build deps within wave5 only
val internalDeps: Map[String, Set[String]] = wave5Set.map: t =>
  val deps = allEdges.collect:
    case (from, to) if from == t && wave5Set.contains(to) => to
  .toSet
  t -> deps
.toMap

// Also load bridge types from earlier waves (waves 0-4) — these are already implemented
val allBridgeTypes = os.read.lines(root / "bridge-types.lst").filter(_.nonEmpty).toSet
val earlierBridges = allBridgeTypes -- wave5Set

def short(fqcn: String): String = fqcn.stripPrefix("org.postgresql.")

// Topological sub-layering within wave5
// Interfaces/enums with no wave5 deps go first, then classes that depend on them
val assigned = mutable.Map.empty[String, Int]
val remaining = mutable.Set.from(wave5Set)
var layer = 0

while remaining.nonEmpty do
  val ready = remaining.filter: t =>
    internalDeps(t).forall(assigned.contains)

  if ready.isEmpty then
    // Find the best candidates to break the cycle:
    // Prefer interfaces/enums (they have no implementation to write)
    // Among those, prefer ones with fewest unresolved deps
    val interfaces = remaining.filter(t => wave5Types(t) == "interface" || wave5Types(t) == "enum")
    val toBreak = if interfaces.nonEmpty then
      // Pick the interface with the most dependents (most useful to unblock)
      val dependentCount = interfaces.map: t =>
        t -> remaining.count(other => internalDeps(other).contains(t))
      dependentCount.maxBy(_._2)._1
    else
      // Pick the class with the fewest unresolved deps
      remaining.minBy(t => internalDeps(t).count(!assigned.contains(_)))

    println(s"  [cycle break] Forcing ${short(toBreak)} (${wave5Types(toBreak)}) into sub-wave $layer")
    assigned(toBreak) = layer
    remaining -= toBreak
  else
    ready.foreach: t =>
      assigned(t) = layer
      remaining -= t
    layer += 1

// Group into sub-waves
val subWaves = assigned.toVector.groupBy(_._2).toVector.sortBy(_._1).map: (sw, members) =>
  sw -> members.map(_._1).sortBy(t => (wave5Types(t), short(t)))

// Also figure out which clusters from wave5 each sub-wave unblocks
val clustersJson = ujson.read(os.read(root / "clusters.json"))
val planJson = ujson.read(os.read(root / "migration-plan.json"))

// Get wave5 clusters from migration-plan.json
val wave5Clusters = planJson.arr.find(w => w("wave").num.toInt == 5).get("clusters").arr

println()
println("=" * 80)
println("WAVE 5 BREAKDOWN — Sub-waves for the cyclic core")
println("=" * 80)
println()
println("Within wave 5, these sub-waves should be implemented in order.")
println("Interfaces/enums define contracts (no impl needed), classes implement them.")
println()

var cumulativeTypes = 0
for (sw, members) <- subWaves do
  val interfaces = members.filter(t => wave5Types(t) == "interface" || wave5Types(t) == "enum")
  val classes = members.filter(t => wave5Types(t) == "class" || wave5Types(t) == "abstract")
  cumulativeTypes += members.size

  println(s"━━━ Sub-wave 5.$sw ━━━  (${members.size} types: ${interfaces.size} interfaces/enums, ${classes.size} classes) [cumulative: $cumulativeTypes/${wave5Set.size}]")

  for t <- members do
    val kind = wave5Types(t)
    val w5deps = internalDeps(t).toList.sorted.map(short)
    val depStr = if w5deps.isEmpty then "" else s"  ← depends on: ${w5deps.mkString(", ")}"
    val kindTag = kind match
      case "interface" => "[IFACE]"
      case "enum"      => "[ENUM] "
      case "abstract"  => "[ABSTR]"
      case _           => "[CLASS]"
    println(s"  $kindTag ${short(t)}$depStr")

  // Check which wave5 clusters become unblocked after this sub-wave
  val implementedSoFar = assigned.filter(_._2 <= sw).keySet
  val newlyUnblocked = wave5Clusters.filter: c =>
    val clusterTypes = c("types").arr.map(_.str).toSet
    val clusterBridgeDeps = c("bridgeDeps").arr.map(_.str).toSet
    val wave5BridgeDeps = clusterBridgeDeps.intersect(wave5Set)
    // All wave5 bridge deps are implemented
    wave5BridgeDeps.forall(implementedSoFar.contains) &&
    // And at least one wave5 dep was just implemented in this sub-wave
    wave5BridgeDeps.exists(d => assigned.get(d).contains(sw))

  if newlyUnblocked.nonEmpty then
    println(s"  ── Clusters unblocked:")
    for c <- newlyUnblocked do
      val types = c("types").arr.map(_.str)
      val tests = c("tests").arr.map(_.str)
      println(s"     Cluster (${types.size} types, ${tests.size} tests)")
      types.take(5).foreach(t => println(s"       ${short(t)}"))
      if types.size > 5 then println(s"       ... and ${types.size - 5} more")
      tests.foreach(t => println(s"       TEST: $t"))

  println()

// Summary
println("=" * 80)
println("SUMMARY")
println("=" * 80)
val ifaceCount = wave5Types.count(_._2 == "interface")
val enumCount = wave5Types.count(_._2 == "enum")
val abstractCount = wave5Types.count(_._2 == "abstract")
val classCount = wave5Types.count(_._2 == "class")
println(s"Wave 5 total: ${wave5Set.size} types ($ifaceCount interfaces, $enumCount enums, $abstractCount abstract, $classCount classes)")
println(s"Sub-waves: ${subWaves.size}")
println()
println("Implementation strategy:")
println("  1. Port interfaces first — they define the contracts with no implementation")
println("  2. Port enums — simple type definitions")
println("  3. Port data classes (Field, CachedQuery, NativeQuery, Oid) — simple state holders")
println("  4. Port utility classes (Parser, TimestampUtils, ResultHandlerBase)")
println("  5. Port the big impls (PgConnection, PgStatement, PgResultSet, QueryExecutorImpl)")
println("  6. Port DataSource layer (BaseDataSource, PGConnectionPoolDataSource)")
