ThisBuild / scalaVersion := "3.3.9"
// ThisBuild / versionScheme := Some("early-semver")

ThisBuild / organization := "org.virtuslab"
ThisBuild / homepage := Some(url("https://github.com/VirtusLab/scala-native-pgjdbc"))
ThisBuild / licenses := List(
  "Apache-2.0" -> url("http://www.apache.org/licenses/LICENSE-2.0")
)
ThisBuild / developers := List(
  Developer(
    "lbialy",
    "Łukasz Biały",
    "lbialy@virtuslab.com",
    url("https://github.com/lbialy")
  )
)

lazy val `scala-native-jdbc` = project
  .in(file("scala-native-jdbc"))
  .settings(
    name := "scala-native-jdbc",
    libraryDependencies ++= Seq(
      "io.github.cquiroz" %%% "scala-java-time" % "2.6.0",
      "io.github.cquiroz" %%% "scala-java-locales" % "1.5.4"
    ),
    Compile / packageBin / mappings ~= {
      _.filter { case (_, path) =>
        !path.endsWith(".class") || !path.endsWith(".tasty")
      }
    },
    licenseMappings
  )
  .enablePlugins(ScalaNativePlugin)

lazy val `scala-native-libpq` = project
  .in(file("scala-native-libpq"))
  .enablePlugins(ScalaNativePlugin, VcpkgNativePlugin)
  .settings(
    name := "scala-native-libpq",
    // legacy bindings, used only by the benchmark's raw-libpq baseline: never published
    noPublishSettings,
    vcpkgDependencies := VcpkgDependencies("libpq"),
    libraryDependencies ++= Seq(
      "org.scalameta" %%% "munit" % "1.0.0" % Test
    ),
    testFrameworks += new TestFramework("munit.Framework")
  )

// Library search path for OpenSSL libcrypto and libssl (needed by every Native binary that
// links scala-native-jdbc-postgres). Try pkg-config, then Homebrew's openssl@3;
// if neither is available rely on the linker's default path (Linux distros).
lazy val opensslLinkingOptions: Seq[String] = {
  import scala.sys.process._
  def run(cmd: String*): Option[String] =
    scala.util
      .Try(cmd.!!(ProcessLogger(_ => ())))
      .toOption
      .map(_.trim)
      .filter(_.nonEmpty)
  run("pkg-config", "--libs-only-L", "libcrypto")
    .map(_.split("\\s+").toSeq)
    .orElse(
      run("brew", "--prefix", "openssl@3")
        .map(prefix => file(prefix) / "lib")
        .filter(_.isDirectory)
        .map(lib => Seq(s"-L$lib"))
    )
    .getOrElse(Nil)
}

lazy val `scala-native-jdbc-postgres` = project
  .in(file("scala-native-jdbc-postgres"))
  .enablePlugins(ScalaNativePlugin)
  .settings(
    // published as org.virtuslab::scala-native-pgjdbc (the sbt project keeps its id)
    name := "scala-native-pgjdbc",
    libraryDependencies ++= Seq(
      // IANA time-zone rules for java.time (ZoneId.of("Europe/Warsaw") etc.);
      // must match the scala-java-time version used by scala-native-jdbc
      "io.github.cquiroz" %%% "scala-java-time-tzdb" % "2.6.0",
      "org.scalameta" %%% "munit" % "1.0.0" % Test
    ),
    testFrameworks += new TestFramework("munit.Framework"),
    licenseMappings,
    // java.security/javax.crypto/javax.net.ssl shims bind OpenSSL libcrypto and libssl (@link("crypto"), @link("ssl"))
    nativeConfig ~= { c =>
      c.withLinkingOptions(c.linkingOptions ++ opensslLinkingOptions)
    }
  )
  // no libpq: the driver ports pgjdbc's own wire protocol (only the benchmark baseline uses libpq)
  .dependsOn(`scala-native-jdbc`)

lazy val `scala-native-jdbc-postgres-tests` = crossProject(
  JVMPlatform,
  NativePlatform
)
  .crossType(CrossType.Pure)
  .in(file("scala-native-jdbc-postgres-tests"))
  .settings(
    name := "scala-native-jdbc-postgres-tests",
    noPublishSettings,
    libraryDependencies ++= Seq(
      "org.scalameta" %%% "munit" % "1.0.0" % Test
    )
  )
  .nativeSettings(
    // pgjdbc's suites share one database (fixed table and schema names, SchemaTests creates a
    // schema named after the user, which captures every unqualified CREATE TABLE while it exists),
    // so suites must run one at a time, as they do in the single forked JVM.
    Test / parallelExecution := false,
    // The test server runs with ssl=on (docker-compose.yml, docs/SSL.md), so the SSL suites run
    // (pgjdbc gates them on the same variable / its enable_ssl_tests property).
    Test / envVars ++= Map("PG_SSL_TESTS_ENABLED" -> sys.env.getOrElse("PG_SSL_TESTS_ENABLED", "true")),
    // Slice gating: only the suites listed in native-enabled-suites.txt are compiled for Native
    // (the binary links every compiled suite, so unported slices would block linking).
    Test / unmanagedSources / excludeFilter := {
      val listFile = (LocalRootProject / baseDirectory).value / "scala-native-jdbc-postgres-tests" / "native-enabled-suites.txt"
      val enabled = IO.readLines(listFile).map(_.trim).filter(l => l.nonEmpty && !l.startsWith("#")).toSet
      (Test / unmanagedSources / excludeFilter).value ||
        new SimpleFileFilter(f => f.getName.endsWith("Tests.scala") && !enabled(f.getName.stripSuffix(".scala")))
    },
    nativeConfig ~= { c =>
      c.withServiceProviders(
        Map(
          "java.sql.Driver" -> Seq(
            "org.postgresql.Driver"
          )
        )
      ).withLinkingOptions(c.linkingOptions ++ opensslLinkingOptions)
        // Scala Native: Class.getResourceAsStream only sees resources embedded at link time
        // (BlobTests reads /test-file.xml from src/test/resources, as pgjdbc's BlobTest does).
        .withEmbedResources(true)
    }
  )
  .nativeConfigure(
    _.dependsOn(`scala-native-jdbc-postgres`)
  )
  .jvmSettings(
    Test / fork := true,
    libraryDependencies ++= Seq(
      "org.postgresql" % "postgresql" % "42.7.10"
    )
  )

// JVM-vs-Native benchmarks on scala-benchmark (JMH API, vendor/scala-benchmark, published locally): the same
// benchmarks run pgjdbc on the JVM and our driver on Native, plus a raw-libpq baseline on Native. Plan and
// method: docs/BENCHMARK.md; run with scala-native-jdbc-postgres-bench/scripts/bench.sh (outside sbt: the
// harness forks fresh processes, and measurements must not share a JVM with sbt).
lazy val `scala-native-jdbc-postgres-bench` = crossProject(
  JVMPlatform,
  NativePlatform
)
  .crossType(CrossType.Full)
  .in(file("scala-native-jdbc-postgres-bench"))
  .settings(
    name := "scala-native-jdbc-postgres-bench",
    noPublishSettings,
    Compile / mainClass := Some("bench.Main"),
    libraryDependencies += "io.github.wojciechmazur" %%% "scala-benchmark" % "0.1.0-SNAPSHOT"
  )
  .nativeSettings(
    // release-full: measure fully optimised code (the harness warns on debug builds); multithreading: the
    // harness stops each iteration from a timer thread
    nativeConfig ~= { c =>
      c.withMode(scala.scalanative.build.Mode.releaseFull)
        .withMultithreading(true)
        .withLinkingOptions(c.linkingOptions ++ opensslLinkingOptions)
    }
  )
  .nativeConfigure(
    // scala-native-libpq: only for the raw-libpq baseline (bench/Platform.scala)
    _.dependsOn(`scala-native-jdbc-postgres`, `scala-native-libpq`)
  )
  .jvmSettings(
    libraryDependencies ++= Seq(
      "org.postgresql" % "postgresql" % "42.7.10"
    )
  )

lazy val root = project
  .in(file("."))
  .settings(
    name := "root",
    noPublishSettings
  )
  .aggregate(
    `scala-native-jdbc`,
    `scala-native-libpq`,
    `scala-native-jdbc-postgres`,
    `scala-native-jdbc-postgres-tests`.jvm,
    `scala-native-jdbc-postgres-tests`.native
  )

lazy val noPublishSettings = Seq(
  publish / skip := true
)

// The license and the notices of the code this project derives from (NOTICE), in META-INF of every
// published jar and sources jar (Apache-2.0 section 4; the BSD-2-Clause licenses of pgjdbc and OnGres).
lazy val licenseFiles = Seq("LICENSE", "NOTICE", "LICENSE-pgjdbc", "LICENSE-ongres")
lazy val licenseMappings: Seq[Setting[_]] =
  Seq(Compile / packageBin, Compile / packageSrc).map { task =>
    task / mappings ++= licenseFiles.map(f => ((LocalRootProject / baseDirectory).value / f) -> s"META-INF/$f")
  }

// Runtime coverage of real pgjdbc per test suite, used to choose porting slices (PLAN.md §2.2).
// Not part of the build: runs ALL ported suites with `.ignore` markers removed (except tests
// pgjdbc @Disabled) on the JVM against pgjdbc 42.7.10, each suite in its own JVM with the JaCoCo agent
// writing target/coverage/<Suite>.exec. Analyse with `scala-cli run coverage.sc`.
//   sbtn scala-native-jdbc-postgres-coverage/test
val jacocoVersion = "0.8.13"
lazy val JacocoAgent = config("jacocoAgent").hide

lazy val `scala-native-jdbc-postgres-coverage` = project
  .in(file("scala-native-jdbc-postgres-coverage"))
  .settings(
    name := "scala-native-jdbc-postgres-coverage",
    noPublishSettings,
    ivyConfigurations += JacocoAgent,
    libraryDependencies ++= Seq(
      "org.scalameta" %% "munit" % "1.0.0" % Test,
      "org.postgresql" % "postgresql" % "42.7.10",
      ("org.jacoco" % "org.jacoco.agent" % jacocoVersion % JacocoAgent).classifier("runtime")
    ),
    Test / sourceGenerators += Def.task {
      val srcRoot = (LocalRootProject / baseDirectory).value /
        "scala-native-jdbc-postgres-tests" / "src" / "test" / "scala"
      val outRoot = (Test / sourceManaged).value / "coverage"
      IO.delete(outRoot)
      // Tests pgjdbc itself disables (@Disabled on the method, or on the whole class) keep `.ignore`:
      // some deadlock by design (MiscTests xtestLocking) or take very long.
      val vendorTests = (LocalRootProject / baseDirectory).value / "vendor" / "pgjdbc" / "pgjdbc" / "src" / "test" / "java"
      val DisabledMethod = """(?s)@Disabled\b[^{;]*?void\s+(\w+)\s*\(""".r
      val DisabledClass = """(?s)@Disabled\b[^{;]*?\bclass\s+(\w+)""".r
      val javaSources = (vendorTests ** "*.java").get.map(f => f.base -> IO.read(f))
      // Scala suite name = Java class name + "s" (MiscTest -> MiscTests)
      val disabledMethods: Map[String, Set[String]] = javaSources
        .map { case (cls, text) => (cls + "s") -> DisabledMethod.findAllMatchIn(text).map(_.group(1)).toSet }
        .filter(_._2.nonEmpty).toMap
      val disabledSuites = javaSources.flatMap { case (_, text) => DisabledClass.findAllMatchIn(text).map(_.group(1) + "s") }.toSet
      val all = (srcRoot ** "*.scala").get
        .filterNot(f => f.getPath.contains("/target/") || f.getPath.contains("/project/"))
      all.map { src =>
        val rel = IO.relativize(srcRoot, src).get
        val out = outRoot / rel
        val keepNames = disabledMethods.getOrElse(src.base, Set.empty)
        val lines = IO.readLines(src)
        val text =
          if (disabledSuites(src.base)) lines.mkString("\n")
          else
            lines.indices.map { i =>
              val l = lines(i)
              val context = (if (i > 0) lines(i - 1) else "") + l
              val keep = keepNames.exists(n => context.contains("\"" + n))
              if (keep) l else l.replaceAll("""\.ignore\b""", "")
            }.mkString("\n")
        IO.write(out, text)
        out
      }
    }.taskValue,
    Test / unmanagedResourceDirectories +=
      (LocalRootProject / baseDirectory).value / "scala-native-jdbc-postgres-tests" / "src" / "test" / "resources",
    Test / fork := true,
    Test / testGrouping := {
      val agent = update.value
        .select(configurationFilter(JacocoAgent.name))
        .find(_.getName.contains("org.jacoco.agent"))
        .getOrElse(sys.error("jacoco agent jar not found"))
      val outDir = target.value / "coverage"
      IO.createDirectory(outDir)
      val base = (Test / forkOptions).value
      (Test / definedTests).value.map { t =>
        val suite = t.name.split('.').last
        val agentOpt =
          s"-javaagent:${agent.getAbsolutePath}=destfile=${outDir / s"$suite.exec"},append=false,includes=org.postgresql.*"
        Tests.Group(
          suite,
          Seq(t),
          Tests.SubProcess(base.withRunJVMOptions(base.runJVMOptions :+ agentOpt))
        )
      }
    }
  )
