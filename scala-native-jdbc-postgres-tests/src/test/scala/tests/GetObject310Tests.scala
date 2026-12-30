/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.time.*
import java.time.chrono.{IsoChronology, IsoEra}
import java.time.temporal.Temporal
import java.util.{ArrayList, TimeZone}
import scala.jdk.CollectionConverters.*

import org.postgresql.core.ServerVersion
import org.postgresql.util.{PSQLException, PSQLState}

/**
 * Ported from pgjdbc's GetObject310Test.java.
 *
 * Tests getObject for JSR-310 date/time types (LocalDate, LocalTime, LocalDateTime,
 * OffsetTime, OffsetDateTime) across BinaryMode (Regular/Force).
 */
class GetObject310Tests extends munit.FunSuite:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val UTC = ZoneOffset.UTC
  private val GMT03 = ZoneOffset.of("+03:00")
  private val GMT05 = ZoneOffset.of("-05:00")
  private val GMT13 = ZoneOffset.of("+13:00")

  private val ISO = IsoChronology.INSTANCE

  private def tableFixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = { _ =>
      val c = TestUtil.openDB(binaryMode.connProps)
      TestUtil.createTable(c, "table1",
        "timestamp_without_time_zone_column timestamp without time zone," +
        "timestamp_with_time_zone_column timestamp with time zone," +
        "date_column date," +
        "time_without_time_zone_column time without time zone," +
        "time_with_time_zone_column time with time zone"
      )
      c
    },
    teardown = { c =>
      TestUtil.dropTable(c, "table1")
      TestUtil.closeDB(c)
    }
  )

  /** Checks if getObject with given column name or index 1 throws an exception with DATA_TYPE_MISMATCH as SQLState */
  private def assertDataTypeMismatch(rs: ResultSet, columnName: String, typeToGet: Class[?]): Unit =
    val ex1 = intercept[PSQLException] { rs.getObject(columnName, typeToGet) }
    assertEquals(ex1.getSQLState, PSQLState.DATA_TYPE_MISMATCH.getState())

    val ex2 = intercept[PSQLException] { rs.getObject(1, typeToGet) }
    assertEquals(ex2.getSQLState, PSQLState.DATA_TYPE_MISMATCH.getState())

  private def localDate(con: Connection, zoneId: ZoneId, date: String): Unit =
    val saveTZ = TimeZone.getDefault
    try
      TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
      val stmt = con.createStatement()
      try
        stmt.executeUpdate(TestUtil.insertSQL("table1", "date_column", s"DATE '$date'"))

        val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "date_column"))
        try
          assert(rs.next())
          val localDate = LocalDate.parse(date)
          assertEquals(rs.getObject("date_column", classOf[LocalDate]), localDate)
          assertEquals(rs.getObject(1, classOf[LocalDate]), localDate)
        finally
          rs.close()
        stmt.executeUpdate("DELETE FROM table1")
      finally
        stmt.close()
    finally
      TimeZone.setDefault(saveTZ)

  private def localTimestamps(con: Connection, zoneId: ZoneId, timestamp: String): Unit =
    val saveTZ = TimeZone.getDefault
    try
      TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
      val stmt = con.createStatement()
      try
        stmt.executeUpdate(TestUtil.insertSQL("table1", "timestamp_without_time_zone_column", s"TIMESTAMP '$timestamp'"))

        val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "timestamp_without_time_zone_column"))
        try
          assert(rs.next())
          val localDateTime = LocalDateTime.parse(timestamp)
          assertEquals(rs.getObject("timestamp_without_time_zone_column", classOf[LocalDateTime]), localDateTime)
          assertEquals(rs.getObject(1, classOf[LocalDateTime]), localDateTime)

          // Also test that we get the correct values when retrieving the data as LocalDate objects
          assertEquals(rs.getObject("timestamp_without_time_zone_column", classOf[LocalDate]), localDateTime.toLocalDate)
          assertEquals(rs.getObject(1, classOf[LocalDate]), localDateTime.toLocalDate)

          assertDataTypeMismatch(rs, "timestamp_without_time_zone_column", classOf[OffsetTime])
          // TODO: this should also not work, but that's an open discussion (see https://github.com/pgjdbc/pgjdbc/pull/2467):
          // assertDataTypeMismatch(rs, "timestamp_without_time_zone_column", classOf[OffsetDateTime])
        finally
          rs.close()
        stmt.executeUpdate("DELETE FROM table1")
      finally
        stmt.close()
    finally
      TimeZone.setDefault(saveTZ)

  private def runGetOffsetDateTime(con: Connection, offset: ZoneOffset): Unit =
    val stmt = con.createStatement()
    try
      stmt.executeUpdate(TestUtil.insertSQL("table1", "timestamp_with_time_zone_column",
        s"TIMESTAMP WITH TIME ZONE '2004-10-19 10:23:54.123456${offset.toString}'"))

      val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "timestamp_with_time_zone_column"))
      try
        assert(rs.next())
        val localDateTime = LocalDateTime.of(2004, 10, 19, 10, 23, 54, 123456000)
        val offsetDateTime = localDateTime.atOffset(offset).withOffsetSameInstant(ZoneOffset.UTC)
        assertEquals(rs.getObject("timestamp_with_time_zone_column", classOf[OffsetDateTime]), offsetDateTime)
        assertEquals(rs.getObject(1, classOf[OffsetDateTime]), offsetDateTime)

        assertDataTypeMismatch(rs, "timestamp_with_time_zone_column", classOf[LocalTime])
        assertDataTypeMismatch(rs, "timestamp_with_time_zone_column", classOf[LocalDateTime])
      finally
        rs.close()
      stmt.executeUpdate("DELETE FROM table1")
    finally
      stmt.close()

  private def runProlepticTests[T <: Temporal](con: Connection, clazz: Class[T], selectRange: String, range: List[T]): Unit =
    val temporals = new ArrayList[T](range.size)
    val pstmt = con.prepareStatement(s"SELECT * FROM generate_series($selectRange, '1 day');")
    try
      val rs = pstmt.executeQuery()
      try
        while rs.next() do
          val temporal = rs.getObject(1, clazz)
          temporals.add(temporal)
        assertEquals(temporals, range.asJava)
      finally
        rs.close()
    finally
      pstmt.close()

  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do
    val fixture = tableFixture(binaryMode)

    fixture.test(s"testGetLocalDate (binary=$binaryMode)") { con =>
      assume(TestUtil.haveIntegerDateTimes(con), "requires integer date/times")

      val zoneIdsToTest = new ArrayList[String]()
      zoneIdsToTest.add("Africa/Casablanca")
      zoneIdsToTest.add("America/Adak")
      zoneIdsToTest.add("Atlantic/Azores")
      zoneIdsToTest.add("Europe/Berlin")
      zoneIdsToTest.add("Europe/Moscow")
      zoneIdsToTest.add("Pacific/Apia")
      zoneIdsToTest.add("Pacific/Niue")
      for i <- -12 to 13 do
        zoneIdsToTest.add(String.format("GMT%+02d", i: Integer))

      val datesToTest = List(
        "1998-01-08",
        // Some random dates
        "1981-12-11", "2022-02-22",
        "2015-09-03", "2015-06-30",
        "1997-06-30", "1997-07-01", "2012-06-30", "2012-07-01",
        "2015-06-30", "2015-07-01", "2005-12-31", "2006-01-01",
        "2008-12-31", "2009-01-01", "2015-06-30", "2015-07-31",
        "2015-07-31",
        // On 2000-03-26 02:00:00 Moscow went to DST, thus local time became 03:00:00
        "2003-03-25", "2000-03-26", "2000-03-27",
        // This is a pre-1970 date, so check if it is rounded properly
        "1950-07-20",
        // Ensure the calendar is proleptic
        "1582-01-01", "1582-12-31",
        "1582-09-30", "1582-10-16",
        // https://github.com/pgjdbc/pgjdbc/issues/2221
        "0001-01-01",
        "1000-01-01", "1000-06-01", "0999-12-31",
        // On 2000-10-29 03:00:00 Moscow went to regular time, thus local time became 02:00:00
        "2000-10-28", "2000-10-29", "2000-10-30"
      )

      for zoneId <- zoneIdsToTest.asScala do
        val zone = ZoneId.of(zoneId)
        for date <- datesToTest do
          localDate(con, zone, date)
    }

    fixture.test(s"testGetOffsetTime (binary=$binaryMode)") { con =>
      val timesToTest = List(
        "00:00:00+00:00", "00:00:00+00:30",
        "01:02:03.333444+02:00", "23:59:59.999999-12:00",
        "11:22:59.4711-08:00", "23:59:59.0-12:00",
        "11:22:59.4711+15:59:12", "23:59:59.0-15:59:12"
      )

      for time <- timesToTest do
        val stmt = con.createStatement()
        try
          stmt.executeUpdate(TestUtil.insertSQL("table1", "time_with_time_zone_column", s"time with time zone '$time'"))

          val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "time_with_time_zone_column"))
          try
            assert(rs.next())
            val offsetTime = OffsetTime.parse(time)
            assertEquals(rs.getObject("time_with_time_zone_column", classOf[OffsetTime]), offsetTime)
            assertEquals(rs.getObject(1, classOf[OffsetTime]), offsetTime)

            // Also test that we get the correct values when retrieving the data as OffsetDateTime objects on EPOCH (required by JDBC)
            val offsetDT = offsetTime.atDate(LocalDate.of(1970, 1, 1))
            assertEquals(rs.getObject("time_with_time_zone_column", classOf[OffsetDateTime]), offsetDT)
            assertEquals(rs.getObject(1, classOf[OffsetDateTime]), offsetDT)

            assertDataTypeMismatch(rs, "time_with_time_zone_column", classOf[LocalDate])
            assertDataTypeMismatch(rs, "time_with_time_zone_column", classOf[LocalTime])
            assertDataTypeMismatch(rs, "time_with_time_zone_column", classOf[LocalDateTime])
          finally
            rs.close()
          stmt.executeUpdate("DELETE FROM table1")
        finally
          stmt.close()
    }

    fixture.test(s"testGetLocalTime (binary=$binaryMode)") { con =>
      val stmt = con.createStatement()
      try
        stmt.executeUpdate(TestUtil.insertSQL("table1", "time_without_time_zone_column", "TIME '04:05:06.123456'"))

        val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "time_without_time_zone_column"))
        try
          assert(rs.next())
          val localTime = LocalTime.of(4, 5, 6, 123456000)
          assertEquals(rs.getObject("time_without_time_zone_column", classOf[LocalTime]), localTime)
          assertEquals(rs.getObject(1, classOf[LocalTime]), localTime)

          assertDataTypeMismatch(rs, "time_without_time_zone_column", classOf[OffsetTime])
          assertDataTypeMismatch(rs, "time_without_time_zone_column", classOf[OffsetDateTime])
          assertDataTypeMismatch(rs, "time_without_time_zone_column", classOf[LocalDate])
          assertDataTypeMismatch(rs, "time_without_time_zone_column", classOf[LocalDateTime])
        finally
          rs.close()
      finally
        stmt.close()
    }

    fixture.test(s"testGetLocalTimeMax (binary=$binaryMode)") { con =>
      val stmt = con.createStatement()
      try
        stmt.executeUpdate(TestUtil.insertSQL("table1", "time_without_time_zone_column", "TIME '24:00'"))

        val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "time_without_time_zone_column"))
        try
          assert(rs.next())
          val localTime = LocalTime.MAX
          assertEquals(rs.getObject("time_without_time_zone_column", classOf[LocalTime]), localTime)
          assertEquals(rs.getObject(1, classOf[LocalTime]), localTime)
        finally
          rs.close()
      finally
        stmt.close()
    }

    fixture.test(s"testGetLocalTimeNull (binary=$binaryMode)") { con =>
      val stmt = con.createStatement()
      try
        stmt.executeUpdate(TestUtil.insertSQL("table1", "time_without_time_zone_column", "NULL"))

        val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "time_without_time_zone_column"))
        try
          assert(rs.next())
          assertEquals(rs.getObject("time_without_time_zone_column", classOf[LocalTime]), null)
          assertEquals(rs.getObject(1, classOf[LocalTime]), null)
        finally
          rs.close()
      finally
        stmt.close()
    }

    fixture.test(s"testGetLocalTimeInvalidType (binary=$binaryMode)") { con =>
      val stmt = con.createStatement()
      try
        stmt.executeUpdate(TestUtil.insertSQL("table1", "time_with_time_zone_column", "TIME '04:05:06.123456-08:00'"))

        val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "time_with_time_zone_column"))
        try
          assert(rs.next())
          assertDataTypeMismatch(rs, "time_with_time_zone_column", classOf[LocalTime])
          assertDataTypeMismatch(rs, "time_with_time_zone_column", classOf[LocalDateTime])
          assertDataTypeMismatch(rs, "time_with_time_zone_column", classOf[LocalDate])
        finally
          rs.close()
      finally
        stmt.close()
    }

    fixture.test(s"testGetLocalDateTime (binary=$binaryMode)") { con =>
      assume(TestUtil.haveIntegerDateTimes(con), "requires integer date/times")

      val zoneIdsToTest = new ArrayList[String]()
      zoneIdsToTest.add("Africa/Casablanca")
      zoneIdsToTest.add("America/Adak")
      zoneIdsToTest.add("Atlantic/Azores")
      zoneIdsToTest.add("Europe/Moscow")
      zoneIdsToTest.add("Pacific/Apia")
      zoneIdsToTest.add("Pacific/Niue")
      for i <- -12 to 13 do
        zoneIdsToTest.add(String.format("GMT%+02d", i: Integer))

      val datesToTest = List(
        "2015-09-03T12:00:00", "2015-06-30T23:59:58",
        "1997-06-30T23:59:59", "1997-07-01T00:00:00", "2012-06-30T23:59:59", "2012-07-01T00:00:00",
        "2015-06-30T23:59:59", "2015-07-01T00:00:00", "2005-12-31T23:59:59", "2006-01-01T00:00:00",
        "2008-12-31T23:59:59", "2009-01-01T00:00:00", /* "2015-06-30T23:59:60", */ "2015-07-31T00:00:00",
        "2015-07-31T00:00:01", "2015-07-31T00:00:00.000001",
        // On 2000-03-26 02:00:00 Moscow went to DST, thus local time became 03:00:00
        "2000-03-26T01:59:59", "2000-03-26T02:00:00", "2000-03-26T02:00:01", "2000-03-26T02:59:59",
        "2000-03-26T03:00:00", "2000-03-26T03:00:01", "2000-03-26T03:59:59", "2000-03-26T04:00:00",
        "2000-03-26T04:00:01", "2000-03-26T04:00:00.000001",
        // This is a pre-1970 date, so check if it is rounded properly
        "1950-07-20T02:00:00",
        // Ensure the calendar is proleptic
        "1582-09-30T00:00:00", "1582-10-16T00:00:00",
        // https://github.com/pgjdbc/pgjdbc/issues/2221
        "0001-01-01T00:00:00",
        "1000-01-01T00:00:00",
        "1000-01-01T23:59:59", "1000-06-01T01:00:00", "0999-12-31T23:59:59",
        // On 2000-10-29 03:00:00 Moscow went to regular time, thus local time became 02:00:00
        "2000-10-29T01:59:59", "2000-10-29T02:00:00", "2000-10-29T02:00:01", "2000-10-29T02:59:59",
        "2000-10-29T03:00:00", "2000-10-29T03:00:01", "2000-10-29T03:59:59", "2000-10-29T04:00:00",
        "2000-10-29T04:00:01", "2000-10-29T04:00:00.000001"
      )

      for zoneId <- zoneIdsToTest.asScala do
        val zone = ZoneId.of(zoneId)
        for date <- datesToTest do
          localTimestamps(con, zone, date)
    }

    fixture.test(s"testGetTimestampWithTimeZone (binary=$binaryMode)") { con =>
      runGetOffsetDateTime(con, UTC)
      runGetOffsetDateTime(con, GMT03)
      runGetOffsetDateTime(con, GMT05)
      runGetOffsetDateTime(con, GMT13)
    }

    fixture.test(s"testBcDate (binary=$binaryMode)") { con =>
      val stmt = con.createStatement()
      try
        val rs = stmt.executeQuery("SELECT '1582-09-30 BC'::date")
        try
          assert(rs.next())
          val expected = ISO.date(IsoEra.BCE, 1582, 9, 30)
          val actual = rs.getObject(1, classOf[LocalDate])
          assertEquals(actual, expected)
          assert(!rs.next())
        finally
          rs.close()
      finally
        stmt.close()
    }

    fixture.test(s"testBcTimestamp (binary=$binaryMode)") { con =>
      val stmt = con.createStatement()
      try
        val rs = stmt.executeQuery("SELECT '1582-09-30 12:34:56 BC'::timestamp")
        try
          assert(rs.next())
          val expected = ISO.date(IsoEra.BCE, 1582, 9, 30).atTime(12, 34, 56)
          val actual = rs.getObject(1, classOf[LocalDateTime])
          assertEquals(actual, expected)
          assert(!rs.next())
        finally
          rs.close()
      finally
        stmt.close()
    }

    fixture.test(s"testBcTimestamptz (binary=$binaryMode)") { con =>
      val stmt = con.createStatement()
      try
        val rs = stmt.executeQuery("SELECT '1582-09-30 12:34:56Z BC'::timestamp")
        try
          assert(rs.next())
          val expected = ISO.date(IsoEra.BCE, 1582, 9, 30).atTime(OffsetTime.of(12, 34, 56, 0, UTC))
          val actual = rs.getObject(1, classOf[OffsetDateTime])
          assertEquals(actual, expected)
          assert(!rs.next())
        finally
          rs.close()
      finally
        stmt.close()
    }

    fixture.test(s"testProlepticCalendarTimestamp (binary=$binaryMode)") { con =>
      // date time ranges and CTEs are both new with 8.4
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4),
        "requires server version >= 8.4")

      val start = LocalDate.of(1582, 9, 30).atStartOfDay()
      val end = LocalDate.of(1582, 10, 16).atStartOfDay()
      val numberOfDays = Duration.between(start, end).toDays + 1L
      val range = Iterator.iterate(start)(_.plusDays(1))
        .take(numberOfDays.toInt)
        .toList

      runProlepticTests(con, classOf[LocalDateTime], "'1582-09-30 00:00'::timestamp, '1582-10-16 00:00'::timestamp", range)
    }

    fixture.test(s"testProlepticCalendarTimestamptz (binary=$binaryMode)") { con =>
      // date time ranges and CTEs are both new with 8.4
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4),
        "requires server version >= 8.4")

      val start = LocalDate.of(1582, 9, 30).atStartOfDay().atOffset(UTC)
      val end = LocalDate.of(1582, 10, 16).atStartOfDay().atOffset(UTC)
      val numberOfDays = Duration.between(start, end).toDays + 1L
      val range = Iterator.iterate(start)(_.plusDays(1))
        .take(numberOfDays.toInt)
        .toList

      runProlepticTests(con, classOf[OffsetDateTime], "'1582-09-30 00:00:00 Z'::timestamptz, '1582-10-16 00:00:00 Z'::timestamptz", range)
    }
