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

  private def printUsage(): Unit = {
    println("""Usage: pgjdbc-dev compare <command>
              |
              |Commands:
              |  file <path>                    Show original/reimpl file paths
              |  package <pkg>                  List files in a pgjdbc package
              |  find <pattern>                 Find files in pgjdbc and reimpl""".stripMargin)
  }
}
