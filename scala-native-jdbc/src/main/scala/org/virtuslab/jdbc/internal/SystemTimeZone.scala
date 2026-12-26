/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.virtuslab.jdbc.internal

import java.io.File
import java.nio.file.{Files, Paths}
import java.time.{LocalDateTime, ZoneId, ZoneOffset}

import scala.scalanative.posix.time.{localtime_r, time, time_t, tm, tzset}
import scala.scalanative.posix.timeOps.tmOps
import scala.scalanative.unsafe.{Zone, alloc}
import scala.util.boundary
import scala.util.boundary.break

/** Scala Native: system default time zone detection, as the JDK does it.
  *
  * The JDK computes the default zone on first use of `TimeZone.getDefault` (`TimeZone.setDefaultZone` and
  * `TimeZone_md.c`). The driver does not use it: it follows `TimeZone.getDefault()`, which in users' builds is
  * scala-java-time's (`UTC` on Scala Native before 2.11.0, see upstream-issues/README.md 7.1). The JDK-accurate `TimeZone` our
  * tests link (scala-native-jdbc-test-shims) calls [[detect]] through `TimeZones.systemDefault`. Detection order:
  *   1. the `user.timezone` system property, if non-empty;
  *   2. the `TZ` environment variable, if non-empty (a leading `:` and a `posix/` prefix are ignored); if it
  *      is not a known zone ID (e.g. a POSIX rule string like `CET-1CEST`), the current libc offset as
  *      `GMT+hh:mm`;
  *   3. `/etc/timezone` (Debian style), then the `/etc/localtime` symlink target
  *      (`.../zoneinfo/<Area>/<City>`), then the zoneinfo file whose contents equal a regular-file
  *      `/etc/localtime`;
  *   4. the current libc offset as `GMT+hh:mm`;
  *   5. `UTC` (the JDK uses `GMT`).
  *
  * Zone IDs resolve through java.time, so region IDs are recognised only when scala-java-time-tzdb is linked
  * (the postgres module depends on it). Without it, detection falls back to the libc offset.
  */
// TODO: fix upstream when proven correct
object SystemTimeZone {

  private final val ZoneinfoDir = "zoneinfo/"
  private final val PosixPrefix = "posix/"
  private final val DefaultZoneinfoRoot = "/usr/share/zoneinfo"

  /** Detects the system zone ID the way the JVM does (see the object doc). */
  def detect(): String = boundary {
    val prop = System.getProperty("user.timezone")
    if (prop != null && !prop.isEmpty()) {
      resolveZoneId(prop).foreach(break(_))
    }
    val tz = System.getenv("TZ")
    if (tz != null && !tz.isEmpty()) {
      parseTz(tz).orElse(systemGmtOffsetId()).foreach(break(_))
    } else {
      platformZoneId()
        .orElse(systemGmtOffsetId())
        .foreach(break(_))
    }
    "UTC"
  }

  /** Maps a `TZ` environment value to a zone ID, or None when it names no
    * known zone (empty, POSIX rule strings, unknown names).
    */
  def parseTz(raw: String | Null): Option[String] = {
    if (raw == null || raw.isEmpty()) None
    else {
      // Ignore preceding ':'
      var tz = if (raw.charAt(0) == ':') raw.substring(1) else raw
      // Ignore "posix/" prefix
      if (tz.startsWith(PosixPrefix)) tz = tz.substring(PosixPrefix.length)
      // TZ=/usr/share/zoneinfo/Area/City (accepted by glibc)
      if (tz.startsWith("/")) zoneIdFromZoneinfoPath(tz)
      else resolveZoneId(tz)
    }
  }

  /** Maps an `/etc/localtime` symlink target (absolute or relative) to a zone
    * ID: the part after `zoneinfo/`, without a `posix/` prefix.
    */
  def zoneIdFromZoneinfoPath(target: String): Option[String] = {
    val pos = target.indexOf(ZoneinfoDir)
    if (pos < 0) None
    else {
      var name = target.substring(pos + ZoneinfoDir.length)
      if (name.startsWith(PosixPrefix)) name = name.substring(PosixPrefix.length)
      resolveZoneId(name)
    }
  }

  /** Validates a zone ID against tzdb; returns the ID the default TimeZone
    * gets. Old three-letter IDs (`PST`, `EST`, ...) are mapped through
    * `ZoneId.SHORT_IDS`; plain offsets become `GMT+hh:mm` like the JDK's
    * custom zone IDs.
    */
  def resolveZoneId(id: String): Option[String] = {
    if (id.isEmpty()) None
    else {
      val zone =
        try Some(ZoneId.of(id))
        catch {
          case _: Exception =>
            try Some(ZoneId.of(id, ZoneId.SHORT_IDS))
            catch { case _: Exception => None }
        }
      zone.map {
        case offset: ZoneOffset => gmtOffsetId(offset.getTotalSeconds())
        case region             => region.getId()
      }
    }
  }

  /** Formats an offset the way the JDK's `getSystemGMTOffsetID` does. */
  def gmtOffsetId(offsetSeconds: Int): String = {
    if (offsetSeconds == 0) "UTC"
    else {
      val sign = if (offsetSeconds < 0) '-' else '+'
      val abs = Math.abs(offsetSeconds)
      val hours = abs / 3600
      val minutes = (abs % 3600) / 60
      f"GMT$sign$hours%02d:$minutes%02d"
    }
  }

  private def platformZoneId(): Option[String] =
    etcTimezone()
      .orElse(localtimeLink("/etc/localtime"))
      .orElse(localtimeFileMatch("/etc/localtime", DefaultZoneinfoRoot))

  /** Debian-style `/etc/timezone`: the first line is the zone ID. */
  private def etcTimezone(): Option[String] =
    try {
      val path = Paths.get("/etc/timezone")
      if (!Files.isRegularFile(path)) None
      else {
        val lines = Files.readAllLines(path)
        if (lines.isEmpty()) None
        else resolveZoneId(lines.get(0).trim())
      }
    } catch { case _: Exception => None }

  private def localtimeLink(localtime: String): Option[String] =
    try {
      val path = Paths.get(localtime)
      if (!Files.isSymbolicLink(path)) None
      else zoneIdFromZoneinfoPath(Files.readSymbolicLink(path).toString())
    } catch { case _: Exception => None }

  /** `/etc/localtime` is a copy: find the zoneinfo file with equal bytes. */
  def localtimeFileMatch(
      localtime: String,
      zoneinfoRoot: String
  ): Option[String] =
    try {
      val path = Paths.get(localtime)
      if (Files.isSymbolicLink(path) || !Files.isRegularFile(path)) None
      else {
        val wanted = Files.readAllBytes(path)
        val root = new File(zoneinfoRoot)
        findZoneinfoFile(root, root, wanted).flatMap(resolveZoneId)
      }
    } catch { case _: Exception => None }

  private def findZoneinfoFile(
      root: File,
      dir: File,
      wanted: Array[Byte]
  ): Option[String] = boundary {
    val entries = dir.listFiles()
    if (entries == null) break(None)
    for (entry <- entries.sortBy(_.getName())) {
      val name = entry.getName()
      // skip hidden files and the files the JDK skips
      val skip = name.startsWith(".") || name == "ROC" ||
        name == "posixrules" || name == "localtime" ||
        name == "posix" || name == "right"
      if (!skip) {
        if (entry.isDirectory()) {
          findZoneinfoFile(root, entry, wanted).foreach(id => break(Some(id)))
        } else if (entry.isFile() && entry.length() == wanted.length) {
          val bytes = Files.readAllBytes(entry.toPath())
          if (java.util.Arrays.equals(bytes, wanted)) {
            break(
              Some(root.toPath().relativize(entry.toPath()).toString())
            )
          }
        }
      }
    }
    None
  }

  /** The current libc UTC offset (honours a POSIX `TZ` rule string). */
  private def systemGmtOffsetId(): Option[String] =
    try {
      Zone.acquire { implicit z =>
        tzset()
        val now = alloc[time_t]()
        time(now)
        val local = alloc[tm]()
        if (localtime_r(now, local) == null) None
        else {
          val localSeconds = LocalDateTime
            .of(
              local.tm_year + 1900,
              local.tm_mon + 1,
              local.tm_mday,
              local.tm_hour,
              local.tm_min,
              local.tm_sec.min(59)
            )
            .toEpochSecond(ZoneOffset.UTC)
          val offset = (localSeconds - (!now).toLong).toInt
          Some(gmtOffsetId(offset))
        }
      }
    } catch { case _: Exception => None }
}
