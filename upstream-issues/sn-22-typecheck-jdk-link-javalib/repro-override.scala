// Variant of repro.scala: `override def getYear()` compiles only because the JDK's Date declares getYear();
// javalib's Date does not. With this subclass present, the program links, D.getYear works, and calling
// getYear on a plain java.util.Date does not run JDK semantics: observed on 0.5.12 it either dispatches to
// D.getYear (returns 1 for a plain Date) or throws scala.scalanative.runtime.UndefinedBehaviorError.
// Run: scala-cli run repro-override.scala; scala-cli run --platform jvm repro-override.scala
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14

class D extends java.util.Date { override def getYear(): Int = 1 }

@main def main(): Unit =
  println(s"OK: D.getYear = ${D().getYear()}")
  try
    val y = new java.util.Date(0L).getYear()
    if y == 70 then println(s"OK: plain Date.getYear = $y")
    else println(s"BUG: plain Date.getYear = $y (JVM: 70)")
  catch case t: Error => println(s"BUG: plain Date.getYear threw $t (JVM: 70)")
