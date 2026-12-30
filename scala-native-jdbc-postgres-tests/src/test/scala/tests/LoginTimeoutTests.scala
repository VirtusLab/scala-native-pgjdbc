/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.IOException
import java.net.{InetAddress, ServerSocket, Socket, UnknownHostException}
import java.sql.{Connection, DriverManager, SQLException}
import java.util.Properties

import org.postgresql.PGProperty

/**
 * Ported from pgjdbc's LoginTimeoutTest.java.
 * Tests login timeout behavior with various timeout values.
 */
class LoginTimeoutTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private def testWithLoginTimeout(value: String): Unit =
    val props = new Properties()
    PGProperty.LOGIN_TIMEOUT.set(props, value)
    val conn = TestUtil.openDB(props)
    try
      assert(conn.isValid(1),
        s"Connection should be valid when connecting with ${PGProperty.LOGIN_TIMEOUT.name()} = $value")
    finally
      TestUtil.closeDB(conn)

  test("intTimeout") {
    testWithLoginTimeout("10")
  }

  test("floatTimeout") {
    testWithLoginTimeout("10.0")
  }

  test("zeroTimeout") {
    testWithLoginTimeout("0")
  }

  test("negativeTimeout") {
    testWithLoginTimeout("-1")
  }

  test("badTimeout") {
    testWithLoginTimeout("zzzz")
  }

  /**
   * Helper that opens a server socket, accepts one connection, then sleeps
   * for 30 seconds doing nothing -- used to trigger a login timeout.
   */
  private class TimeoutHelper extends Runnable:
    private val listenSocket: ServerSocket =
      val localAddr =
        try
          InetAddress.getLocalHost
        catch
          case ex: UnknownHostException =>
            System.err.println(s"WARNING: Could not resolve local host name, trying 'localhost'. $ex")
            InetAddress.getByName("localhost")
      new ServerSocket(0, 1, localAddr)

    def getHost: String = listenSocket.getInetAddress.getHostAddress
    def getPort: Int = listenSocket.getLocalPort

    override def run(): Unit =
      try
        val newSocket = listenSocket.accept()
        try Thread.sleep(30000)
        catch case _: InterruptedException => ()
        newSocket.close()
      catch case _: IOException => ()

    def kill(): Unit =
      try listenSocket.close()
      catch case _: IOException => ()
  end TimeoutHelper

  test("timeoutOccurs") {
    // Spawn a helper thread to accept a connection and do nothing with it;
    // this should trigger a timeout.
    val helper = new TimeoutHelper()
    val thread = new Thread(helper, "timeout listen helper")
    thread.setDaemon(true)
    thread.start()

    try
      val url = s"jdbc:postgresql://${helper.getHost}:${helper.getPort}/dummy"
      val props = new Properties()
      props.setProperty("user", "dummy")
      props.setProperty("loginTimeout", "5")

      // This is a pretty crude check, but should help distinguish
      // "can't connect" from "timed out".
      val startTime = System.nanoTime()
      var conn: Connection = null
      try
        conn = DriverManager.getConnection(url, props)
        fail("connection was unexpectedly successful")
      catch
        case _: SQLException => // Expected
      finally
        if conn != null then conn.close()

      val endTime = System.nanoTime()
      assert(endTime > startTime + (2500L * 1e6).toLong,
        "Connection timed before 2500ms")
    finally
      helper.kill()
  }

end LoginTimeoutTests
