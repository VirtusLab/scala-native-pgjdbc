// System.getenv(name) upper-cases the name on Unix, so lower/mixed-case variables are invisible
// Status (2026-12-20): fixed on Scala Native main by #5395 (scala-native#5328), merged after 0.5.13; still reproduces on 0.5.13.
// Upstream: Scala Native javalib 0.5.12 (java/lang/System.scala: `envVars.get(key.toUpperCase())`)
// Expected (JDK): System.getenv("repro_lower_var") == "hello" (Unix env names are case-sensitive).
// Actual (Native): null, although System.getenv().get("repro_lower_var") == "hello"
//   (the Unix map keeps the original case; only Windows should upper-case).
// Run: ./repro.sh   (it runs the program with repro_lower_var=hello and Repro_Mixed_Var=world)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

object Repro {
  def main(args: Array[String]): Unit =
    for ((name, expected) <- List("repro_lower_var" -> "hello", "Repro_Mixed_Var" -> "world")) {
      val viaName = System.getenv(name)
      val viaMap = System.getenv().get(name)
      val msg = s"""getenv("$name") = $viaName, getenv().get("$name") = $viaMap"""
      println(if (viaName == expected) s"OK: $msg" else s"BUG: $msg (expected $expected)")
    }
}
