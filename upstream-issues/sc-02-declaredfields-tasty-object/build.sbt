// Title: Symbol.declaredFields is empty for a Scala `object` loaded from TASTy (another project), while
// Status (2026-12-20): not filed; still reproduces on Scala 3.10.1 (latest stable).
//        `declarations` lists its `final val`s
// Upstream: Scala 3 compiler 3.10.1 (also checked with 3.3.4), quotes reflection API, JVM
// Expected: requiredModule("lib.Consts").moduleClass.declaredFields contains A and B (as `declarations` does,
//           and as for the same object compiled from source in the current run).
// Actual: declaredFields is [] for lib.Consts. Calling `declarations` first makes declaredFields return [A,B]
//         (lib.Consts2), so declaredFields apparently reads the class's decls without completing them.
// Run: ./repro.sh (runs app/run with Scala 3.10.1 and 3.3.4)
ThisBuild / scalaVersion := "3.10.1"
lazy val lib = project
lazy val app = project.dependsOn(lib)
