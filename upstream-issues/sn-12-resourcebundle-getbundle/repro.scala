// Title: ResourceBundle.getBundle is missing (all overloads are commented out)
// Status (2026-12-20): open as scala-native#5338; still reproduces on 0.5.13.
// Upstream: Scala Native javalib 0.5.12 (Scala 3.10.1)
// JDK: ResourceBundle.getBundle(baseName[, locale[, loader]]) exist; for a missing bundle they throw
//   MissingResourceException. This compiles because scalac sees the JDK.
// Actual: java/util/ResourceBundle.scala has the class, but the companion's getBundle overloads are
//   all commented out, so nativeLink fails with "Unknown static method java.util.ResourceBundle.getBundle".
//   (MissingResourceException itself exists in javalib, see exists/repro.scala.)
// Run: ./repro.sh  (JVM: `scala-cli run --platform jvm repro.scala -- run`)
// Exactly ONE reference per `ref(...)` line: repro.sh maps linker errors back to line numbers.
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
import java.util.{Locale, ResourceBundle}

def ref(label: String)(v: => Any): Unit =
  try println(s"OK: $label -> $v")
  catch case e: java.util.MissingResourceException => println(s"OK: $label -> threw $e")

@main def run(args: String*): Unit =
  if args.nonEmpty then
    ref("ResourceBundle.getBundle(String)")(ResourceBundle.getBundle("no.such.Bundle"))
    ref("ResourceBundle.getBundle(String, Locale)")(ResourceBundle.getBundle("no.such.Bundle", Locale.ROOT))
    ref("ResourceBundle.getBundle(String, Locale, ClassLoader)")(ResourceBundle.getBundle("no.such.Bundle", Locale.ROOT, ClassLoader.getSystemClassLoader()))
  println("OK: linked")
