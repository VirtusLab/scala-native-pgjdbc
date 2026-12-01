/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, SQLException, Statement}
import java.util.Properties

import org.postgresql.PGProperty

/** Ported from pgjdbc's SocketTimeoutTest.java. */
class SocketTimeoutTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  test("socketTimeoutEnforcement - socket timeout causes connection close on long query") {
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
