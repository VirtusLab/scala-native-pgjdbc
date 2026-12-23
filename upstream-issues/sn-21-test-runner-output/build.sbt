// Title: Scala Native test output (stdout/stderr of the test binary) never reaches the sbt thin client (sbtn)
// Status (2026-12-20): FIXED in Scala Native 0.5.13 by #5042 (scala-native#5343); the text below describes 0.5.12.
// Upstream: Scala Native 0.5.12 test-runner (ProcessRunner starts the test binary with ProcessBuilder.inheritIO())
// Expected: as for JVM tests, lines printed by tests appear in the sbtn / BSP client output.
// Actual: the native test binary inherits the sbt *server's* stdout/stderr, so `sbtn nat/test` shows
//         the munit results but not the printed lines; `sbtn jvm/test` (same test source) shows them.
// Run: ./repro.sh
ThisBuild / scalaVersion := "3.10.1"

val common = Seq(
  Test / unmanagedSourceDirectories += (ThisBuild / baseDirectory).value / "shared/src/test/scala",
  libraryDependencies += "org.scalameta" %%% "munit" % "1.3.7" % Test
)
lazy val jvm = project.settings(common)
lazy val nat = project.enablePlugins(ScalaNativePlugin).settings(common)
