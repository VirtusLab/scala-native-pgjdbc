// Title: nativeLink succeeds although an instance method does not exist; the call throws UndefinedBehaviorError
// Status (2026-12-20): FIXED in Scala Native 0.5.13 by #5371 (scala-native#5324); the text below describes 0.5.12.
// Upstream: Scala Native 0.5.12 (linker / tools)
// Expected: like for a missing static method or class, nativeLink fails with "Unknown method ...".
// Actual: Runtime.maxMemory() and ClassLoader.getResources(String) are not in javalib, yet the program
//   links with only a warning ("can't call D9maxMemoryjEO on @"T18java.lang.Runtime$"", added for #3298)
//   and the call throws scala.scalanative.runtime.UndefinedBehaviorError at run time.
//   Compare: Runtime.availableProcessors() exists and works; ClassLoader.getSystemResources (static) fails to link.
// Run: ./repro.sh   (or: scala-cli run repro.scala / scala-cli run --platform jvm repro.scala)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

def call(label: String)(f: => Any): Unit =
  try println(s"OK: $label = $f")
  catch case t: Error => println(s"BUG: $label threw $t")

@main def run(): Unit =
  call("Runtime.availableProcessors()")(Runtime.getRuntime().availableProcessors() > 0)
  call("Runtime.maxMemory()")(Runtime.getRuntime().maxMemory() > 0)
  call("ClassLoader.getResources(\"x\")")(ClassLoader.getSystemClassLoader().getResources("x").hasMoreElements())
