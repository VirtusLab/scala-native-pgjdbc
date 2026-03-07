package tests

import java.sql.*
import java.util.concurrent.TimeUnit

class NetworkTimeoutTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  test("setNetworkTimeout".ignore) {
    val conn = TestUtil.openDB()
    try
      conn.setNetworkTimeout(null, 0)
    finally
      TestUtil.closeDB(conn)
  }

  test("setNetworkTimeoutInvalid".ignore) {
    val conn = TestUtil.openDB()
    try
      intercept[SQLException] {
        conn.setNetworkTimeout(null, -1)
      }
    finally
      TestUtil.closeDB(conn)
  }

  test("setNetworkTimeoutValid".ignore) {
    val conn = TestUtil.openDB()
    try
      conn.setNetworkTimeout(null, TimeUnit.SECONDS.toMillis(5).toInt)
      assertEquals(conn.getNetworkTimeout().toLong, TimeUnit.SECONDS.toMillis(5))
    finally
      TestUtil.closeDB(conn)
  }

  test("setNetworkTimeoutEnforcement".ignore) {
    val conn = TestUtil.openDB()
    var stmt: Statement = null
    try
      conn.setNetworkTimeout(null, TimeUnit.SECONDS.toMillis(1).toInt)
      stmt = conn.createStatement()
      intercept[SQLException] {
        stmt.execute("SELECT pg_sleep(2)")
      }
      assert(conn.isClosed())
    finally
      TestUtil.closeQuietly(stmt)
      TestUtil.closeDB(conn)
  }
