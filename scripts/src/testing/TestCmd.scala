/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package pgjdbcdev
package testing

/** Test orchestration commands. */
object TestCmd {

  def run(args: List[String]): Unit = {
    args match {
      case Nil | "--help" :: _ =>
        printUsage()
      case "unit" :: rest => unit(Cli.parse(rest))
      case "verify" :: _ => verify()
      case other :: _ =>
        Term.err(s"Unknown test command: $other")
        sys.exit(1)
    }
  }

  private def unit(args: Cli.Args): Unit = {
    val module = args.flagOrDefault("module", "scala-native-jdbc-postgres-tests")
    val jvm = args.hasFlag("jvm")
    val native = args.hasFlag("native")
    val all = args.hasFlag("all") || (!jvm && !native)
    val only = args.flag("only")

    val targets = scala.collection.mutable.ListBuffer.empty[String]
    if (all || jvm) targets += s"${module}JVM"
    if (all || native) targets += s"${module}Native"

    for (target <- targets) {
      val cmd = only match {
        case Some(suite) => s"""$target/testOnly tests.$suite"""
        case None => s"$target/test"
      }
      Term.info(s"Testing $target...")
      val exit = Proc.exec("sbtn", List(cmd), cwd = Some(Paths.projectRoot))
      if (exit != 0) {
        Term.err(s"Tests failed for $target")
        sys.exit(exit)
      }
    }
    Term.ok("All tests passed")
  }

  private def verify(): Unit = {
    Term.info("Verifying all test modules on all platforms...")
    val modules = List(
      "scala-native-jdbc-postgres-tests",
      "scala-native-jdbc-sqlite-tests",
      "scala-native-jdbc-duckdb-tests"
    )
    for (module <- modules) {
      for (suffix <- List("JVM", "Native")) {
        val target = s"$module$suffix"
        Term.info(s"Compiling $target...")
        val exit = Proc.exec("sbtn", List(s"$target/compile"), cwd = Some(Paths.projectRoot))
        if (exit != 0) {
          Term.err(s"Verification failed for $target")
          sys.exit(exit)
        }
      }
    }
    Term.ok("All modules compile on all platforms")
  }

  private def printUsage(): Unit = {
    println("""Usage: pgjdbc-dev test <command>
              |
              |Commands:
              |  unit [--jvm] [--native] [--all] [--module M] [--only SUITE]
              |  verify    Compile all test modules on all platforms
              |
              |Modules:
              |  scala-native-jdbc-postgres-tests (default)
              |  scala-native-jdbc-sqlite-tests
              |  scala-native-jdbc-duckdb-tests""".stripMargin)
  }
}
