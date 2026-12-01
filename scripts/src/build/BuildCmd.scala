/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package pgjdbcdev
package build

/** Build command dispatcher. */
object BuildCmd {

  def run(args: List[String]): Unit = {
    args match {
      case Nil | "--help" :: _ =>
        printUsage()
      case "compile" :: rest => compile(Cli.parse(rest))
      case "compile-fmt" :: _ => compileFmt()
      case "fmt" :: _ => fmt()
      case "reload" :: _ => reload()
      case "kill-sbt" :: _ => killSbt()
      case other :: _ =>
        Term.err(s"Unknown build command: $other")
        sys.exit(1)
    }
  }

  private def compile(args: Cli.Args): Unit = {
    val targets = resolveTargets(args)
    val errorsOnly = args.hasFlag("errors-only")

    for (target <- targets) {
      val cmd = s"$target/compile"
      Term.info(s"Compiling $target...")
      val exit = if (errorsOnly) {
        val result = Proc.run("sbtn", List(cmd), cwd = Some(Paths.projectRoot))
        val lines = result.stderr.split("\n").filter(_.contains("[error]"))
        lines.foreach(println)
        if (result.stdout.contains("[error]")) {
          result.stdout.split("\n").filter(_.contains("[error]")).foreach(println)
        }
        result.exitCode
      } else {
        Proc.exec("sbtn", List(cmd), cwd = Some(Paths.projectRoot))
      }
      if (exit != 0) {
        Term.err(s"Compilation failed for $target")
        sys.exit(exit)
      }
    }
    Term.ok("Compilation successful")
  }

  private def compileFmt(): Unit = {
    fmt()
    compile(Cli.Args(Map.empty, Nil))
  }

  private def fmt(): Unit = {
    Term.info("Formatting...")
    val exit = Proc.exec("sbtn", List("scalafmtAll"), cwd = Some(Paths.projectRoot))
    if (exit != 0) {
      Term.err("Format failed")
      sys.exit(exit)
    }
    Term.ok("Format complete")
  }

  private def reload(): Unit = {
    Term.info("Reloading sbt build definition...")
    val exit = Proc.exec("sbtn", List("reload"), cwd = Some(Paths.projectRoot))
    if (exit != 0) {
      Term.err("Reload failed")
      sys.exit(exit)
    }
    Term.ok("Build reloaded")
  }

  private def killSbt(): Unit = {
    Term.info("Killing sbt server...")
    val exit = Proc.exec("sbtn", List("shutdown"), cwd = Some(Paths.projectRoot))
    if (exit == 0) Term.ok("sbt server stopped")
    else Term.warn("sbt server may not have been running")
  }

  /** Resolve sbt project targets from flags. */
  private def resolveTargets(args: Cli.Args): List[String] = {
    val module = args.flag("module")
    val jvm = args.hasFlag("jvm")
    val native = args.hasFlag("native")
    val all = args.hasFlag("all")

    val modules = module match {
      case Some(m) => List(m)
      case None if all => List(
        "scala-native-jdbc",
        "scala-native-jdbc-postgres",
        "scala-native-jdbc-sqlite",
        "scala-native-jdbc-duckdb",
        "scala-native-jdbc-postgres-tests",
        "scala-native-jdbc-sqlite-tests",
        "scala-native-jdbc-duckdb-tests"
      )
      case None => List("scala-native-jdbc-postgres") // default
    }

    val testModules = Set(
      "scala-native-jdbc-postgres-tests",
      "scala-native-jdbc-sqlite-tests",
      "scala-native-jdbc-duckdb-tests"
    )

    if (all || (!jvm && !native)) {
      // Default: JVM for test modules, base for others
      modules.map { m =>
        if (testModules.contains(m)) s"${m}JVM" else m
      }
    } else {
      modules.flatMap { m =>
        val targets = scala.collection.mutable.ListBuffer.empty[String]
        if (testModules.contains(m)) {
          if (jvm) targets += s"${m}JVM"
          if (native) targets += s"${m}Native"
        } else {
          // Non-cross modules are always Native-only or base
          targets += m
        }
        targets.toList
      }
    }
  }

  private def printUsage(): Unit = {
    println("""Usage: pgjdbc-dev build <command>
              |
              |Commands:
              |  compile [--jvm] [--native] [--all] [--module M] [--errors-only]
              |  compile-fmt         Compile after formatting
              |  fmt                 Run scalafmt
              |  reload              Reload sbt build definition
              |  kill-sbt            Kill sbt server""".stripMargin)
  }
}
