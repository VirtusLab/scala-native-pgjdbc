// Title: Does incremental compilation recompile call sites when a macro's (non-inline) implementation changes?
// Status (2026-12-20): not reproduced, not filed.
// Upstream: Scala 3 compiler 3.10.1 (sbt API extraction, ExtractAPI) with zinc / sbt 1.13.1
// Expected: after changing the constant returned by `impl` in Macro.scala, `run` prints the new value.
// Suspected (../README.md 5.1): only Macro.scala is recompiled and Main.scala keeps the old expansion.
// Observed: NOT reproduced. zinc recompiles Macro.scala, then Main.scala in a second round, and prints the new
//           value; same with scalaVersion 3.3.4. (Also not reproduced: a macro listing T's declared methods
//           when T gains a method, with T in the same or in an upstream project.)
// Run: ./repro.sh
scalaVersion := "3.10.1"
