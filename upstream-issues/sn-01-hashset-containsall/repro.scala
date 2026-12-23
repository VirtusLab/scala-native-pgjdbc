// HashSet.containsAll / HashSet.equals / LinkedHashSet.equals throw UndefinedBehaviorError
// Status (2026-12-20): FIXED in Scala Native 0.5.13 by #5312 (scala-native#5327); the text below describes 0.5.12.
// Upstream: Scala Native javalib 0.5.12 (java/util/HashSet.scala)
// Expected (JDK): containsAll returns true; equal sets compare equal.
// Actual (Native): scala.scalanative.runtime.UndefinedBehaviorError.
//   `HashSet.containsAll` is `c.iterator().scalaOps.forall(contains)`; javalib is compiled with
//   Scala 2, which eta-expands `contains` with a `Nothing` parameter (from `Collection[_]`), and
//   Scala Native treats a call taking `Nothing` as unreachable. AbstractSet.equals calls containsAll.
//   Fix: `forall(x => contains(x))` (or a while loop like AbstractCollection.containsAll).
// Run: ./repro.sh   (or: scala-cli run repro.scala / scala-cli run --platform jvm repro.scala)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
import java.util.{Arrays, HashSet, LinkedHashSet}

object Repro {
  def check(name: String)(f: => Boolean): Unit =
    try {
      val r = f
      println(if (r) s"OK: $name == true" else s"BUG: $name == false (expected true)")
    } catch { case e: Throwable => println(s"BUG: $name threw $e") }

  def main(args: Array[String]): Unit = {
    check("new HashSet(List(x)).containsAll(List(x))")(
      new HashSet[String](Arrays.asList("x")).containsAll(Arrays.asList("x")))
    check("HashSet(x, y).equals(HashSet(y, x))")(
      new HashSet[String](Arrays.asList("x", "y")).equals(new HashSet[String](Arrays.asList("y", "x"))))
    check("LinkedHashSet(x).equals(LinkedHashSet(x))")(
      new LinkedHashSet[String](Arrays.asList("x")).equals(new LinkedHashSet[String](Arrays.asList("x"))))
  }
}
