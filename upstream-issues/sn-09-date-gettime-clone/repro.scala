// Title: java.util.Date: after/before/compareTo/equals/hashCode ignore an overridden getTime(); clone() loses the subclass
// Status (2026-12-20): fixed on Scala Native main by #5382 (scala-native#5335), merged after 0.5.13; still reproduces on 0.5.13. The deprecated API (deprecated/) is scala-native#2424, open.
// Upstream: Scala Native javalib 0.5.12 (Scala 3.10.1)
// JDK: for a subclass, after/before/compareTo/equals/hashCode all go through getTime(), and clone()
//   (Object.clone) returns an instance of the subclass.
// Actual: java/util/Date.scala reads its public `var milliseconds` field directly, and clone() is
//   `new Date(milliseconds)`.
// Run: ./repro.sh   (runs on Native and on the JVM; also link-checks the deprecated API in deprecated/)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

// A subclass that keeps its time elsewhere (java.sql.Timestamp-style) and reports it via getTime().
class D(t: Long) extends java.util.Date(0L):
  override def getTime(): Long = t

def check(what: String, actual: Any, expected: Any): Unit =
  if actual == expected then println(s"OK: $what = $actual")
  else println(s"BUG: $what = $actual (JDK: $expected)")

@main def run(): Unit =
  val d = new D(42L)
  val one = new java.util.Date(1L)
  check("D(42).after(Date(1))", d.after(one), true)
  check("D(42).before(Date(1))", d.before(one), false)
  check("D(42).compareTo(Date(1))", d.compareTo(one), 1)
  check("D(42).equals(Date(42))", d.equals(new java.util.Date(42L)), true)
  check("D(42).hashCode", d.hashCode, 42)
  check("D(42).clone().getClass", d.clone().getClass.getName, "D")
