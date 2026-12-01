/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package pgjdbcdev
package db

import java.io.File
import java.time.LocalDate

/** Migration status database operations.
  * Tracks porting progress for each pgjdbc Java source file. */
object MigrationDb {

  private val headers = List(
    "source_path", "scala_path", "status", "package",
    "last_updated", "notes", "wave"
  )

  def run(args: List[String]): Unit = {
    args match {
      case Nil | "--help" :: _ =>
        println("""Usage: pgjdbc-dev db migration <command>
                  |
                  |Commands:
                  |  list [--status S] [--package P] [--wave W] [--limit N] [--offset N]
                  |  get <source_path>
                  |  set <source_path> --status S [--notes TEXT] [--wave W]
                  |  sync       Scan pgjdbc source tree and populate entries
                  |  stats      Summary counts
                  |
                  |Statuses: not_started, in_progress, done, skipped""".stripMargin)
      case "list" :: rest => list(Cli.parse(rest))
      case "get" :: rest => get(Cli.parse(rest))
      case "set" :: rest => set(Cli.parse(rest))
      case "sync" :: rest => sync(Cli.parse(rest))
      case "stats" :: _ => stats()
      case other :: _ =>
        Term.err(s"Unknown migration command: $other")
        sys.exit(1)
    }
  }

  def list(args: Cli.Args): Unit = {
    var table = load()
    args.flag("status").foreach(s => table = table.filter(_.getOrElse("status", "") == s))
    args.flag("package").foreach(p => table = table.filter(_.getOrElse("package", "").contains(p)))
    args.flag("wave").foreach(w => table = table.filter(_.getOrElse("wave", "") == w))
    table = table.paginate(
      args.flag("limit").map(_.toInt),
      args.flag("offset").map(_.toInt)
    )
    printTable(table)
  }

  def get(args: Cli.Args): Unit = {
    val path = args.requirePositional(0, "source_path")
    val table = load()
    table.find(r => r.getOrElse("source_path", "").contains(path)) match {
      case Some(row) =>
        headers.foreach(h => println(s"  $h: ${row.getOrElse(h, "")}"))
      case None =>
        Term.err(s"Not found: $path")
        sys.exit(1)
    }
  }

  def set(args: Cli.Args): Unit = {
    val path = args.requirePositional(0, "source_path")
    val updates = scala.collection.mutable.Map.empty[String, String]
    // Support both flag syntax (--status done) and positional (done "notes")
    args.flag("status").orElse(args.positional.lift(1)).foreach(s => updates("status") = s)
    args.flag("notes").orElse(args.positional.lift(2)).foreach(n => updates("notes") = n)
    args.flag("wave").foreach(w => updates("wave") = w)
    updates("last_updated") = LocalDate.now().toString

    var table = load()
    val found = table.rows.exists(_.getOrElse("source_path", "") == path)
    if (!found) {
      Term.err(s"Not found: $path")
      sys.exit(1)
    }
    table = table.updateRow(
      _.getOrElse("source_path", "") == path,
      updates.toMap
    )
    save(table)
    Term.ok(s"Updated: $path")
  }

  /** Scan pgjdbc source tree and populate the migration database. */
  def sync(args: Cli.Args): Unit = {
    val allRows = scala.collection.mutable.ListBuffer.empty[Map[String, String]]
    val today = LocalDate.now().toString

    val srcDir = new File(Paths.pgjdbcMainSrc)
    if (srcDir.exists() && srcDir.isDirectory) {
      val files = findSourceFiles(srcDir)
      val rows = files.map { file =>
        val relativePath = file.getAbsolutePath.stripPrefix(srcDir.getAbsolutePath + "/")
        val pkg = relativePath.split("/").dropRight(1).mkString(".")
        Map(
          "source_path" -> relativePath,
          "scala_path" -> "",
          "status" -> "not_started",
          "package" -> pkg,
          "last_updated" -> today,
          "notes" -> "",
          "wave" -> ""
        )
      }
      allRows ++= rows
      Term.info(s"Found ${rows.size} Java files in pgjdbc")
    } else {
      Term.err(s"pgjdbc source directory not found: ${Paths.pgjdbcMainSrc}")
      Term.err("Ensure vendor/pgjdbc submodule is initialized: git submodule update --init")
      sys.exit(1)
    }

    // Merge with existing data (preserve status for known files)
    val existing = load()
    val existingByKey = existing.rows.groupBy(r =>
      r.getOrElse("source_path", "")
    ).map { case (k, vs) => k -> vs.head }

    val merged = allRows.toList.map { row =>
      val key = row("source_path")
      existingByKey.get(key) match {
        case Some(existing) =>
          row ++ Map(
            "status" -> existing.getOrElse("status", "not_started"),
            "scala_path" -> existing.getOrElse("scala_path", ""),
            "notes" -> existing.getOrElse("notes", ""),
            "wave" -> existing.getOrElse("wave", "")
          )
        case None => row
      }
    }

    val table = Tsv.Table(headers, merged, List("# pgjdbc Migration Database"))
    save(table)
    Term.ok(s"Synced ${merged.size} total entries")
  }

  def stats(): Unit = {
    val table = load()
    println("=== Migration Status ===")
    val byStatus = table.stats("status").toList.sortBy(-_._2)
    byStatus.foreach { case (status, count) =>
      println(f"  $status%-20s $count%d")
    }
    println(f"  ${"Total"}%-20s ${table.size}%d")
    println()
    println("=== By Package ===")
    val byPkg = table.stats("package").toList.sortBy(_._1)
    byPkg.foreach { case (pkg, count) =>
      val label = if (pkg.isEmpty) "(root)" else pkg
      println(f"  $label%-30s $count%d")
    }
    println()
    println("=== By Wave ===")
    val byWave = table.stats("wave").toList.sortBy(_._1)
    byWave.foreach { case (wave, count) =>
      val label = if (wave.isEmpty) "(unassigned)" else wave
      println(f"  $label%-20s $count%d")
    }
  }

  private def findSourceFiles(dir: File): List[File] = {
    val files = scala.collection.mutable.ListBuffer.empty[File]
    def walk(d: File): Unit = {
      if (d.isDirectory) {
        val children = d.listFiles()
        if (children != null) children.foreach(walk)
      } else if (d.getName.endsWith(".java")) {
        val path = d.getAbsolutePath
        if (!path.contains("/test/") && !path.contains("/build/") &&
            !path.contains("/target/") && !path.contains("/.")) {
          files += d
        }
      }
    }
    walk(dir)
    files.toList.sortBy(_.getAbsolutePath)
  }

  private def load(): Tsv.Table = {
    val path = Paths.migrationTsv
    if (new File(path).exists()) Tsv.read(path)
    else Tsv.Table(headers, Nil, List("# pgjdbc Migration Database"))
  }

  private def save(table: Tsv.Table): Unit = {
    Tsv.write(Paths.migrationTsv, table)
  }

  private def printTable(table: Tsv.Table): Unit = {
    if (table.rows.isEmpty) { println("(no results)"); return }
    val display = List("source_path", "status", "package", "wave", "notes")
    println(Term.table(display, table.rows.map(r => display.map(h => r.getOrElse(h, "")))))
  }
}
