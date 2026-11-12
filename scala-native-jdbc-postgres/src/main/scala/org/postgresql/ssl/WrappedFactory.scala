/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import java.io.IOException
import java.net.{InetAddress, Socket}
import javax.net.ssl.SSLSocketFactory

abstract class WrappedFactory extends SSLSocketFactory {

  protected var factory: SSLSocketFactory = _

  @throws[IOException]
  override def createSocket(host: InetAddress, port: Int): Socket =
    factory.createSocket(host, port)

  @throws[IOException]
  override def createSocket(host: String, port: Int): Socket =
    factory.createSocket(host, port)

  @throws[IOException]
  override def createSocket(
      host: String,
      port: Int,
      localHost: InetAddress,
      localPort: Int
  ): Socket =
    factory.createSocket(host, port, localHost, localPort)

  @throws[IOException]
  override def createSocket(
      address: InetAddress,
      port: Int,
      localAddress: InetAddress,
      localPort: Int
  ): Socket =
    factory.createSocket(address, port, localAddress, localPort)

  @throws[IOException]
  override def createSocket(
      socket: Socket,
      host: String,
      port: Int,
      autoClose: Boolean
  ): Socket =
    factory.createSocket(socket, host, port, autoClose)

  override def getDefaultCipherSuites(): Array[String] =
    factory.getDefaultCipherSuites()

  override def getSupportedCipherSuites(): Array[String] =
    factory.getSupportedCipherSuites()
}
