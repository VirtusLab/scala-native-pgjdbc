/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package pgjdbcdev
package compare

import java.io.File

/** Compare original pgjdbc Java source files with reimplemented Scala files. */
object CompareCmd {

  def run(args: List[String]): Unit = {
    args match {
      case Nil | "--help" :: _ =>
        printUsage()
      case "file" :: rest => file(Cli.parse(rest))
      case "package" :: rest => packageCmd(Cli.parse(rest))
      case "find" :: rest => find(Cli.parse(rest))
      case "status" :: rest => status(Cli.parse(rest))
      case "next-batch" :: rest => nextBatch(Cli.parse(rest))
      case other :: _ =>
        Term.err(s"Unknown compare command: $other")
        sys.exit(1)
    }
  }

  private def file(args: Cli.Args): Unit = {
    val path = args.requirePositional(0, "path")
    // path is relative to org/postgresql, e.g. "util/PSQLState.java"
    val javaPath = s"${Paths.pgjdbcMainSrc}/$path"
    val scalaPath = {
      val base = path.stripSuffix(".java")
      s"${Paths.implSrc}/$base.scala"
    }
    println(s"  Original Java: $javaPath")
    println(s"  Scala impl:    $scalaPath")
    println(s"  Java exists:   ${new File(javaPath).exists()}")
    println(s"  Scala exists:  ${new File(scalaPath).exists()}")
  }

  private def packageCmd(args: Cli.Args): Unit = {
    val pkg = args.requirePositional(0, "package")
    val pkgPath = pkg.replace(".", "/")

    // Show original Java files
    val javaDir = new File(s"${Paths.pgjdbcMainSrc}/$pkgPath")
    if (javaDir.exists() && javaDir.isDirectory) {
      val files = javaDir.listFiles().filter(_.getName.endsWith(".java")).sortBy(_.getName)
      println(s"Original package: org.postgresql.$pkg")
      println(s"Directory: ${javaDir.getAbsolutePath.stripPrefix(Paths.projectRoot + "/")}")
      files.foreach(f => println(s"  ${f.getName}"))
      println(s"  Total: ${files.length} Java files")
    } else {
      Term.err(s"Package not found: org.postgresql.$pkg")
    }

    // Show reimplemented Scala files
    val scalaDir = new File(s"${Paths.implSrc}/$pkgPath")
    if (scalaDir.exists() && scalaDir.isDirectory) {
      val files = scalaDir.listFiles().filter(_.getName.endsWith(".scala")).sortBy(_.getName)
      println(s"\nReimplemented: ${files.length} Scala files")
      files.foreach(f => println(s"  ${f.getName}"))
    } else {
      println(s"\nNo Scala reimplementation directory yet")
    }
  }

  private def find(args: Cli.Args): Unit = {
    val pattern = args.requirePositional(0, "pattern")
    val result = Proc.run("sh", List("-c",
      s"""find '${Paths.pgjdbcMainSrc}' -name '*$pattern*' -type f | sort"""))
    if (result.ok && result.stdout.trim.nonEmpty) {
      println("=== pgjdbc Java sources ===")
      result.stdout.split("\n").foreach { line =>
        println(s"  ${line.stripPrefix(Paths.pgjdbcMainSrc + "/")}")
      }
    }

    val result2 = Proc.run("sh", List("-c",
      s"""find '${Paths.implSrc}' -name '*$pattern*' -type f | sort"""))
    if (result2.ok && result2.stdout.trim.nonEmpty) {
      println("\n=== Scala reimplementations ===")
      result2.stdout.split("\n").foreach { line =>
        println(s"  ${line.stripPrefix(Paths.implSrc + "/")}")
      }
    }
  }

  private def status(args: Cli.Args): Unit = {
    val table = {
      val path = Paths.migrationTsv
      if (new File(path).exists()) Tsv.read(path)
      else { println("Migration database is empty. Run: pgjdbc-dev db migration sync"); return }
    }

    var filtered = table
    args.flag("package").foreach(p => filtered = filtered.filter(_.getOrElse("source_path", "").contains(s"/$p/")))

    val byStatus = filtered.stats("status").toList.sortBy(-_._2)
    val total = filtered.size
    val done = filtered.rows.count(r => {
      val s = r.getOrElse("status", "")
      s != "not_started" && s != "skipped"
    })
    val skipped = filtered.rows.count(_.getOrElse("status", "") == "skipped")
    val active = total - skipped

    println("=== Porting Status ===")
    byStatus.foreach { case (s, c) => println(f"  $s%-20s $c%d") }
    println(f"  ${"Total"}%-20s $total%d")
    if (active > 0) {
      println(f"\n  Progress: $done%d / $active%d (${done * 100 / active}%%)")
    }
  }

  private def nextBatch(args: Cli.Args): Unit = {
    val n = args.flagOrDefault("n", "10").toInt
    val pkg = args.flag("package")

    val table = {
      val path = Paths.migrationTsv
      if (new File(path).exists()) Tsv.read(path)
      else { println("Migration database is empty. Run: pgjdbc-dev db migration sync"); return }
    }

    var candidates = table.filter(_.getOrElse("status", "") == "not_started")
    pkg.foreach(p => candidates = candidates.filter(_.getOrElse("source_path", "").contains(s"/$p/")))

    val batch = candidates.rows.take(n)
    if (batch.isEmpty) {
      println("No files remaining with status 'not_started'")
    } else {
      println(s"Next ${batch.size} files to port:")
      batch.foreach { row =>
        val p = row.getOrElse("source_path", "?")
        println(s"  $p")
      }
    }
  }

  private def printUsage(): Unit = {
    println("""Usage: pgjdbc-dev compare <command>
              |
              |Commands:
              |  file <path>                    Show original/reimpl file paths
              |  package <pkg>                  List files in a pgjdbc package
              |  find <pattern>                 Find files in pgjdbc and reimpl
              |  status [--package P]           Porting status from migration db
              |  next-batch [-n N] [--package P] Suggest next files to port""".stripMargin)
  }
}
