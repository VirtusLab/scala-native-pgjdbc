ThisBuild / scalaVersion := "3.3.4"
// ThisBuild / versionScheme := Some("early-semver")

ThisBuild / organization := "com.github.lolgab"
ThisBuild / homepage := Some(url("https://github.com/lolgab/scala-native-jdbc"))
ThisBuild / licenses := List(
  "Apache-2.0" -> url("http://www.apache.org/licenses/LICENSE-2.0")
)
ThisBuild / developers := List(
  Developer(
    "lolgab",
    "Lorenzo Gabriele",
    "lorenzolespaul@gmail.com",
    url("https://github.com/lolgab")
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
    }
  )
  .enablePlugins(ScalaNativePlugin)

lazy val `scala-native-jdbc-sqlite` = project
  .in(file("scala-native-jdbc-sqlite"))
  .settings(
    name := "scala-native-jdbc-sqlite",
    Compile / resourceGenerators += Def.task {
      val url = "https://sqlite.org/2026/sqlite-amalgamation-3510200.zip"
      val targetDir =
        (Compile / resourceManaged).value / "scala-native" / "sqlite"
      val tempDir = IO.createTemporaryDirectory

      try {
        // Download and extract to temp directory
        val tempZip = tempDir / "sqlite.zip"
        sbt.io.Using.urlInputStream(new URL(url)) { inputStream =>
          IO.transfer(inputStream, tempZip)
        }
        IO.unzip(tempZip, tempDir)

        // Create target directory and copy only sqlite3.c
        targetDir.mkdirs()
        val sqlite3File =
          tempDir / "sqlite-amalgamation-3510200" / "sqlite3.c"
        IO.copyFile(sqlite3File, targetDir / "sqlite3.c")
        Seq(targetDir / "sqlite3.c")
      } finally {
        // Cleanup
        IO.delete(tempDir)
      }
    }.taskValue,
    nativeConfig ~= { c =>
      c.withCompileOptions(c.compileOptions ++ Seq("-DSQLITE_ENABLE_FTS5"))
    },
    Test / test := {}
  )
  .enablePlugins(ScalaNativePlugin)
  .dependsOn(`scala-native-jdbc`)

lazy val `scala-native-jdbc-duckdb` = project
  .in(file("scala-native-jdbc-duckdb"))
  .settings(
    name := "scala-native-jdbc-duckdb",
    Compile / resourceGenerators += Def.task {
      val url =
        "https://raw.githubusercontent.com/duckdb/duckdb/refs/tags/v1.2.1/src/include/duckdb.h"
      val targetDir =
        (Compile / resourceManaged).value / "scala-native" / "duckdb"
      val tempDir = IO.createTemporaryDirectory

      // Create target directory
      targetDir.mkdirs()

      // Download  to temp directory
      val tempHeader = tempDir / "duckdb.h"
      sbt.io.Using.urlInputStream(new URL(url)) { inputStream =>
        IO.transfer(inputStream, targetDir / "duckdb.h")
      }
      Seq(targetDir / "duckdb.h")
    }.taskValue,
    Test / test := {}
  )
  .enablePlugins(ScalaNativePlugin)
  .dependsOn(`scala-native-jdbc`)

lazy val `scala-native-libpq` = project
  .in(file("scala-native-libpq"))
  .enablePlugins(ScalaNativePlugin, VcpkgNativePlugin)
  .settings(
    name := "scala-native-libpq",
    vcpkgDependencies := VcpkgDependencies("libpq"),
    libraryDependencies ++= Seq(
      "org.scalameta" %%% "munit" % "1.0.0" % Test
    ),
    testFrameworks += new TestFramework("munit.Framework")
  )

lazy val `scala-native-jdbc-postgres` = project
  .in(file("scala-native-jdbc-postgres"))
  .enablePlugins(ScalaNativePlugin)
  .settings(
    name := "scala-native-jdbc-postgres",
    libraryDependencies ++= Seq(
      "org.scalameta" %%% "munit" % "1.0.0" % Test
    ),
    testFrameworks += new TestFramework("munit.Framework")
  )
  .dependsOn(`scala-native-jdbc`, `scala-native-libpq`)

lazy val `scala-native-jdbc-sqlite-tests` =
  crossProject(JVMPlatform, NativePlatform)
    .crossType(CrossType.Pure)
    .in(file("scala-native-jdbc-sqlite-tests"))
    .settings(
      name := "scala-native-jdbc-sqlite-tests",
      noPublishSettings,
      libraryDependencies ++= Seq(
        "org.scalameta" %%% "munit" % "1.0.0" % Test
      )
    )
    .nativeSettings(
      nativeConfig ~= { c =>
        c.withServiceProviders(
          Map(
            "java.sql.Driver" -> Seq(
              "com.github.lolgab.jdbc.sqlite.SQLiteDriver"
            )
          )
        )
      }
    )
    .nativeConfigure(
      _.dependsOn(`scala-native-jdbc-sqlite`)
    )
    .jvmSettings(
      Test / fork := true,
      libraryDependencies ++= Seq(
        "org.xerial" % "sqlite-jdbc" % "3.51.2.0"
      )
    )

lazy val `scala-native-jdbc-duckdb-tests` = crossProject(
  JVMPlatform,
  NativePlatform
)
  .crossType(CrossType.Pure)
  .in(file("scala-native-jdbc-duckdb-tests"))
  .settings(
    name := "scala-native-jdbc-duckdb-tests",
    noPublishSettings,
    libraryDependencies ++= Seq(
      "org.scalameta" %%% "munit" % "1.0.0" % Test
    )
  )
  .nativeSettings(
    nativeConfig ~= { c =>
      // Assumes libduckdb.dylib is in /usr/local/lib on Mac OS
      c.withLinkingOptions(c.linkingOptions ++ Seq("-rpath", "/usr/local/lib"))
        .withServiceProviders(
          Map(
            "java.sql.Driver" -> Seq(
              "com.github.lolgab.jdbc.duckdb.DuckDBDriver"
            )
          )
        )
    }
  )
  .nativeConfigure(
    _.dependsOn(`scala-native-jdbc-duckdb`)
  )
  .jvmSettings(
    Test / fork := true,
    libraryDependencies ++= Seq(
      "org.duckdb" % "duckdb_jdbc" % "1.2.1"
    )
  )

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
    nativeConfig ~= { c =>
      c.withServiceProviders(
        Map(
          "java.sql.Driver" -> Seq(
            "org.postgresql.Driver"
          )
        )
      )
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

// Same JDBC workloads on both platforms: JVM runs real pgjdbc, Native runs our driver
// (plus a raw-libpq baseline). Run with `sbtn scala-native-jdbc-postgres-benchJVM/run`
// and `sbtn scala-native-jdbc-postgres-benchNative/run`; see bench.Config for env vars.
lazy val `scala-native-jdbc-postgres-bench` = crossProject(
  JVMPlatform,
  NativePlatform
)
  .crossType(CrossType.Full)
  .in(file("scala-native-jdbc-postgres-bench"))
  .settings(
    name := "scala-native-jdbc-postgres-bench",
    noPublishSettings,
    Compile / mainClass := Some("bench.Main")
  )
  .nativeSettings(
    nativeConfig ~= {
      _.withMode(scala.scalanative.build.Mode.releaseFast)
    }
  )
  .nativeConfigure(
    _.dependsOn(`scala-native-jdbc-postgres`)
  )
  .jvmSettings(
    run / fork := true,
    run / javaOptions ++= Seq("-Xms1g", "-Xmx1g"),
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
    `scala-native-jdbc-sqlite`,
    `scala-native-jdbc-duckdb`,
    `scala-native-jdbc-postgres`,
    `scala-native-jdbc-sqlite-tests`.jvm,
    `scala-native-jdbc-sqlite-tests`.native,
    `scala-native-jdbc-duckdb-tests`.jvm,
    `scala-native-jdbc-duckdb-tests`.native,
    `scala-native-jdbc-postgres-tests`.jvm,
    `scala-native-jdbc-postgres-tests`.native
  )

lazy val noPublishSettings = Seq(
  publish / skip := true
)
