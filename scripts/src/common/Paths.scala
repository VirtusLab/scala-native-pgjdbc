/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package pgjdbcdev

import java.io.File

/** Project path resolution. */
object Paths {

  /** Find the project root by walking up to find build.sbt + scala-native-jdbc/. */
  lazy val projectRoot: String = {
    var dir = new File(System.getProperty("user.dir"))
    var found: String = System.getProperty("user.dir")
    var searching = true
    while (dir != null && searching) {
      val buildSbt = new File(dir, "build.sbt")
      val marker = new File(dir, "scala-native-jdbc")
      if (buildSbt.exists() && marker.exists()) {
        found = dir.getAbsolutePath
        searching = false
      } else {
        dir = dir.getParentFile
      }
    }
    found
  }

  // Vendor pgjdbc source tree
  def pgjdbcVendor: String = s"$projectRoot/vendor/pgjdbc"
  def pgjdbcMainSrc: String = s"$pgjdbcVendor/pgjdbc/src/main/java/org/postgresql"
  def pgjdbcTestSrc: String = s"$pgjdbcVendor/pgjdbc/src/test/java/org/postgresql/test"

  // Implementation target
  def implSrc: String = s"$projectRoot/scala-native-jdbc-postgres/src/main/scala/org/postgresql"

  // Test suites
  def testSrc: String = s"$projectRoot/scala-native-jdbc-postgres-tests/src/test/scala/tests"

  // Core JDBC module
  def coreSrc: String = s"$projectRoot/scala-native-jdbc/src/main/scala"

  /** All implementation source directories. */
  def allImplSrcDirs: List[String] = List(
    s"$projectRoot/scala-native-jdbc/src/main/scala",
    s"$projectRoot/scala-native-jdbc-postgres/src/main/scala",
    s"$projectRoot/scala-native-jdbc-sqlite/src/main/scala",
    s"$projectRoot/scala-native-jdbc-duckdb/src/main/scala"
  )

  def dataDir: String = s"$projectRoot/scripts/data"
  def migrationTsv: String = s"$dataDir/migration.tsv"
  def issuesTsv: String = s"$dataDir/issues.tsv"
  def auditTsv: String = s"$dataDir/audit.tsv"
  def scriptsDir: String = s"$projectRoot/scripts"
  def docsDir: String = s"$projectRoot/docs"
}
