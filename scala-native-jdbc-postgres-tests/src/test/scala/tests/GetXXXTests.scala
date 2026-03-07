package tests

import java.sql.*
import java.util.{Calendar, HashMap}
import org.postgresql.util.PGInterval

/**
 * Ported from pgjdbc's GetXXXTest.java.
 *
 * Tests getObject/getString for interval types (timestamp differences).
 */
class GetXXXTests extends BaseTest:

  private val tableName = "test_interval"

  private val tableFixture = FunFixture[(Connection, Statement)](
    setup = { _ =>
      val c = TestUtil.openDB()
      val stmt = c.createStatement()
      stmt.executeUpdate(
        s"CREATE TEMP TABLE $tableName (initial timestamp with time zone, final_ timestamp with time zone)"
      )
      val pstmt = c.prepareStatement(s"INSERT INTO $tableName VALUES (?, ?)")
      val cal = Calendar.getInstance()
      cal.add(Calendar.DAY_OF_YEAR, -1)
      pstmt.setTimestamp(1, new Timestamp(cal.getTime().getTime()))
      pstmt.setTimestamp(2, new Timestamp(System.currentTimeMillis()))
      assertEquals(1, pstmt.executeUpdate())
      pstmt.close()
      (c, stmt)
    },
    teardown = { case (c, stmt) =>
      stmt.close()
      TestUtil.closeDB(c)
    }
  )

  tableFixture.test("getObject returns non-null interval".ignore) { case (c, _) =>
    val stmt = c.createStatement()
    val rs = stmt.executeQuery(s"SELECT (final_-initial) AS diff FROM $tableName")
    while rs.next() do
      val str = rs.getString(1)
      assertNotEquals(str, null)

      val obj = rs.getObject(1)
      assertNotEquals(obj, null)
    rs.close()
    stmt.close()
  }

  tableFixture.test("getUDT".ignore) { case (c, _) =>
    val stmt = c.createStatement()
    val rs = stmt.executeQuery(s"SELECT (final_-initial) AS diff FROM $tableName")
    while rs.next() do
      // make this return a PGobject
      val obj = rs.getObject(1, new HashMap[String, Class[?]]())

      // it should be an instance of PGInterval
      assert(obj.isInstanceOf[PGInterval])
    rs.close()
    stmt.close()
  }
