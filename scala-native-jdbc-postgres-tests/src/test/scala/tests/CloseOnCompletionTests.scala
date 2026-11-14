package tests

import java.sql.*
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's CloseOnCompletionTest.java (jdbc4/jdbc41).
 */
class CloseOnCompletionTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val connFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ => {
      val c = TestUtil.openDB()
      TestUtil.createTable(c, "table1", "id integer")
      c
    },
    teardown = c => {
      TestUtil.dropTable(c, "table1")
      TestUtil.closeDB(c)
    }
  )

  connFixture.test("withoutCloseOnCompletion".ignore) { conn =>
    val stmt = conn.createStatement()
    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "*"))
    rs.close()
    assert(!stmt.isClosed())
  }

  connFixture.test("singleResultSet".ignore) { conn =>
    val stmt = conn.createStatement()
    stmt.closeOnCompletion()
    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "*"))
    rs.close()
    assert(stmt.isClosed())
  }

  connFixture.test("multipleResultSet".ignore) { conn =>
    val stmt = conn.createStatement()
    stmt.closeOnCompletion()
    stmt.execute(
      TestUtil.selectSQL("table1", "*") + ";" +
      TestUtil.selectSQL("table1", "*") + ";"
    )
    var rs = stmt.getResultSet()
    rs.close()
    assert(!stmt.isClosed())
    stmt.getMoreResults()
    rs = stmt.getResultSet()
    rs.close()
    assert(stmt.isClosed())
  }

  connFixture.test("noResultSet".ignore) { conn =>
    val stmt = conn.createStatement()
    stmt.closeOnCompletion()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "1"))
    assert(!stmt.isClosed())
  }

  connFixture.test("executeTwice".ignore) { conn =>
    val s = conn.prepareStatement("SELECT 1")
    s.executeQuery()
    s.executeQuery()
  }

  connFixture.test("closeOnCompletionExecuteTwice".ignore) { conn =>
    val s = conn.prepareStatement("SELECT 1")
    s.closeOnCompletion()
    s.executeQuery()
    try
      s.executeQuery()
    catch
      case ex: SQLException =>
        assertEquals(ex.getSQLState(), PSQLState.OBJECT_NOT_IN_STATE.getState())
  }
