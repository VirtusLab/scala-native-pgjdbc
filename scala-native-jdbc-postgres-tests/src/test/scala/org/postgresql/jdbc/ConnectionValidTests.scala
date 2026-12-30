/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion

import tests.TestUtil

import java.io.{InputStream, OutputStream}
import java.net.{ServerSocket, Socket}
import java.sql.Connection
import java.util.Properties
import java.util.concurrent.{Callable, ExecutorService, Executors, Future, TimeUnit}

/**
 * Ported from pgjdbc's jdbc/ConnectionValidTest.java.
 *
 * pgjdbc uses its own forwarder (ConnectionBreaker, a private class of the test), not
 * StrangeProxyServer, so it is ported here as well. Note that it listens on the fixed port 9009.
 */
// @DisabledIfServerVersionBelow("9.4")
class ConnectionValidTests extends munit.FunSuite:

  // pgjdbc: @Timeout(30) on the isValid method; it is the only test, so the suite-wide munitTimeout is equivalent.
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private case class Fixture(connection: Connection, connectionBreaker: ConnectionBreaker)

  private val fixture = FunFixture[Fixture](
    setup = _ =>
      // pgjdbc: @DisabledIfServerVersionBelow("9.4") on the class; munit has no such annotation, so it is an
      // assumption checked before the forwarder is started.
      TestUtil.assumeHaveMinimumServerVersion(ServerVersion.v9_4)
      val props = new Properties()
      val connectionBreaker = new ConnectionBreaker(
        TestUtil.getServer(),
        // TestUtil.getPort() returns the port as a String in this project (pgjdbc's returns int).
        TestUtil.getPort().toInt)
      connectionBreaker.acceptAsyncConnection()

      TestUtil.setTestUrlProperty(props, PGProperty.PG_HOST, connectionBreaker.getListenHost())
      TestUtil.setTestUrlProperty(props, PGProperty.PG_PORT, String.valueOf(connectionBreaker.getListenPort()))

      val connection = TestUtil.openDB(props)
      Fixture(connection, connectionBreaker)
    ,
    teardown = f =>
      f.connectionBreaker.close()
      f.connection.close()
  )

  /**
   * Tests if a connection is valid within 5 seconds.
   */
  fixture.test("isValid") { f =>
    f.connectionBreaker.breakConnection()
    val result = f.connection.isValid(5)

    assertEquals(result, false, "Is connection valid?")
  }

  // pgjdbc: a private static nested class; here a private inner class of the suite (no behavioural difference).
  private final class ConnectionBreaker(pgServer: String, pgPort: Int):

    /**
     * Constructor of the forwarder for the PostgreSQL server.
     *
     * @param pgServer   The PostgreSQL server address.
     * @param pgPort     The PostgreSQL server port.
     */
    private val workers: ExecutorService = Executors.newCachedThreadPool()

    private val internalServer: ServerSocket = new ServerSocket(9009)

    private val pgSocket: Socket = new Socket(pgServer, pgPort)

    // pgjdbc names this field breakConnection; Scala cannot have a field and a method with the same name.
    @volatile private var breakConnectionFlag: Boolean = false

    def getListenHost(): String =
      internalServer.getInetAddress().getHostAddress()

    def getListenPort(): Int =
      internalServer.getLocalPort()

    /**
     * Starts to accept a asynchronous connection.
     */
    def acceptAsyncConnection(): Unit =
      val pgServerInputStream: InputStream = pgSocket.getInputStream()
      val pgServerOutputStream: OutputStream = pgSocket.getOutputStream()

      // Future socket;
      val futureConnection: Future[Socket] = workers.submit(new Callable[Socket]:
        override def call(): Socket = internalServer.accept()
      )

      // Forward reads;
      workers.submit(new Callable[AnyRef]:
        override def call(): AnyRef =
          while !breakConnectionFlag do
            val conn = futureConnection.get()
            val read = pgServerInputStream.read()
            conn.getOutputStream().write(read)
          null
      )

      // Forwards writes;
      workers.submit(new Callable[AnyRef]:
        override def call(): AnyRef =
          while !breakConnectionFlag do
            val conn = futureConnection.get()
            val read = conn.getInputStream().read()
            pgServerOutputStream.write(read)
          null
      )

    /**
     * Breaks the forwarding.
     */
    def breakConnection(): Unit =
      this.breakConnectionFlag = true

    /**
     * Closes the sockets.
     */
    def close(): Unit =
      this.workers.shutdown()
      this.workers.awaitTermination(5, TimeUnit.SECONDS)
      this.internalServer.close()
      this.pgSocket.close()
