package tests

import java.sql.*

class SmokeTest extends BaseTest:
  test("raw stmt.executeQuery directly") {
    val c = DriverManager.getConnection(
      TestUtil.getURL(),
      TestUtil.getUser(),
      TestUtil.getPassword()
    )
    val stmt = c.createStatement()
    val rs = stmt.executeQuery("SELECT 1 AS one")
    assert(rs.next())
    assertEquals(rs.getInt(1), 1)
    stmt.close()
    c.close()
  }

  conn.test("can connect and execute a simple query") { c =>
    val stmt = c.createStatement()
    val rs = stmt.executeQuery("SELECT 1 AS one")
    assert(rs.next())
    assertEquals(rs.getInt("one"), 1)
    stmt.close()
  }

  conn.test("createTable and dropTable helpers work") { c =>
    TestUtil.createTable(c, "smoke_test", "id SERIAL PRIMARY KEY, name TEXT")
    val stmt = c.createStatement()
    stmt.executeUpdate("INSERT INTO smoke_test (name) VALUES ('hello')")
    val rs = stmt.executeQuery("SELECT name FROM smoke_test")
    assert(rs.next())
    assertEquals(rs.getString("name"), "hello")
    stmt.close()
    TestUtil.dropTable(c, "smoke_test")
  }
