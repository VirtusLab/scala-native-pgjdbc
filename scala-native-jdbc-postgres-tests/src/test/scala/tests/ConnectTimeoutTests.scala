/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.net.{NoRouteToHostException, SocketTimeoutException}
import java.sql.{DriverManager, SQLException}
import java.util.Properties

import org.postgresql.PGProperty

/**
 * Ported from pgjdbc's ConnectTimeoutTest.java.
 * Tests connection timeout using an unreachable IP. No database needed.
 */
class ConnectTimeoutTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  // The IP below is non-routable (see http://stackoverflow.com/a/904609/1261287)
  private val UNREACHABLE_HOST = "10.255.255.1"
  private val UNREACHABLE_URL = s"jdbc:postgresql://$UNREACHABLE_HOST:5432/test"
  private val CONNECT_TIMEOUT = 5

  test("timeout") {
    // Ensure the driver is loaded
    Class.forName("org.postgresql.Driver")

    val props = new Properties()
    PGProperty.USER.set(props, TestUtil.getUser())
    PGProperty.PASSWORD.set(props, TestUtil.getPassword())
    PGProperty.CONNECT_TIMEOUT.set(props, CONNECT_TIMEOUT)

    val startTime = System.currentTimeMillis()
    try
      DriverManager.getConnection(UNREACHABLE_URL, props)
      fail("SQLException expected")
    catch
      case e: SQLException =>
        val interval = System.currentTimeMillis() - startTime
        val connectTimeoutMillis = CONNECT_TIMEOUT * 1000L
        val maxDeviation = connectTimeoutMillis / 10

        // If the platform fast-fails the unroutable address, skip
        e.getCause match
          case _: NoRouteToHostException if interval < connectTimeoutMillis =>
            assume(false,
              s"Host fast-failed connection to unreachable address $UNREACHABLE_HOST after ${interval}ms, " +
                "before timeout should have triggered.")
          case _ => ()

        assert(e.getCause.isInstanceOf[SocketTimeoutException],
          s"Unexpected $e with cause ${e.getCause}")
        // check that it was not a default system timeout
        assert(Math.abs(interval - connectTimeoutMillis) < maxDeviation,
          s"Expected interval ~${connectTimeoutMillis}ms but was ${interval}ms")
  }

end ConnectTimeoutTests
