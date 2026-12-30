// Title: Code type-checks against the JDK but links against javalib (no compile-time error for missing members)
// Status (2026-12-20): FIXED in Scala Native 0.5.13 by #5371 (scala-native#5325); the text below describes 0.5.12. The override variant is now a link error.
// Upstream: Scala Native 0.5.12 (compiler plugin / scalac classpath; javalib java.util.Date has no getYear)
// Expected: a java.* member that javalib does not define is rejected at compile time (or at least warned about).
// Actual: scalac resolves java.* from the JDK, so `new java.util.Date(0L).getYear()` (JDK-only member) compiles
//         and fails only at nativeLink ("Unknown method java.util.Date.getYear").
//         See repro-override.scala for the worse variant: once a subclass `override`s the JDK-only member,
//         linking succeeds and the same call throws UndefinedBehaviorError at run time.
// Run: ./repro.sh   (or: scala-cli run repro.scala; scala-cli run --platform jvm repro.scala)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14

@main def main(): Unit =
  println(s"OK: Date.getYear = ${new java.util.Date(0L).getYear()}") // JDK-only member
