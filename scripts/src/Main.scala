/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

//> using scala 3.3.9
//> using platform scala-native
//> using options -deprecation -feature
//> using dep io.github.cquiroz::scala-java-time::2.6.0

package pgjdbcdev

object Main {

  private val version = "0.1.0"

  def main(args: Array[String]): Unit = {
    args.toList match {
      case Nil | "--help" :: _ | "-h" :: _ =>
        printUsage()
      case "--version" :: _ =>
        println(s"pgjdbc-dev $version")
      case "hook" :: rest =>
        hook.HookCmd.run(rest)
      case "db" :: rest =>
        db.DbCmd.run(rest)
      case "git" :: rest =>
        git.GitCmd.run(rest)
      case "build" :: rest =>
        build.BuildCmd.run(rest)
      case "quality" :: rest =>
        quality.QualityCmd.run(rest)
      case "test" :: rest =>
        testing.TestCmd.run(rest)
      case "compare" :: rest =>
        compare.CompareCmd.run(rest)
      case "proc" :: rest =>
        proc.ProcCmd.run(rest)
      case unknown :: _ =>
        Term.err(s"Unknown command: $unknown")
        printUsage()
        sys.exit(1)
    }
  }

  private def printUsage(): Unit = {
    println(s"""pgjdbc-dev $version — pgjdbc Scala Native reimplementation toolkit
               |
               |Usage: pgjdbc-dev <command> [args...]
               |
               |Commands:
               |  hook       PreToolUse validator (reads JSON from stdin)
               |  db         Database queries (migration, issues, audit)
               |  git        Git and GitHub operations
               |  build      Build commands (compile, fmt, reload)
               |  quality    Quality scans (grep, count)
               |  test       Test orchestration (unit, verify)
               |  compare    Original/reimpl file comparison
               |  proc       Process listing and killing (project-scoped)
               |
               |Options:
               |  --help     Show this help
               |  --version  Show version""".stripMargin)
  }
}
