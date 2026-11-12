package tests

import java.sql.{Connection, SQLException, Statement}
import java.util.Properties

import org.postgresql.PGProperty

/** Ported from pgjdbc's SocketTimeoutTest.java. */
class SocketTimeoutTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  test("socketTimeoutEnforcement - socket timeout causes connection close on long query".ignore) {
    val properties = new Properties()
    PGProperty.SOCKET_TIMEOUT.set(properties, 1)

    val conn = TestUtil.openDB(properties)
    var stmt: Statement = null
    try {
      stmt = conn.createStatement()
      stmt.execute("SELECT pg_sleep(2)")
      fail("Connection with socketTimeout did not throw expected exception")
    } catch {
      case e: SQLException =>
        assert(conn.isClosed(), "Connection should be closed after socket timeout")
    } finally {
      TestUtil.closeQuietly(stmt)
      TestUtil.closeDB(conn)
    }
  }

end SocketTimeoutTests
