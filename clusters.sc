//> using scala 3.6.4
//> using dep com.lihaoyi::os-lib:0.11.4
//> using dep com.lihaoyi::upickle:4.1.0

import scala.collection.mutable

val root = os.pwd

// Load type-tests.json (produced by type-tests.sc)
val data = ujson.read(os.read(root / "type-tests.json"))

// Build bipartite graph: type <-> ported test
val typeToTests = data("typeToPortedTests").obj.map: (typ, tests) =>
  typ -> tests.arr.map(_.str).toSet
.toMap

val testToTypes = data("portedTestToTypes").obj.map: (test, types) =>
  test -> types.arr.map(_.str).toSet
.toMap

// Load the dep graph
val depDot = os.read(root / "pgjdbc-deps.dot")
val edgePattern = """"([^"]+)" -> "([^"]+)"""".r

// Compute in-degree for all types
val inDegree = mutable.Map.empty[String, Int].withDefaultValue(0)
for m <- edgePattern.findAllMatchIn(depDot) do
  val to = s"org.postgresql.${m.group(2)}"
  inDegree(to) += 1

// Parse all edges once
val allEdges: Vector[(String, String)] = edgePattern.findAllMatchIn(depDot).map: m =>
  (s"org.postgresql.${m.group(1)}", s"org.postgresql.${m.group(2)}")
.toVector

// Union-Find for connected components
class UnionFind:
  private val parent = mutable.Map.empty[String, String]
  private val rank = mutable.Map.empty[String, Int]

  def find(x: String): String =
    if !parent.contains(x) then
      parent(x) = x
      rank(x) = 0
    if parent(x) != x then
      parent(x) = find(parent(x))
    parent(x)

  def union(a: String, b: String): Unit =
    val ra = find(a)
    val rb = find(b)
    if ra != rb then
      val rankA = rank(ra)
      val rankB = rank(rb)
      if rankA < rankB then parent(ra) = rb
      else if rankA > rankB then parent(rb) = ra
      else { parent(rb) = ra; rank(ra) = rankA + 1 }

  def components: Map[String, Set[String]] =
    parent.keys.groupBy(find).map((root, members) => root -> members.toSet)

def typeNode(t: String) = s"T:$t"
def testNode(t: String) = s"S:$t"

case class Cluster(
  types: Set[String],
  tests: Set[String]
):
  def size: Int = types.size + tests.size

def runClustering(bridgeTypes: Set[String]): Vector[Cluster] =
  // Build dep edges excluding bridges
  val typeToTypeDeps = mutable.Map.empty[String, mutable.Set[String]]
  for (from, to) <- allEdges do
    if !bridgeTypes.contains(from) && !bridgeTypes.contains(to) then
      typeToTypeDeps.getOrElseUpdate(from, mutable.Set.empty) += to
      typeToTypeDeps.getOrElseUpdate(to, mutable.Set.empty) += from

  val uf = UnionFind()

  val allTypes = typeToTests.keySet ++ testToTypes.values.flatten.toSet ++ typeToTypeDeps.keys.toSet
  val allTests = testToTypes.keySet

  allTypes.foreach(t => uf.find(typeNode(t)))
  allTests.foreach(t => uf.find(testNode(t)))

  // Union types with their tests (skip bridge types)
  for (typ, tests) <- typeToTests if !bridgeTypes.contains(typ); test <- tests do
    uf.union(typeNode(typ), testNode(test))

  // Union types with their type dependencies
  for (typ, deps) <- typeToTypeDeps; dep <- deps do
    uf.union(typeNode(typ), typeNode(dep))

  uf.components.values.map: members =>
    val types = members.collect { case s if s.startsWith("T:") => s.stripPrefix("T:") }
    val tests = members.collect { case s if s.startsWith("S:") => s.stripPrefix("S:") }
    Cluster(types, tests)
  .toVector.sortBy(_.size)

// Iterative bridge removal
// Start with obvious bridges (in-degree > 40), then keep removing the highest
// in-degree type from the largest cluster until no cluster exceeds the target size
val maxClusterSize = 50
val initialBridgeThreshold = 40
val bridgeTypes = mutable.Set.from(inDegree.filter(_._2 > initialBridgeThreshold).keySet)

println(s"Initial bridge types (in-degree > $initialBridgeThreshold):")
bridgeTypes.toList.sorted.foreach: t =>
  println(s"  ${t.stripPrefix("org.postgresql.")} (in-degree ${inDegree(t)})")
println()

var iteration = 0
var clusters = runClustering(bridgeTypes.toSet)
var largest = clusters.maxBy(_.size)

while largest.size > maxClusterSize do
  iteration += 1
  // Find the highest in-degree non-bridge type in the largest cluster
  val candidate = largest.types
    .filter(t => !bridgeTypes.contains(t) && inDegree.contains(t))
    .maxByOption(inDegree(_))

  candidate match
    case Some(typ) =>
      println(s"Iteration $iteration: largest cluster has ${largest.size} nodes, promoting ${typ.stripPrefix("org.postgresql.")} (in-degree ${inDegree(typ)}) to bridge")
      bridgeTypes += typ
      clusters = runClustering(bridgeTypes.toSet)
      largest = clusters.maxBy(_.size)
    case None =>
      // No more types with in-degree data to remove — try types referenced by tests
      // Find the type in the largest cluster that appears in the most tests
      val testCandidate = largest.types
        .filter(!bridgeTypes.contains(_))
        .maxByOption(t => typeToTests.getOrElse(t, Set.empty).size)

      testCandidate match
        case Some(typ) =>
          println(s"Iteration $iteration: largest cluster has ${largest.size} nodes, promoting ${typ.stripPrefix("org.postgresql.")} (${typeToTests.getOrElse(typ, Set.empty).size} test refs) to bridge")
          bridgeTypes += typ
          clusters = runClustering(bridgeTypes.toSet)
          largest = clusters.maxBy(_.size)
        case None =>
          println(s"Iteration $iteration: largest cluster has ${largest.size} nodes but no more candidates to remove — stopping")
          largest = Cluster(Set.empty, Set.empty) // break

println()
println(s"=== Final Bridge Types (${bridgeTypes.size} total) ===")
bridgeTypes.toList.sorted.foreach: t =>
  println(s"  ${t.stripPrefix("org.postgresql.")} (in-degree ${inDegree.getOrElse(t, 0)})")

// Write bridge types
os.write.over(root / "bridge-types.lst", bridgeTypes.toList.sorted.mkString("\n") + "\n")
println(s"Written to bridge-types.lst")
println()

println(s"=== Cluster Analysis: ${clusters.size} clusters (max size target: $maxClusterSize) ===")
println()

var clusterIdx = 0
for cluster <- clusters do
  clusterIdx += 1
  val typeCount = cluster.types.size
  val testCount = cluster.tests.size
  println(s"--- Cluster $clusterIdx (${cluster.size} nodes: $typeCount types, $testCount tests) ---")
  if cluster.types.nonEmpty then
    println("  Types:")
    cluster.types.toList.sorted.foreach: t =>
      val short = t.stripPrefix("org.postgresql.")
      println(s"    $short")
  if cluster.tests.nonEmpty then
    println("  Tests:")
    cluster.tests.toList.sorted.foreach: t =>
      println(s"    $t")
  println()

// Write structured output
val clustersJson = ujson.Arr.from(clusters.map: c =>
  ujson.Obj(
    "types" -> ujson.Arr.from(c.types.toSeq.sorted),
    "tests" -> ujson.Arr.from(c.tests.toSeq.sorted),
    "typeCount" -> c.types.size,
    "testCount" -> c.tests.size
  )
)
os.write.over(root / "clusters.json", ujson.write(clustersJson, indent = 2))
println(s"Structured output written to clusters.json")
