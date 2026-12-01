/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package pgjdbcdev
package quality

/** Code quality scanning. */
object QualityCmd {

  def run(args: List[String]): Unit = {
    args match {
      case Nil | "--help" :: _ =>
        printUsage()
      case "scan" :: rest => scan(Cli.parse(rest))
      case "grep" :: rest => grepCmd(rest)
      case other :: _ =>
        Term.err(s"Unknown quality command: $other")
        sys.exit(1)
    }
  }

  private def scan(args: Cli.Args): Unit = {
    val doTodo = args.hasFlag("todo")
    val doJava = args.hasFlag("java-syntax")
    val doStub = args.hasFlag("stub")
    val doIgnored = args.hasFlag("ignored")
    val doAll = args.hasFlag("all") || (!doTodo && !doJava && !doStub && !doIgnored)

    val srcDirs = Paths.allImplSrcDirs.filter(d => new java.io.File(d).exists())
    if (srcDirs.isEmpty) {
      Term.warn("No source directories found")
      return
    }

    val summary = args.hasFlag("summary")

    if (doAll || doTodo) scanPattern("todo", """\b(TODO|FIXME|HACK|XXX)\b""", srcDirs, summary)
    if (doAll || doJava) scanPattern("java-syntax", """\b(public|static|void|boolean|implements)\b""", srcDirs, summary)
    if (doAll || doStub) scanPattern("stub", """// TODO: stub""", srcDirs, summary)
    if (doAll || doIgnored) {
      println("\n=== Scan: ignored test files ===")
      val testDir = new java.io.File(Paths.testSrc)
      if (testDir.exists()) {
        val ignored = testDir.listFiles().filter(_.getName.endsWith(".ignored")).sortBy(_.getName)
        println(s"  Ignored test files: ${ignored.length}")
        if (!summary) {
          ignored.foreach(f => println(s"  ${f.getName}"))
        }
      }
    }
  }

  private def scanPattern(name: String, pattern: String, dirs: List[String], summary: Boolean): Unit = {
    println(s"\n=== Scan: $name ===")
    var totalFiles = 0
    var totalMatches = 0

    for (dir <- dirs) {
      val result = Proc.run("sh", List("-c",
        s"""find '$dir' -name '*.scala' -exec grep -l '$pattern' {} \\;"""))
      if (result.ok && result.stdout.trim.nonEmpty) {
        val files = result.stdout.trim.split("\n")
        totalFiles += files.length
        for (file <- files) {
          val countResult = Proc.run("sh", List("-c",
            s"""grep -c '$pattern' '$file'"""))
          val count = countResult.stdout.trim.toIntOption.getOrElse(0)
          totalMatches += count
          if (!summary) {
            val relPath = file.stripPrefix(Paths.projectRoot + "/")
            println(s"  $relPath ($count)")
          }
        }
      }
    }

    println(s"  Files: $totalFiles, Matches: $totalMatches")
  }

  private def grepCmd(rest: List[String]): Unit = {
    if (rest.isEmpty) {
      Term.err("Pattern required: pgjdbc-dev quality grep <pattern>")
      sys.exit(1)
    }
    val pattern = rest.head
    val args = Cli.parse(rest.tail)
    val count = args.hasFlag("count")
    val filesOnly = args.hasFlag("files-only")

    val srcDirs = Paths.allImplSrcDirs.filter(d => new java.io.File(d).exists())
    for (dir <- srcDirs) {
      val flags = if (count) "-c" else if (filesOnly) "-l" else "-n"
      val result = Proc.run("sh", List("-c",
        s"""grep -r $flags '$pattern' '$dir' --include='*.scala'"""))
      if (result.ok && result.stdout.trim.nonEmpty) {
        result.stdout.split("\n").foreach { line =>
          println(line.stripPrefix(Paths.projectRoot + "/"))
        }
      }
    }
  }

  private def printUsage(): Unit = {
    println("""Usage: pgjdbc-dev quality <command>
              |
              |Commands:
              |  scan [--todo] [--java-syntax] [--stub] [--ignored] [--all] [--summary]
              |  grep <pattern> [--count] [--files-only]""".stripMargin)
  }
}
