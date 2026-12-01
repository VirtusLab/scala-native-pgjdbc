/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, DriverManager}

/** Ported from pgjdbc's org.postgresql.test.jre8.core.SocksProxyTest.java.
  *
  * @author
  *   Joe Kutner on 10/9/17. Twitter: @codefinger
  */
class SocksProxyTests extends munit.FunSuite:
  // pgjdbc: no timeout. 30s is munit's default, stated explicitly so a connect that does go through the
  // fake SOCKS proxy fails the test instead of hanging.
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  override def afterEach(context: AfterEach): Unit =
    System.clearProperty("socksProxyHost")
    System.clearProperty("socksProxyPort")
    System.clearProperty("socksNonProxyHosts")

  /** Tests the connect method by connecting to the test database. */
  test("connectWithSocksNonProxyHost") {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    System.setProperty("socksProxyPort", "9999")
    System.setProperty("socksNonProxyHosts", TestUtil.getServer())

    TestUtil.initDriver() // Set up log levels, etc.

    val con: Connection =
      DriverManager.getConnection(TestUtil.getURL(), TestUtil.getUser(), TestUtil.getPassword())

    assert(con != null)
    con.close()
  }

end SocksProxyTests
