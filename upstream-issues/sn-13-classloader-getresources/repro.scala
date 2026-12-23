// Title: ClassLoader has only getResourceAsStream: getResource / getResources / getSystemResource(s) are missing
// Status (2026-12-20): fixed on Scala Native main by #5408 (scala-native#5339), merged after 0.5.13; still reproduces on 0.5.13.
// Upstream: Scala Native javalib 0.5.12 (Scala 3.10.1)
// JDK: ClassLoader.getResource(name): URL, getResources(name): Enumeration[URL], and the static
//   getSystemResource(s); for an absent resource they return null / an empty enumeration.
// Actual: java/lang/ClassLoader.scala defines getResourceAsStream only; nativeLink fails with
//   "Unknown method java.lang.ClassLoader.getResources" etc. (java.net.URL is missing too, see sn-16.)
// Run: ./repro.sh  (JVM: `scala-cli run --platform jvm repro.scala -- run`)
// Exactly ONE reference per `ref(...)` line: repro.sh maps linker errors back to line numbers.
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

def ref(label: String)(v: Any): Unit = println(s"OK: $label -> $v")
def cl: ClassLoader = ClassLoader.getSystemClassLoader()

@main def run(args: String*): Unit =
  if args.nonEmpty then
    ref("ClassLoader.getResources(String)")(cl.getResources("no/such/resource").hasMoreElements())
    ref("ClassLoader.getResource(String)")(cl.getResource("no/such/resource"))
    ref("ClassLoader.getSystemResources(String)")(ClassLoader.getSystemResources("no/such/resource").hasMoreElements())
    ref("ClassLoader.getSystemResource(String)")(ClassLoader.getSystemResource("no/such/resource"))
    ref("ClassLoader.getResourceAsStream(String) (exists)")(cl.getResourceAsStream("no/such/resource"))
  println("OK: linked")
