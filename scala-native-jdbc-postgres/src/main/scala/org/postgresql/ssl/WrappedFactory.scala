/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import java.io.IOException
import java.net.{InetAddress, Socket}
import javax.net.ssl.SSLSocketFactory

/** Provide a wrapper to a real SSLSocketFactory delegating all calls to the contained instance. A
  * subclass needs only provide a constructor for the wrapped SSLSocketFactory.
  */
// Scala Native: pgjdbc instantiates subclasses by name (sslfactory). The annotation is inherited from
// javax.net.SocketFactory, but Scala Native's compiler plugin did not always see it this far down the
// hierarchy, and subclasses lost their registration (docs/SSL.md 10.3); repeating it here keeps them.
@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
abstract class WrappedFactory extends SSLSocketFactory {

  // The field is indeed not initialized in this class, however it is a part of public API,
  // so it is hard to fix.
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
