/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.test.util

import java.io.{Closeable, IOException, InputStream, OutputStream}
import java.net.{ServerSocket, Socket, SocketTimeoutException}

/**
 * Proxy server that allows for pretending that traffic did not arrive at the
 * destination. Client connections created prior to a call to
 * stopForwardingOlderClients() will not have any subsequent traffic forwarded.
 * Bytes are transferred one-by-one. If either side of the connection reaches
 * EOF then both sides are immediately closed.
 *
 * Ported from pgjdbc's org.postgresql.test.util.StrangeProxyServer.
 */
class StrangeProxyServer(destHost: String, destPort: Int) extends Closeable:
  private val serverSock = new ServerSocket(0)
  serverSock.setSoTimeout(100)

  @volatile private var keepRunning = true
  @volatile private var minAcceptedAt: Long = 0L

  // Start the accept loop
  doAsync { () =>
    while keepRunning do
      try
        val sourceSock = serverSock.accept()
        val acceptedAt = System.currentTimeMillis()
        val destSock = new Socket(destHost, destPort)
        doAsync(() => transferOneByOne(acceptedAt, sourceSock, destSock))
        doAsync(() => transferOneByOne(acceptedAt, destSock, sourceSock))
      catch
        case _: SocketTimeoutException => // ignore
        case e: IOException => throw new RuntimeException(e)
    try serverSock.close()
    catch case _: IOException => ()
  }

  def getServerPort(): Int = serverSock.getLocalPort()

  override def close(): Unit =
    keepRunning = false

  def stopForwardingOlderClients(): Unit =
    minAcceptedAt = System.currentTimeMillis()

  def stopForwardingAllClients(): Unit =
    minAcceptedAt = Long.MaxValue

  private def doAsync(task: Runnable): Unit =
    val thread = new Thread(task)
    thread.setDaemon(true)
    thread.start()

  private def transferOneByOne(acceptedAt: Long, source: Socket, dest: Socket): Unit =
    try
      val in = source.getInputStream()
      val out = dest.getOutputStream()
      var b = in.read()
      while keepRunning && b >= 0 do
        if acceptedAt >= minAcceptedAt then
          out.write(b)
        b = in.read()
    catch
      case _: IOException => // ignore
    finally
      try source.close() catch case _: IOException => ()
      try dest.close() catch case _: IOException => ()
