/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

import java.io.IOException
import java.io.InputStream
import java.net.Socket

import javax.net.SocketFactory

/** JDK-shaped `javax.net.ssl.SSLSocketFactory` for Scala Native (missing from javalib).
  *
  * The JDK's abstract API; `getDefault()` is the default `SSLContext`'s factory, as in JSSE.
  */
// Scala Native: subclasses are instantiated by name (pgjdbc's sslfactory). The annotation is inherited
// from SocketFactory, but subclasses compiled without SocketFactory in the same compiler run lost their
// registration (seen with incremental compilation, docs/SSL.md 10.3); repeating it here keeps them.
@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
abstract class SSLSocketFactory() extends SocketFactory() {

  /** Returns the list of cipher suites which are enabled by default. */
  def getDefaultCipherSuites(): Array[String]

  /** Returns the names of the cipher suites which could be enabled for use on
    * an SSL connection.
    */
  def getSupportedCipherSuites(): Array[String]

  /** Returns a socket layered over an existing socket connected to the named
    * host, at the given port.
    */
  @throws[IOException]
  def createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket

  /** Creates a server mode Socket layered over an existing connected socket. Server mode is not
    * supported on Scala Native, as in the JDK's default for this method.
    */
  @throws[IOException]
  def createSocket(s: Socket, consumed: InputStream, autoClose: Boolean): Socket =
    throw new UnsupportedOperationException()
}

object SSLSocketFactory {
  private var defaultFactory: SocketFactory = null

  /** The default SSL socket factory: `SSLContext.getDefault().getSocketFactory()`. When the
    * default context cannot be created, a factory whose methods throw the cause, as in the JDK.
    */
  def getDefault(): SocketFactory = synchronized {
    if (defaultFactory == null) {
      defaultFactory =
        try SSLContext.getDefault().getSocketFactory()
        catch {
          case e: Exception => new org.postgresql.internal.openssl.FailingSSLSocketFactory(e)
        }
    }
    defaultFactory
  }
}
