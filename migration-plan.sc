//> using scala 3.6.4
//> using dep com.lihaoyi::os-lib:0.11.4
//> using dep com.lihaoyi::upickle:4.1.0

import scala.collection.mutable

val root = os.pwd

// Load all inputs
val bridgeTypes = os.read.lines(root / "bridge-types.lst").filter(_.nonEmpty).toSet
val clustersJson = ujson.read(os.read(root / "clusters.json"))
val depDot = os.read(root / "pgjdbc-deps.dot")
val edgePattern = """"([^"]+)" -> "([^"]+)"""".r

// Parse all edges from dep graph
val allEdges: Vector[(String, String)] = edgePattern.findAllMatchIn(depDot).map: m =>
  (s"org.postgresql.${m.group(1)}", s"org.postgresql.${m.group(2)}")
.toVector

// Build full dependency map: type -> set of types it depends on
val depsOf = mutable.Map.empty[String, mutable.Set[String]]
for (from, to) <- allEdges do
  depsOf.getOrElseUpdate(from, mutable.Set.empty) += to

// Also track reverse (who depends on me)
val dependedOnBy = mutable.Map.empty[String, mutable.Set[String]]
for (from, to) <- allEdges do
  dependedOnBy.getOrElseUpdate(to, mutable.Set.empty) += from

def short(fqcn: String): String = fqcn.stripPrefix("org.postgresql.")

// === PHASE 1: Layer the bridge types ===
// A bridge type's "bridge deps" are the bridge types IT depends on.
// Layer 0 = bridge types with no bridge deps (leaves of the bridge subgraph)
// Layer N = bridge types whose bridge deps are all in layers < N

val bridgeDeps: Map[String, Set[String]] = bridgeTypes.map: bt =>
  bt -> depsOf.getOrElse(bt, mutable.Set.empty).filter(bridgeTypes.contains).toSet
.toMap

// Topological layering via Kahn's algorithm variant
val assigned = mutable.Map.empty[String, Int] // type -> layer
val remaining = mutable.Set.from(bridgeTypes)
var layer = 0

while remaining.nonEmpty do
  // Find bridge types whose unassigned bridge deps are empty
  val ready = remaining.filter: bt =>
    bridgeDeps(bt).forall(assigned.contains)

  if ready.isEmpty then
    // Cycle — just dump remaining into this layer
    println(s"WARNING: cycle detected among ${remaining.size} bridge types, forcing into layer $layer")
    remaining.foreach(bt => assigned(bt) = layer)
    remaining.clear()
  else
    ready.foreach: bt =>
      assigned(bt) = layer
      remaining -= bt
    layer += 1

val bridgeLayers: Vector[(Int, Vector[String])] =
  assigned.toVector.groupBy(_._2).toVector.sortBy(_._1).map: (layer, members) =>
    layer -> members.map(_._1).sortBy(short)

// === PHASE 2: For each cluster, find which bridge types it needs ===
case class ClusterInfo(
  idx: Int,
  types: Set[String],
  tests: Set[String],
  bridgeDeps: Set[String], // bridge types that cluster members depend on
  maxBridgeLayer: Int       // highest bridge layer needed = earliest this cluster can start
)

val clusters: Vector[ClusterInfo] = clustersJson.arr.zipWithIndex.map: (c, i) =>
  val types = c("types").arr.map(_.str).toSet
  val tests = c("tests").arr.map(_.str).toSet

  // Find all bridge types that any type in this cluster depends on
  val clusterBridgeDeps = types.flatMap: t =>
    depsOf.getOrElse(t, mutable.Set.empty).filter(bridgeTypes.contains)

  val maxLayer = if clusterBridgeDeps.isEmpty then 0
    else clusterBridgeDeps.map(bt => assigned.getOrElse(bt, 0)).max

  ClusterInfo(i + 1, types, tests, clusterBridgeDeps, maxLayer)
.toVector

// === PHASE 3: Build the migration waves ===
// Wave N = bridge layer N types + clusters that become unblocked at layer N

println("=" * 80)
println("MIGRATION PLAN — DAG-ordered waves")
println("=" * 80)
println()
println("Each wave can start once all previous waves are complete.")
println("Within a wave, items are independent and can be worked on in parallel.")
println()

// Group clusters by their max bridge layer
val clustersByWave = clusters
  .filter(c => c.types.nonEmpty || c.tests.nonEmpty)  // skip empty
  .groupBy(_.maxBridgeLayer)

// Merge bridge layers and clusters into waves
val maxLayer = (bridgeLayers.map(_._1) ++ clustersByWave.keys).max

// Track running totals
var totalBridgeTypes = 0
var totalClusterTypes = 0
var totalTests = 0

for w <- 0 to maxLayer do
  val bridges = bridgeLayers.find(_._1 == w).map(_._2).getOrElse(Vector.empty)
  val waveClusters = clustersByWave.getOrElse(w, Vector.empty)
    .filter(c => c.types.size + c.tests.size > 0)
    .sortBy(c => -(c.types.size + c.tests.size)) // largest first

  if bridges.nonEmpty || waveClusters.nonEmpty then
    val bridgeCount = bridges.size
    val clusterTypeCount = waveClusters.map(_.types.size).sum
    val testCount = waveClusters.map(_.tests.size).sum
    totalBridgeTypes += bridgeCount
    totalClusterTypes += clusterTypeCount
    totalTests += testCount

    println(s"━━━ Wave $w ━━━  ($bridgeCount bridge types, $clusterTypeCount cluster types, $testCount tests)")

    if bridges.nonEmpty then
      println(s"  Bridge types to implement:")
      bridges.foreach: bt =>
        val myBridgeDeps = bridgeDeps(bt).toList.sorted.map(short)
        val depStr = if myBridgeDeps.isEmpty then "(no bridge deps)" else s"depends on: ${myBridgeDeps.mkString(", ")}"
        println(s"    ${short(bt)}  — $depStr")

    if waveClusters.nonEmpty then
      println(s"  Clusters unblocked at this wave:")
      for c <- waveClusters do
        val size = c.types.size + c.tests.size
        val testStr = if c.tests.nonEmpty then s", tests: ${c.tests.toList.sorted.mkString(", ")}" else ""
        println(s"    Cluster ${c.idx} ($size nodes: ${c.types.size} types, ${c.tests.size} tests)")
        if c.types.nonEmpty then
          c.types.toList.sorted.take(10).foreach(t => println(s"      ${short(t)}"))
          if c.types.size > 10 then println(s"      ... and ${c.types.size - 10} more types")
        if c.tests.nonEmpty then
          c.tests.toList.sorted.foreach(t => println(s"      TEST: $t"))
    println()

println("=" * 80)
println(s"Total: $totalBridgeTypes bridge types + $totalClusterTypes cluster types + $totalTests tests")
println(s"Waves: ${maxLayer + 1} (0 to $maxLayer)")
println("=" * 80)

// Write structured output
val planJson = ujson.Arr.from((0 to maxLayer).map: w =>
  val bridges = bridgeLayers.find(_._1 == w).map(_._2).getOrElse(Vector.empty)
  val waveClusters = clustersByWave.getOrElse(w, Vector.empty)
    .filter(c => c.types.size + c.tests.size > 0)
    .sortBy(c => -(c.types.size + c.tests.size))

  ujson.Obj(
    "wave" -> w,
    "bridgeTypes" -> ujson.Arr.from(bridges.map: bt =>
      ujson.Obj(
        "type" -> bt,
        "short" -> short(bt),
        "bridgeDeps" -> ujson.Arr.from(bridgeDeps(bt).toSeq.sorted)
      )
    ),
    "clusters" -> ujson.Arr.from(waveClusters.map: c =>
      ujson.Obj(
        "clusterIdx" -> c.idx,
        "types" -> ujson.Arr.from(c.types.toSeq.sorted),
        "tests" -> ujson.Arr.from(c.tests.toSeq.sorted),
        "bridgeDeps" -> ujson.Arr.from(c.bridgeDeps.toSeq.sorted)
      )
    )
  )
)
os.write.over(root / "migration-plan.json", ujson.write(planJson, indent = 2))
println(s"\nStructured output written to migration-plan.json")
