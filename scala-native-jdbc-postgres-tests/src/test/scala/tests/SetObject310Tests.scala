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
import java.time.format.{DateTimeFormatter, DateTimeFormatterBuilder, ResolverStyle, SignStyle}
import java.time.temporal.ChronoField
import java.util.{Locale, TimeZone}

/** Ported from pgjdbc's SetObject310Test.java. */
class SetObject310Tests extends munit.FunSuite:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val LOCAL_TIME_FORMATTER: DateTimeFormatter =
    new DateTimeFormatterBuilder()
      .parseCaseInsensitive()
      .appendValue(ChronoField.YEAR_OF_ERA, 4, 10, SignStyle.EXCEEDS_PAD)
      .appendLiteral('-')
      .appendValue(ChronoField.MONTH_OF_YEAR, 2)
      .appendLiteral('-')
      .appendValue(ChronoField.DAY_OF_MONTH, 2)
      .appendLiteral(' ')
      .append(DateTimeFormatter.ISO_LOCAL_TIME)
      .optionalStart()
      .appendOffset("+HH:mm", "+00")
      .optionalEnd()
      .optionalStart()
      .appendLiteral(' ')
      .appendPattern("GG")
      .toFormatter(Locale.ROOT)
      .withResolverStyle(ResolverStyle.LENIENT)
      .withChronology(IsoChronology.INSTANCE)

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

  // --- helper methods ---

  private def insert(con: Connection, data: Any, columnName: String, sqlType: Option[Int]): Unit =
    val ps = con.prepareStatement(TestUtil.insertSQL("table1", columnName, "?"))
    try
      sqlType match
        case Some(t) => ps.setObject(1, data, t)
        case None    => ps.setObject(1, data)
      assertEquals(ps.executeUpdate(), 1)
    finally
      ps.close()

  private def readString(con: Connection, columnName: String): String =
    val st = con.createStatement()
    try
      val rs = st.executeQuery(TestUtil.selectSQL("table1", columnName))
      try
        assertNotEquals(rs, null)
        assert(rs.next())
        rs.getString(1)
      finally
        rs.close()
    finally
      st.close()

  private def insertThenReadStringWithoutType(con: Connection, data: LocalDateTime, columnName: String): String =
    insert(con, data, columnName, None)
    readString(con, columnName)

  private def insertThenReadStringWithType(con: Connection, data: LocalDateTime, columnName: String): String =
    insert(con, data, columnName, Some(Types.TIMESTAMP))
    readString(con, columnName)

  private def insertWithoutType(con: Connection, data: Any, columnName: String): Unit =
    insert(con, data, columnName, None)

  private def insertThenReadWithoutType[T](con: Connection, data: Any, columnName: String, expectedType: Class[T], checkRoundtrip: Boolean = true): T =
    val ps = con.prepareStatement(TestUtil.insertSQL("table1", columnName, "?"))
    try
      ps.setObject(1, data)
      assertEquals(ps.executeUpdate(), 1)
    finally
      ps.close()

    val st = con.createStatement()
    try
      val rs = st.executeQuery(TestUtil.selectSQL("table1", columnName))
      try
        assertNotEquals(rs, null)
        assert(rs.next())
        if checkRoundtrip then
          assertEquals(
            rs.getObject(1, data.getClass),
            data,
            "Roundtrip set/getObject with type should return same result"
          )
        expectedType.cast(rs.getObject(1))
      finally
        rs.close()
    finally
      st.close()

  private def insertThenReadWithType[T](con: Connection, data: Any, sqlType: Int, columnName: String, expectedType: Class[T], checkRoundtrip: Boolean = true): T =
    val ps = con.prepareStatement(TestUtil.insertSQL("table1", columnName, "?"))
    try
      ps.setObject(1, data, sqlType)
      assertEquals(ps.executeUpdate(), 1)
    finally
      ps.close()

    val st = con.createStatement()
    try
      val rs = st.executeQuery(TestUtil.selectSQL("table1", columnName))
      try
        assertNotEquals(rs, null)
        assert(rs.next())
        if checkRoundtrip then
          assertEquals(
            rs.getObject(1, data.getClass),
            data,
            "Roundtrip set/getObject with type should return same result"
          )
        expectedType.cast(rs.getObject(1))
      finally
        rs.close()
    finally
      st.close()

  private def deleteRows(con: Connection): Unit =
    val st = con.createStatement()
    try
      st.executeUpdate("DELETE FROM table1")
    finally
      st.close()

  // --- date/timezone data ---

  private def getDatesToTest: List[String] = List(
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
    // On 2000-10-29 03:00:00 Moscow went to regular time, thus local time became 02:00:00
    "2000-10-29T01:59:59", "2000-10-29T02:00:00", "2000-10-29T02:00:01", "2000-10-29T02:59:59",
    "2000-10-29T03:00:00", "2000-10-29T03:00:01", "2000-10-29T03:59:59", "2000-10-29T04:00:00",
    "2000-10-29T04:00:01", "2000-10-29T04:00:00.000001"
  )

  private def getZoneIdsToTest: List[String] =
    val zones = scala.collection.mutable.ListBuffer[String]()
    zones += "Africa/Casablanca"   // It is something like GMT+0..GMT+1
    zones += "America/Adak"        // It is something like GMT-10..GMT-9
    zones += "Atlantic/Azores"     // It is something like GMT-1..GMT+0
    zones += "Europe/Moscow"       // It is something like GMT+3..GMT+4 for 2000s
    zones += "Pacific/Apia"        // It is something like GMT+13..GMT+14
    zones += "Pacific/Niue"        // It is something like GMT-11..GMT-11
    for i <- -12 to 13 do
      zones += String.format("GMT%+02d", i: Integer)
    zones.toList

  // --- core test logic ---

  private def localTimestamps(con: Connection, zoneId: ZoneId, localDateTime: LocalDateTime, expected: String): Unit =
    val saveTZ = TimeZone.getDefault
    try
      TimeZone.setDefault(TimeZone.getTimeZone(zoneId))

      val readBack1 = insertThenReadStringWithoutType(con, localDateTime, "timestamp_without_time_zone_column")
      assertEquals(
        readBack1,
        expected,
        s"LocalDateTime=$localDateTime, with TimeZone.default=$zoneId, setObject(int, Object)"
      )
      deleteRows(con)

      val readBack2 = insertThenReadStringWithType(con, localDateTime, "timestamp_without_time_zone_column")
      assertEquals(
        readBack2,
        expected,
        s"LocalDateTime=$localDateTime, with TimeZone.default=$zoneId, setObject(int, Object, TIMESTAMP)"
      )
      deleteRows(con)
    finally
      TimeZone.setDefault(saveTZ)

  private def offsetTimestamps(con: Connection, dataZone: ZoneId, localDateTime: LocalDateTime, expected: String, storeZones: List[TimeZone]): Unit =
    val data = localDateTime.atZone(dataZone).toOffsetDateTime
    val saveTZ = TimeZone.getDefault
    try
      val ps = con.prepareStatement("select ?::timestamp with time zone, ?::timestamp with time zone")
      try
        for storeZone <- storeZones do
          TimeZone.setDefault(storeZone)
          ps.setObject(1, data)
          ps.setObject(2, data, Types.TIMESTAMP_WITH_TIMEZONE)
          val rs = ps.executeQuery()
          try
            rs.next()
            val noType = rs.getString(1)
            val noTypeRes = parseBackendTimestamp(noType)
            assertEquals(
              noTypeRes.toInstant,
              data.toInstant,
              s"OffsetDateTime=$data (with ZoneId=$dataZone), with TimeZone.default=$storeZone, setObject(int, Object)"
            )
            val withType = rs.getString(2)
            val withTypeRes = parseBackendTimestamp(withType)
            assertEquals(
              withTypeRes.toInstant,
              data.toInstant,
              s"OffsetDateTime=$data (with ZoneId=$dataZone), with TimeZone.default=$storeZone, setObject(int, Object, TIMESTAMP_WITH_TIMEZONE)"
            )
          finally
            rs.close()
      finally
        ps.close()
    finally
      TimeZone.setDefault(saveTZ)

  /**
   * Sometimes backend responds like `1950-07-20 16:20:00+03` and sometimes it responds like
   * `1582-09-30 13:49:57+02:30:17`, so we need to handle cases when "offset minutes" is missing.
   */
  private def parseBackendTimestamp(backendTimestamp: String): OffsetDateTime =
    var isoTimestamp = backendTimestamp.replace(' ', 'T')
    // If the pattern already has trailing :XX we are fine
    // Otherwise add :00 for timezone offset minutes
    if isoTimestamp.charAt(isoTimestamp.length - 3) != ':' then
      isoTimestamp += ":00"
    OffsetDateTime.parse(isoTimestamp)

  // --- parameterized tests ---

  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do
    val fixture = tableFixture(binaryMode)

    fixture.test(s"testSetLocalDateTime (binary=$binaryMode)") { con =>
      val zoneIdsToTest = getZoneIdsToTest
      val datesToTest = getDatesToTest

      for zoneId <- zoneIdsToTest do
        val zone = ZoneId.of(zoneId)
        for date <- datesToTest do
          val localDateTime = LocalDateTime.parse(date)
          val expected = date.replace('T', ' ')
          localTimestamps(con, zone, localDateTime, expected)
    }

    fixture.test(s"testSetOffsetDateTime (binary=$binaryMode)") { con =>
      val zoneIdsToTest = getZoneIdsToTest
      val storeZones = zoneIdsToTest.map(id => TimeZone.getTimeZone(id))
      val datesToTest = getDatesToTest

      for timeZone <- storeZones do
        val zoneId = timeZone.toZoneId
        for date <- datesToTest do
          val localDateTime = LocalDateTime.parse(date)
          val expected = date.replace('T', ' ')
          offsetTimestamps(con, zoneId, localDateTime, expected, storeZones)
    }

    fixture.test(s"testLocalDateTimeRounding (binary=$binaryMode)") { con =>
      val dateTime = LocalDateTime.parse("2018-12-31T23:59:59.999999500")
      localTimestamps(con, ZoneOffset.UTC, dateTime, "2019-01-01 00:00:00")
    }

    fixture.test(s"testTimeStampRounding (binary=$binaryMode)") { con =>
      // TODO: fix for binary
      assume(binaryMode == BinaryMode.Regular, "TODO: fix for binary")
      val time = LocalTime.parse("23:59:59.999999500")
      val actual = insertThenReadWithoutType(con, time, "time_without_time_zone_column", classOf[Time], checkRoundtrip = false)
      assertEquals(actual, Time.valueOf("24:00:00"))
    }

    fixture.test(s"testTimeStampRoundingWithType (binary=$binaryMode)") { con =>
      // TODO: fix for binary
      assume(binaryMode == BinaryMode.Regular, "TODO: fix for binary")
      val time = LocalTime.parse("23:59:59.999999500")
      val actual = insertThenReadWithType(con, time, Types.TIME, "time_without_time_zone_column", classOf[Time], checkRoundtrip = false)
      assertEquals(actual, Time.valueOf("24:00:00"))
    }

    fixture.test(s"testSetLocalDateTimeBc (binary=$binaryMode)") { con =>
      assume(TestUtil.haveIntegerDateTimes(con), "requires integer date/times")

      // use BC for funsies
      val bcDates = List(
        LocalDateTime.parse("1997-06-30T23:59:59.999999").`with`(ChronoField.ERA, IsoEra.BCE.getValue.toLong),
        LocalDateTime.parse("0997-06-30T23:59:59.999999").`with`(ChronoField.ERA, IsoEra.BCE.getValue.toLong)
      )

      for bcDate <- bcDates do
        var expected = LOCAL_TIME_FORMATTER.format(bcDate)
        if expected.endsWith(" BCE") then
          // Java 22.ea.25-open prints "BCE" even though previous releases printed "BC"
          // See https://bugs.openjdk.org/browse/JDK-8320747
          expected = expected.substring(0, expected.length - 1)
        localTimestamps(con, ZoneOffset.UTC, bcDate, expected)
    }

    fixture.test(s"testSetLocalDateWithType (binary=$binaryMode)") { con =>
      val data = LocalDate.parse("1971-12-15")
      val actual = insertThenReadWithType(con, data, Types.DATE, "date_column", classOf[java.sql.Date])
      val expected = java.sql.Date.valueOf("1971-12-15")
      assertEquals(actual, expected)
    }

    fixture.test(s"testSetLocalDateWithoutType (binary=$binaryMode)") { con =>
      val data = LocalDate.parse("1971-12-15")
      val actual = insertThenReadWithoutType(con, data, "date_column", classOf[java.sql.Date])
      val expected = java.sql.Date.valueOf("1971-12-15")
      assertEquals(actual, expected)
    }

    fixture.test(s"testSetLocalTimeAndReadBack (binary=$binaryMode)") { con =>
      // TODO: fix for binary mode.
      //  Avoid micros truncation in org.postgresql.jdbc.PgResultSet#internalGetObject
      assume(binaryMode == BinaryMode.Regular, "TODO: fix for binary mode")
      val data = LocalTime.parse("16:21:51.123456")

      insertWithoutType(con, data, "time_without_time_zone_column")

      val readBack = readString(con, "time_without_time_zone_column")
      assertEquals(readBack, "16:21:51.123456")
    }

    fixture.test(s"testSetLocalTimeWithType (binary=$binaryMode)") { con =>
      val data = LocalTime.parse("16:21:51")
      val actual = insertThenReadWithType(con, data, Types.TIME, "time_without_time_zone_column", classOf[Time])
      val expected = Time.valueOf("16:21:51")
      assertEquals(actual, expected)
    }

    fixture.test(s"testSetLocalTimeWithoutType (binary=$binaryMode)") { con =>
      val data = LocalTime.parse("16:21:51")
      val actual = insertThenReadWithoutType(con, data, "time_without_time_zone_column", classOf[Time])
      val expected = Time.valueOf("16:21:51")
      assertEquals(actual, expected)
    }

    fixture.test(s"testSetOffsetTimeWithType (binary=$binaryMode)") { con =>
      val data = OffsetTime.parse("16:21:51+12:34")
      insertThenReadWithType(con, data, Types.TIME, "time_with_time_zone_column", classOf[Time])
    }

    fixture.test(s"testSetOffsetTimeWithoutType (binary=$binaryMode)") { con =>
      val data = OffsetTime.parse("16:21:51+12:34")
      insertThenReadWithoutType(con, data, "time_with_time_zone_column", classOf[Time])
    }
