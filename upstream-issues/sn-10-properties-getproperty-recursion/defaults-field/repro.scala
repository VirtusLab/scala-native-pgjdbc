// Title: Properties.defaults is a `val` in javalib, an assignable protected field in the JDK
// Upstream: Scala Native javalib 0.5.12 (Scala 3.10.1)
// JDK: `protected volatile Properties defaults`; subclasses may assign it (this compiles: scalac sees the JDK).
// Actual: javalib declares `class Properties(protected val defaults: Properties)`, so the assignment
//   fails at nativeLink (no setter for the field).
// Run: ../repro.sh (part 3)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

class P extends java.util.Properties:
  def setDefaults(d: java.util.Properties): Unit = defaults = d

@main def run(): Unit =
  val d = new java.util.Properties; d.setProperty("k", "from-defaults")
  val p = new P; p.setDefaults(d)
  println("OK: " + p.getProperty("k"))
