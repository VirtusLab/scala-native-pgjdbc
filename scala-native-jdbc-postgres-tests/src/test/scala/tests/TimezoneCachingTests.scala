/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

/** Ported from pgjdbc's TimezoneCachingTest.java. */

import java.sql.{BatchUpdateException, Connection, Date, PreparedStatement, ResultSet, SQLException, Statement, Time, Timestamp, Types}
import java.util.{Calendar, GregorianCalendar, TimeZone}
import org.postgresql.core.BaseConnection
import org.postgresql.jdbc.TimestampUtils

class TimezoneCachingTests extends BaseTest:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val fixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ => {
      val c = TestUtil.openDB()
      val timestampUtils = c.asInstanceOf[BaseConnection].getTimestampUtils()
      assume(!timestampUtils.hasFastDefaultTimeZone(),
        "If connection has fast access to TimeZone.getDefault, then no cache is needed")
      TestUtil.createTable(c, "testtz", "col1 INTEGER, col2 TIMESTAMP")
      c
    },
    teardown = c => {
      TestUtil.dropTable(c, "testtz")
      TestUtil.closeDB(c)
    }
  )

  /**
   * Gets the cached timezone from a PreparedStatement or ResultSet via reflection.
   * Returns null if the field does not exist or is not accessible.
   */
  private def getTimeZoneCache(obj: Any): TimeZone | Null =
    // pgjdbc reads the private field through reflection; Scala Native has none, see PlatformTestAccess.
    PlatformTestAccess.timeZoneCache(obj)

  /**
   * Helper to verify a timestamp stored in testtz matches expectations when read back
   * using a specific timezone.
   */
  private def checkTimestamp(checkText: String, stmt: Statement, ts: Timestamp, tz: TimeZone): Unit =
    val prevTz = TimeZone.getDefault
    TimeZone.setDefault(tz)
    val rs = stmt.executeQuery("SELECT col2 FROM testtz")
    rs.next()
    val dbTs = rs.getTimestamp(1)
    rs.close()
    TimeZone.setDefault(prevTz)
    assertEquals(dbTs, ts, checkText)

  // --- Test: PreparedStatement cached timezone instance ---

  fixture.test("PreparedStatement - cached timezone instance is set/cleared as expected") { con =>
    @SuppressWarnings(Array("deprecation"))
    val ts = new Timestamp(2016 - 1900, 0, 31, 0, 0, 0, 0)
    @SuppressWarnings(Array("deprecation"))
    val date = new Date(2016 - 1900, 0, 31)
    val time = new Time(System.currentTimeMillis())
    val tz = TimeZone.getDefault
    var pstmt: PreparedStatement | Null = null
    try
      pstmt = con.prepareStatement("INSERT INTO testtz VALUES (?,?)")
      assert(getTimeZoneCache(pstmt) == null, "Cache never initialized: must be null")
      pstmt.nn.setInt(1, 1)
      assert(getTimeZoneCache(pstmt) == null, "Cache never initialized: must be null")
      pstmt.nn.setTimestamp(2, ts)
      assertEquals(getTimeZoneCache(pstmt), tz, "Cache initialized by setTimestamp(xx): must not be null")
      pstmt.nn.addBatch()
      assertEquals(getTimeZoneCache(pstmt), tz, "Cache was initialized, addBatch does not change that: must not be null")
      pstmt.nn.setInt(1, 2)
      pstmt.nn.setNull(2, Types.DATE)
      assertEquals(getTimeZoneCache(pstmt), tz, "Cache was initialized, setNull does not change that: must not be null")
      pstmt.nn.addBatch()
      assertEquals(getTimeZoneCache(pstmt), tz, "Cache was initialized, addBatch does not change that: must not be null")
      pstmt.nn.executeBatch()
      assert(getTimeZoneCache(pstmt) == null, "Cache reset by executeBatch(): must be null")
      pstmt.nn.setInt(1, 3)
      assert(getTimeZoneCache(pstmt) == null, "Cache not initialized: must be null")
      pstmt.nn.setInt(1, 4)
      pstmt.nn.setNull(2, Types.DATE)
      assert(getTimeZoneCache(pstmt) == null, "Cache was not initialized, setNull does not change that: must be null")
      pstmt.nn.setTimestamp(2, ts)
      assertEquals(getTimeZoneCache(pstmt), tz, "Cache initialized by setTimestamp(xx): must not be null")
      pstmt.nn.clearParameters()
      assertEquals(getTimeZoneCache(pstmt), tz, "Cache was initialized, clearParameters does not change that: must not be null")
      pstmt.nn.setInt(1, 5)
      pstmt.nn.setTimestamp(2, ts)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      pstmt.nn.close()

      pstmt = con.prepareStatement("UPDATE testtz SET col2 = ? WHERE col1 = 1")
      assert(getTimeZoneCache(pstmt) == null, "Cache not initialized: must be null")
      pstmt.nn.setDate(1, date)
      assertEquals(getTimeZoneCache(pstmt), tz, "Cache initialized by setDate(xx): must not be null")
      pstmt.nn.execute()
      assert(getTimeZoneCache(pstmt) == null, "Cache reset by execute(): must be null")
      pstmt.nn.setDate(1, date)
      assertEquals(getTimeZoneCache(pstmt), tz, "Cache initialized by setDate(xx): must not be null")
      pstmt.nn.executeUpdate()
      assert(getTimeZoneCache(pstmt) == null, "Cache reset by executeUpdate(): must be null")
      pstmt.nn.setTime(1, time)
      assertEquals(getTimeZoneCache(pstmt), tz, "Cache initialized by setTime(xx): must not be null")
      pstmt.nn.close()

      pstmt = con.prepareStatement("SELECT * FROM testtz WHERE col2 = ?")
      pstmt.nn.setDate(1, date)
      assertEquals(getTimeZoneCache(pstmt), tz, "Cache initialized by setDate(xx): must not be null")
      pstmt.nn.executeQuery()
      assert(getTimeZoneCache(pstmt) == null, "Cache reset by executeQuery(): must be null")
    finally
      TestUtil.closeQuietly(pstmt)
  }

  // --- Test: PreparedStatement cached timezone usage ---

  fixture.test("PreparedStatement - cached timezone is used correctly") { con =>
    @SuppressWarnings(Array("deprecation"))
    val ts = new Timestamp(2016 - 1900, 0, 31, 0, 0, 0, 0)
    var stmt: Statement | Null = null
    var pstmt: PreparedStatement | Null = null
    val tz1 = TimeZone.getTimeZone("GMT+8:00")
    val tz2 = TimeZone.getTimeZone("GMT-2:00")
    val tz3 = TimeZone.getTimeZone("UTC+2")
    val tz4 = TimeZone.getTimeZone("UTC+3")
    val c3 = new GregorianCalendar(tz3)
    val c4 = new GregorianCalendar(tz4)
    try
      stmt = con.createStatement()
      TimeZone.setDefault(tz1)
      pstmt = con.prepareStatement("INSERT INTO testtz VALUES(1, ?)")
      pstmt.nn.setTimestamp(1, ts)
      pstmt.nn.executeUpdate()
      checkTimestamp("Default is tz2, was saved as tz1, expecting tz1", stmt.nn, ts, tz1)
      pstmt.nn.close()

      pstmt = con.prepareStatement("UPDATE testtz SET col2 = ? WHERE col1 = ?")
      pstmt.nn.setTimestamp(1, ts)
      TimeZone.setDefault(tz2)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      checkTimestamp("Default is tz2, but was saved as tz1, expecting tz1", stmt.nn, ts, tz1)

      pstmt.nn.setTimestamp(1, ts)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      checkTimestamp("Default is tz2, was saved as tz2, expecting tz2", stmt.nn, ts, tz2)

      pstmt.nn.setTimestamp(1, ts)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.clearParameters()
      TimeZone.setDefault(tz1)
      pstmt.nn.setTimestamp(1, ts)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      checkTimestamp(
        "Default is tz1, but was first saved as tz2, next save used tz2 cache, expecting tz2",
        stmt.nn, ts, tz2)

      pstmt.nn.setTimestamp(1, ts, c3)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      checkTimestamp("Explicit use of tz3, expecting tz3", stmt.nn, ts, tz3)

      pstmt.nn.setTimestamp(1, ts, c3)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.setTimestamp(1, ts, c4)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      checkTimestamp("Last set explicitly used tz4, expecting tz4", stmt.nn, ts, tz4)

      pstmt.nn.setTimestamp(1, ts, c3)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.setTimestamp(1, ts)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.setTimestamp(1, ts, c4)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      checkTimestamp("Last set explicitly used tz4, expecting tz4", stmt.nn, ts, tz4)

      pstmt.nn.setTimestamp(1, ts, c3)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.setTimestamp(1, ts)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      checkTimestamp(
        "Default is tz1, was first saved as tz1, last save used tz1 cache, expecting tz1",
        stmt.nn, ts, tz1)

      pstmt.nn.setTimestamp(1, ts)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.setTimestamp(1, ts, c4)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.setTimestamp(1, ts)
      pstmt.nn.setInt(2, 1)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      checkTimestamp(
        "Default is tz1, was first saved as tz1, last save used tz1 cache, expecting tz1",
        stmt.nn, ts, tz1)
    catch
      case ex: BatchUpdateException =>
        val nextException = ex.getNextException
        nextException.printStackTrace()
    finally
      TimeZone.setDefault(null)
      TestUtil.closeQuietly(pstmt)
      TestUtil.closeQuietly(stmt)
  }

  // --- Test: ResultSet cached timezone instance ---

  fixture.test("ResultSet - cached timezone instance is set/cleared as expected") { con =>
    @SuppressWarnings(Array("deprecation"))
    val ts = new Timestamp(2016 - 1900, 0, 31, 0, 0, 0, 0)
    val tz = TimeZone.getDefault
    var stmt: Statement | Null = null
    var pstmt: PreparedStatement | Null = null
    var rs: ResultSet | Null = null
    try
      pstmt = con.prepareStatement("INSERT INTO testtz VALUES (?,?)")
      pstmt.nn.setInt(1, 1)
      pstmt.nn.setTimestamp(2, ts)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      stmt = con.createStatement()

      rs = stmt.nn.executeQuery("SELECT col1, col2 FROM testtz")
      rs.nn.next()
      assert(getTimeZoneCache(rs) == null, "Cache never initialized: must be null")
      rs.nn.getInt(1)
      assert(getTimeZoneCache(rs) == null, "Cache never initialized: must be null")
      rs.nn.getTimestamp(2)
      assertEquals(getTimeZoneCache(rs), tz, "Cache initialized by getTimestamp(x): must not be null")
      rs.nn.close()

      rs = stmt.nn.executeQuery("SELECT col1, col2 FROM testtz")
      rs.nn.next()
      rs.nn.getInt(1)
      assert(getTimeZoneCache(rs) == null, "Cache never initialized: must be null")
      rs.nn.getObject(2)
      assertEquals(getTimeZoneCache(rs), tz, "Cache initialized by getObject(x) on a DATE column: must not be null")
      rs.nn.close()

      rs = stmt.nn.executeQuery("SELECT col1, col2 FROM testtz")
      rs.nn.next()
      assert(getTimeZoneCache(rs) == null, "Cache should NOT be set")
      rs.nn.getInt(1)
      assert(getTimeZoneCache(rs) == null, "Cache never initialized: must be null")
      rs.nn.getDate(2)
      assertEquals(getTimeZoneCache(rs), tz, "Cache initialized by getDate(x): must not be null")
      rs.nn.close()
    finally
      TestUtil.closeQuietly(rs)
      TestUtil.closeQuietly(pstmt)
      TestUtil.closeQuietly(stmt)
  }

  // --- Test: ResultSet cached timezone usage ---

  fixture.test("ResultSet - cached timezone is used correctly") { con =>
    var stmt: Statement | Null = null
    var pstmt: PreparedStatement | Null = null
    var rs: ResultSet | Null = null
    val tz1 = TimeZone.getTimeZone("GMT+8:00")
    val tz2 = TimeZone.getTimeZone("GMT-2:00") // 10 hour difference
    @SuppressWarnings(Array("deprecation"))
    val ts1 = new Timestamp(2016 - 1900, 0, 31, 3, 0, 0, 0)
    @SuppressWarnings(Array("deprecation"))
    val ts2 = new Timestamp(2016 - 1900, 0, 31, 13, 0, 0, 0) // 10 hour difference
    val c1 = new GregorianCalendar(tz1)
    val c2 = new GregorianCalendar(tz2)
    try
      TimeZone.setDefault(tz1)
      pstmt = con.prepareStatement("INSERT INTO testtz VALUES (?,?)")
      pstmt.nn.setInt(1, 1)
      // We are in tz1, so timestamp added as tz1.
      pstmt.nn.setTimestamp(2, ts1)
      pstmt.nn.addBatch()
      pstmt.nn.executeBatch()
      stmt = con.createStatement()

      rs = stmt.nn.executeQuery("SELECT col1, col2 FROM testtz")
      rs.nn.next()
      rs.nn.getInt(1)
      assertEquals(rs.nn.getTimestamp(2), ts1,
        "Current TZ is tz1, empty cache to be initialized to tz1 => retrieve in tz1, timestamps must be equal")
      rs.nn.close()

      rs = stmt.nn.executeQuery("SELECT col1, col2 FROM testtz")
      rs.nn.next()
      rs.nn.getInt(1)
      TimeZone.setDefault(tz2)
      assertEquals(rs.nn.getTimestamp(2), ts2,
        "Current TZ is tz2, empty cache to be initialized to tz2 => retrieve in tz2, timestamps cannot be equal")
      assertEquals(rs.nn.getTimestamp(2, c1), ts1,
        "Explicit tz1 calendar, so timestamps must be equal")
      assertEquals(rs.nn.getTimestamp(2), ts2,
        "Cache was initialized to tz2, so timestamps cannot be equal")
      TimeZone.setDefault(tz1)
      assertEquals(rs.nn.getTimestamp(2), ts2,
        "Cache was initialized to tz2, so timestamps cannot be equal")
      rs.nn.close()

      rs = stmt.nn.executeQuery("SELECT col1, col2 FROM testtz")
      rs.nn.next()
      rs.nn.getInt(1)
      assertEquals(rs.nn.getTimestamp(2, c2), ts2,
        "Explicit tz2 calendar, so timestamps cannot be equal")
      assertEquals(rs.nn.getTimestamp(2), ts1,
        "Current TZ is tz1, empty cache to be initialized to tz1 => retrieve in tz1, timestamps must be equal")
      assertEquals(rs.nn.getTimestamp(2, c2), ts2,
        "Explicit tz2 calendar, so timestamps cannot be equal")
      assertEquals(rs.nn.getTimestamp(2, c1), ts1,
        "Explicit tz2 calendar, so timestamps must be equal")
      rs.nn.close()
    finally
      TimeZone.setDefault(null)
      TestUtil.closeQuietly(rs)
      TestUtil.closeQuietly(pstmt)
      TestUtil.closeQuietly(stmt)
  }

  // Scala Native: not in pgjdbc. The result set keeps the default zone twice, see PgResultSet.applicationTimeZone.
  fixture.test("ResultSet - getObject(Calendar) keeps the default zone of the first read") { con =>
    val prevTz = TimeZone.getDefault
    try
      Seq("timestamp '2005-07-01 12:00:00'", "timestamptz '2005-07-01 12:00:00+02'").foreach { value =>
        Seq(true, false).foreach { readFirst =>
          val clue = s"$value, readFirst=$readFirst"
          TimeZone.setDefault(TimeZone.getTimeZone("Europe/Warsaw"))
          val rs = con.createStatement().executeQuery(s"SELECT $value")
          assert(rs.next())
          def check(): Unit =
            val cal = rs.getObject(1, classOf[Calendar])
            assertEquals(cal.getTimeZone.getID, "Europe/Warsaw", clue)
            assertEquals(cal.get(Calendar.HOUR_OF_DAY), 12, clue)
            assertEquals(cal.getTimeInMillis, 1120212000000L, clue)
          if readFirst then assertEquals(rs.getTimestamp(1).getTime, 1120212000000L, clue) else check()
          TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
          check()
          rs.close()
        }
      }
    finally TimeZone.setDefault(prevTz)
  }
