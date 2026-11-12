package tests

import java.sql.*
import java.util.{Calendar, TimeZone}

/** Ported from pgjdbc's TimeTest.java.
  *
  * Tests time type handling via ResultSet and PreparedStatement.
  */
class TimeTests extends BaseTest:

  private def extractMillis(time: Long): Long =
    if time >= 0 then time % 1000 else time % 1000 + 1000

  private def makeTime(h: Int, m: Int, s: Int): Time =
    Time.valueOf(
      s"${TestUtil.fix(h, 2)}:${TestUtil.fix(m, 2)}:${TestUtil.fix(s, 2)}"
    )

  private val tableFixture = FunFixture[Connection](
    setup = { _ =>
      val c = TestUtil.openDB()
      TestUtil.createTempTable(c, "testtime", "tm time, tz time with time zone")
      c
    },
    teardown = { c =>
      TestUtil.dropTable(c, "testtime")
      TestUtil.closeDB(c)
    }
  )

  /** Helper — verifies expected time values in the db. If testSetTime is true,
    * checks extra TZ rows.
    */
  private def timeTest(con: Connection, testSetTime: Boolean): Unit =
    val st = con.createStatement()
    val rs = st.executeQuery(TestUtil.selectSQL("testtime", "tm"))
    assertNotEquals(rs, null)

    assert(rs.next())
    var t = rs.getTime(1)
    assertNotEquals(t, null)
    assertEquals(makeTime(1, 2, 3), t)

    assert(rs.next())
    t = rs.getTime(1)
    assertNotEquals(t, null)
    assertEquals(makeTime(23, 59, 59), t)

    assert(rs.next())
    t = rs.getTime(1)
    assertNotEquals(t, null)
    assertEquals(makeTime(12, 0, 0), t)

    assert(rs.next())
    t = rs.getTime(1)
    assertNotEquals(t, null)
    assertEquals(makeTime(5, 15, 21), t)

    assert(rs.next())
    t = rs.getTime(1)
    assertNotEquals(t, null)
    assertEquals(makeTime(16, 21, 51), t)

    assert(rs.next())
    t = rs.getTime(1)
    assertNotEquals(t, null)
    assertEquals(makeTime(12, 15, 12), t)

    assert(rs.next())
    t = rs.getTime(1)
    assertNotEquals(t, null)
    assertEquals(makeTime(22, 12, 1), t)

    assert(rs.next())
    t = rs.getTime(1)
    assertNotEquals(t, null)
    assertEquals(makeTime(8, 46, 44), t)

    if testSetTime then
      assert(rs.next())
      t = rs.getTime(1)
      assertNotEquals(t, null)
      var tmpTime = Time.valueOf("05:01:02")
      val localOffset1 =
        Calendar.getInstance().getTimeZone.getOffset(tmpTime.getTime)
      val timeOffset1 = 3 * 60 * 60 * 1000
      tmpTime.setTime(tmpTime.getTime + timeOffset1 + localOffset1)
      assertEquals(
        makeTime(tmpTime.getHours, tmpTime.getMinutes, tmpTime.getSeconds),
        t
      )

      assert(rs.next())
      t = rs.getTime(1)
      assertNotEquals(t, null)
      tmpTime = Time.valueOf("23:59:59")
      val localOffset2 =
        Calendar.getInstance().getTimeZone.getOffset(tmpTime.getTime)
      val timeOffset2 = -11 * 60 * 60 * 1000
      tmpTime.setTime(tmpTime.getTime + timeOffset2 + localOffset2)
      assertEquals(
        makeTime(tmpTime.getHours, tmpTime.getMinutes, tmpTime.getSeconds),
        t
      )

    assert(!rs.next())

    rs.close()

  tableFixture.test("getTimeZone") { con =>
    val midnight = new Time(0, 0, 0)
    val stmt = con.createStatement()
    val cal = Calendar.getInstance()
    cal.setTimeZone(TimeZone.getTimeZone("GMT"))

    val localOffset =
      Calendar.getInstance().getTimeZone.getOffset(midnight.getTime)

    assertEquals(
      1,
      stmt.executeUpdate(
        TestUtil.insertSQL("testtime", "'00:00:00','00:00:00'")
      )
    )
    assertEquals(
      1,
      stmt.executeUpdate(
        TestUtil.insertSQL("testtime", "'00:00:00.1','00:00:00.01'")
      )
    )
    assertEquals(
      1,
      stmt.executeUpdate(
        TestUtil.insertSQL(
          "testtime",
          "CAST(CAST(now() AS timestamp without time zone) AS time),now()"
        )
      )
    )

    val rs = stmt.executeQuery(TestUtil.selectSQL("testtime", "tm,tz"))
    assertNotEquals(rs, null)
    assert(rs.next())

    var time = rs.getTime(1)
    var timestamp = rs.getTimestamp(1)
    assertNotEquals(timestamp, null)

    var timestamptz = rs.getTimestamp(2)
    assertNotEquals(timestamptz, null)

    assertEquals(midnight, time)

    time = rs.getTime(1, cal)
    assertEquals(midnight.getTime, time.getTime - localOffset)

    assert(rs.next())

    time = rs.getTime(1)
    assertNotEquals(time, null)
    assertEquals(100L, extractMillis(time.getTime))
    timestamp = rs.getTimestamp(1)
    assertNotEquals(timestamp, null)

    assertEquals(100L, extractMillis(timestamp.getTime))

    assertEquals(100000000, timestamp.getNanos)

    val timetz = rs.getTime(2)
    assertNotEquals(timetz, null)
    assertEquals(10L, extractMillis(timetz.getTime))
    timestamptz = rs.getTimestamp(2)
    assertNotEquals(timestamptz, null)
    assertEquals(10L, extractMillis(timestamptz.getTime))

    assertEquals(10000000, timestamptz.getNanos)

    assert(rs.next())

    time = rs.getTime(1)
    assertNotEquals(time, null)
    timestamp = rs.getTimestamp(1)
    assertNotEquals(timestamp, null)

    val timetz2 = rs.getTime(2)
    assertNotEquals(timetz2, null)
    timestamptz = rs.getTimestamp(2)
    assertNotEquals(timestamptz, null)

    rs.close()
    stmt.close()
  }

  tableFixture.test("getTime") { con =>
    val stmt = con.createStatement()

    assertEquals(
      1,
      stmt.executeUpdate(TestUtil.insertSQL("testtime", "'01:02:03'"))
    )
    assertEquals(
      1,
      stmt.executeUpdate(TestUtil.insertSQL("testtime", "'23:59:59'"))
    )
    assertEquals(
      1,
      stmt.executeUpdate(TestUtil.insertSQL("testtime", "'12:00:00'"))
    )
    assertEquals(
      1,
      stmt.executeUpdate(TestUtil.insertSQL("testtime", "'05:15:21'"))
    )
    assertEquals(
      1,
      stmt.executeUpdate(TestUtil.insertSQL("testtime", "'16:21:51'"))
    )
    assertEquals(
      1,
      stmt.executeUpdate(TestUtil.insertSQL("testtime", "'12:15:12'"))
    )
    assertEquals(
      1,
      stmt.executeUpdate(TestUtil.insertSQL("testtime", "'22:12:01'"))
    )
    assertEquals(
      1,
      stmt.executeUpdate(TestUtil.insertSQL("testtime", "'08:46:44'"))
    )

    timeTest(con, testSetTime = false)

    assertEquals(8, stmt.executeUpdate("DELETE FROM testtime"))
    stmt.close()
  }

  tableFixture.test("setTime") { con =>
    val ps = con.prepareStatement(TestUtil.insertSQL("testtime", "?"))
    val stmt = con.createStatement()

    ps.setTime(1, makeTime(1, 2, 3))
    assertEquals(1, ps.executeUpdate())

    ps.setTime(1, makeTime(23, 59, 59))
    assertEquals(1, ps.executeUpdate())

    ps.setObject(1, Time.valueOf("12:00:00"), Types.TIME)
    assertEquals(1, ps.executeUpdate())

    ps.setObject(1, Time.valueOf("05:15:21"), Types.TIME)
    assertEquals(1, ps.executeUpdate())

    ps.setObject(1, Time.valueOf("16:21:51"), Types.TIME)
    assertEquals(1, ps.executeUpdate())

    ps.setObject(1, Time.valueOf("12:15:12"), Types.TIME)
    assertEquals(1, ps.executeUpdate())

    ps.setObject(1, "22:12:1", Types.TIME)
    assertEquals(1, ps.executeUpdate())

    ps.setObject(1, "8:46:44", Types.TIME)
    assertEquals(1, ps.executeUpdate())

    ps.setObject(1, "5:1:2-03", Types.TIME)
    assertEquals(1, ps.executeUpdate())

    ps.setObject(1, "23:59:59+11", Types.TIME)
    assertEquals(1, ps.executeUpdate())

    timeTest(con, testSetTime = true)

    assertEquals(10, stmt.executeUpdate("DELETE FROM testtime"))
    stmt.close()
    ps.close()
  }
