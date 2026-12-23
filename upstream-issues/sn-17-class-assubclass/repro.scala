// Title: java.lang.Class.asSubclass is missing in Scala Native
// Status (2026-12-20): fixed on Scala Native main by #5406 (scala-native#5341), merged after 0.5.13; still reproduces on 0.5.13.
// Upstream: Scala Native 0.5.12 (nativelib runtime/Class.scala)
// JDK: classOf[Any].asSubclass(...) exists since Java 5; String.class.asSubclass(CharSequence.class) returns the class.
// Actual: the program compiles (scalac sees the JDK) but nativeLink fails: method asSubclass not found.
// Run: ./repro.sh   (or: scala-cli run repro.scala; scala-cli run --platform jvm repro.scala)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

@main def main(): Unit =
  val c: Class[? <: CharSequence] = classOf[String].asSubclass(classOf[CharSequence])
  println(s"OK: asSubclass returned ${c.getName}")
