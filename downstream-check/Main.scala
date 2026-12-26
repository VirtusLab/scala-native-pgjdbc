/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

import java.sql.{DriverManager, Timestamp}
import java.time.Instant
import java.util.{Calendar, TimeZone}

import com.ongres.scram.common.StringPreparation

/** Uses the driver the way an application does, with scala-java-time's TimeZone (project.scala). */
object Main {
  private var failures = 0

  private def expect[A](what: String, actual: A, expected: A): Unit =
    if (actual == expected) println(s"ok   $what")
    else {
      failures += 1
      println(s"FAIL $what: expected $expected, got $actual")
    }

  private def at(instant: String): Instant = Instant.parse(instant)

  def main(args: Array[String]): Unit = {
    // Scala Native loads service providers only when the build lists them; this registers the driver
    org.postgresql.Driver.isRegistered()

    // SASLprep (SCRAM) goes through the driver's own Normalizer: U+00AD maps to nothing, NFKC turns U+2168 into "IX"
    expect("SASLprep", new String(StringPreparation.SASL_PREPARATION.normalize("I\u00ADX\u2168".toCharArray())), "IXIX")

    val url = sys.env.getOrElse("PG_TEST_URL", "jdbc:postgresql://localhost:5432/test")
    val conn = DriverManager.getConnection(url, "test", "test") // SCRAM-SHA-256 on the test server
    try {
      val rs = conn
        .createStatement()
        .executeQuery("SELECT TIMESTAMP '2024-07-15 12:00:00', TIMESTAMP '2024-01-15 12:00:00', DATE '2024-07-15'")
      rs.next()

      // scala-java-time's TimeZone.getTimeZone keeps only the standard offset; the driver must still apply DST
      val warsaw = Calendar.getInstance(TimeZone.getTimeZone("Europe/Warsaw"))
      expect("summer timestamp, Europe/Warsaw calendar", rs.getTimestamp(1, warsaw).toInstant(), at("2024-07-15T10:00:00Z"))
      expect("winter timestamp, Europe/Warsaw calendar", rs.getTimestamp(2, warsaw).toInstant(), at("2024-01-15T11:00:00Z"))

      TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
      expect("summer timestamp, default zone America/New_York", rs.getTimestamp(1).toInstant(), at("2024-07-15T16:00:00Z"))
      expect("date, default zone America/New_York", rs.getDate(3).getTime(), at("2024-07-15T04:00:00Z").toEpochMilli())

      // the calendar gets the application's own zone object, not the driver's copy with rules
      val cal = rs.getObject(1, classOf[Calendar])
      expect("getObject(Calendar), zone", cal.getTimeZone().getID(), "America/New_York")
      expect("getObject(Calendar), zone class", cal.getTimeZone().getClass(), TimeZone.getDefault().getClass())
      expect("getObject(Calendar), hour", cal.get(Calendar.HOUR_OF_DAY), 12)
      rs.close()

      val ps = conn.prepareStatement("SELECT ?::timestamp::text")
      ps.setTimestamp(1, Timestamp.from(at("2024-07-15T10:00:00Z")), warsaw)
      val rs2 = ps.executeQuery()
      rs2.next()
      expect("setTimestamp, Europe/Warsaw calendar", rs2.getString(1), "2024-07-15 12:00:00")
      rs2.close()
    } finally conn.close()

    if (failures > 0) {
      println(s"$failures check(s) failed")
      sys.exit(1)
    }
  }
}
