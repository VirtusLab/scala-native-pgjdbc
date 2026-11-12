package tests

import java.sql.*
import java.util.{Locale, TimeZone}

/** Ported from pgjdbc's DateTest.java.
  *
  * Parameterized across column types (date, timestamp, timestamptz),
  * timezones, and BinaryMode (Regular/Force).
  *
  * Adaptations:
  *   - @ParameterizedClass replaced with for-comprehension generating test variants
  */
class DateTests extends BaseTest:

  private def makeDate(y: Int, m: Int, d: Int): java.sql.Date =
    new java.sql.Date(y - 1900, m - 1, d)

  private val types = List("date", "timestamp", "timestamptz")

  private val tzIds: List[String] =
    val named = List(
      "Africa/Casablanca",
      "America/New_York",
      "America/Toronto",
      "Europe/Berlin",
      "Europe/Moscow",
      "Pacific/Apia",
      "America/Los_Angeles"
    )
    val gmtOffsets = List(-12, -11, -5, -1, 0, 1, 3, 12, 13).map { i =>
      String.format(Locale.ROOT, "GMT%+02d", i: Integer)
    }
    named ++ gmtOffsets

  private def dateTest(con: Connection): Unit =
    val st = con.createStatement()
    val rs = st.executeQuery(TestUtil.selectSQL("test", "dt"))
    assertNotEquals(rs, null)

    val expected = List(
      makeDate(1950, 2, 7),
      makeDate(1970, 6, 2),
      makeDate(1999, 8, 11),
      makeDate(2001, 2, 13),
      makeDate(1950, 4, 2),
      makeDate(1970, 11, 30),
      makeDate(1988, 1, 1),
      makeDate(2003, 7, 9),
      makeDate(1934, 2, 28),
      makeDate(1969, 4, 3),
      makeDate(1982, 8, 3),
      makeDate(2012, 3, 15),
      makeDate(1912, 5, 1),
      makeDate(1971, 12, 15),
      makeDate(1984, 12, 3),
      makeDate(2000, 1, 1),
      makeDate(3456, 1, 1),
      makeDate(-100, 1, 1),
      makeDate(1, 1, 1),
      makeDate(0, 1, 1),
      makeDate(0, 12, 31)
    )

    for exp <- expected do
      assert(rs.next())
      val d = rs.getDate(1)
      assertNotEquals(d, null)
      assertEquals(exp, d)

    assert(!rs.next())

    rs.close()
    st.close()

  for
    typ <- types
    zoneId <- tzIds
    binaryMode <- BinaryMode.values.toList
  do
    test(s"getDate ($typ, $zoneId, $binaryMode)") {
      val saveTZ = TimeZone.getDefault
      try
        TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
        // Skip timestamptz with non-GMT timezones (matches pgjdbc's assumeTrue)
        assume(
          typ != "timestamptz" || zoneId.startsWith("GMT"),
          "TODO: Test fails on some server versions with local time zones (not GMT based)"
        )

        val con = TestUtil.openDB(binaryMode.connProps)
        try
          val setupStmt = con.createStatement()
          setupStmt.executeUpdate(s"DROP TABLE IF EXISTS test")
          setupStmt.executeUpdate(s"CREATE TABLE test (dt $typ)")
          setupStmt.close()

          val stmt = con.createStatement()

          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1950-02-07'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1970-06-02'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1999-08-11'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'2001-02-13'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1950-04-02'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1970-11-30'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1988-01-01'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'2003-07-09'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1934-02-28'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1969-04-03'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1982-08-03'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'2012-03-15'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1912-05-01'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1971-12-15'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'1984-12-03'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'2000-01-01'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'3456-01-01'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'0101-01-01 BC'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'0001-01-01'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'0001-01-01 BC'"))
          )
          assertEquals(
            1,
            stmt.executeUpdate(TestUtil.insertSQL("test", "'0001-12-31 BC'"))
          )

          dateTest(con)

          assertEquals(21, stmt.executeUpdate("DELETE FROM test"))
          stmt.close()
        finally
          TestUtil.dropTable(con, "test")
          TestUtil.closeDB(con)
      finally TimeZone.setDefault(saveTZ)
    }

    test(s"setDate ($typ, $zoneId, $binaryMode)") {
      val saveTZ = TimeZone.getDefault
      try
        TimeZone.setDefault(TimeZone.getTimeZone(zoneId))

        val con = TestUtil.openDB(binaryMode.connProps)
        try
          val setupStmt = con.createStatement()
          setupStmt.executeUpdate(s"DROP TABLE IF EXISTS test")
          setupStmt.executeUpdate(s"CREATE TABLE test (dt $typ)")
          setupStmt.close()

          val ps = con.prepareStatement(TestUtil.insertSQL("test", "?"))

          ps.setDate(1, makeDate(1950, 2, 7))
          assertEquals(1, ps.executeUpdate())
          ps.setDate(1, makeDate(1970, 6, 2))
          assertEquals(1, ps.executeUpdate())
          ps.setDate(1, makeDate(1999, 8, 11))
          assertEquals(1, ps.executeUpdate())
          ps.setDate(1, makeDate(2001, 2, 13))
          assertEquals(1, ps.executeUpdate())

          ps.setObject(
            1,
            java.sql.Timestamp.valueOf("1950-04-02 12:00:00"),
            java.sql.Types.DATE
          )
          assertEquals(1, ps.executeUpdate())
          ps.setObject(
            1,
            java.sql.Timestamp.valueOf("1970-11-30 3:00:00"),
            java.sql.Types.DATE
          )
          assertEquals(1, ps.executeUpdate())
          ps.setObject(
            1,
            java.sql.Timestamp.valueOf("1988-01-01 13:00:00"),
            java.sql.Types.DATE
          )
          assertEquals(1, ps.executeUpdate())
          ps.setObject(
            1,
            java.sql.Timestamp.valueOf("2003-07-09 12:00:00"),
            java.sql.Types.DATE
          )
          assertEquals(1, ps.executeUpdate())

          ps.setObject(1, "1934-02-28", java.sql.Types.DATE)
          assertEquals(1, ps.executeUpdate())
          ps.setObject(1, "1969-04-03", java.sql.Types.DATE)
          assertEquals(1, ps.executeUpdate())
          ps.setObject(1, "1982-08-03", java.sql.Types.DATE)
          assertEquals(1, ps.executeUpdate())
          ps.setObject(1, "2012-03-15", java.sql.Types.DATE)
          assertEquals(1, ps.executeUpdate())

          ps.setObject(
            1,
            java.sql.Date.valueOf("1912-05-01"),
            java.sql.Types.DATE
          )
          assertEquals(1, ps.executeUpdate())
          ps.setObject(
            1,
            java.sql.Date.valueOf("1971-12-15"),
            java.sql.Types.DATE
          )
          assertEquals(1, ps.executeUpdate())
          ps.setObject(
            1,
            java.sql.Date.valueOf("1984-12-03"),
            java.sql.Types.DATE
          )
          assertEquals(1, ps.executeUpdate())
          ps.setObject(
            1,
            java.sql.Date.valueOf("2000-01-01"),
            java.sql.Types.DATE
          )
          assertEquals(1, ps.executeUpdate())
          ps.setObject(
            1,
            java.sql.Date.valueOf("3456-01-01"),
            java.sql.Types.DATE
          )
          assertEquals(1, ps.executeUpdate())

          // BC dates
          ps.setObject(1, makeDate(-100, 1, 1))
          assertEquals(1, ps.executeUpdate())
          ps.setObject(1, makeDate(1, 1, 1))
          assertEquals(1, ps.executeUpdate())
          // Year 0 in Java is '0001-01-01 BC' in PostgreSQL
          ps.setObject(1, makeDate(0, 1, 1))
          assertEquals(1, ps.executeUpdate())
          ps.setObject(1, makeDate(0, 12, 31))
          assertEquals(1, ps.executeUpdate())

          ps.close()

          dateTest(con)

          val stmt = con.createStatement()
          assertEquals(21, stmt.executeUpdate("DELETE FROM test"))
          stmt.close()
        finally
          TestUtil.dropTable(con, "test")
          TestUtil.closeDB(con)
      finally TimeZone.setDefault(saveTZ)
    }
