/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.net.ssl

import java.io.IOException
import java.io.InputStream
import java.net.Socket

import javax.net.SocketFactory

/** JDK-shaped `javax.net.ssl.SSLSocketFactory` for Scala Native (missing from
  * javalib).
  *
  * The abstract API of the JDK class, so pgjdbc's `org.postgresql.ssl`
  * factories (which extend it) link. `getDefault()` is not provided yet: the
  * JDK returns the JSSE default context's factory, which the SSL slice
  * implements over OpenSSL libssl.
  */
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

  /** Creates a server mode Socket layered over an existing connected socket,
    * and is able to read data which has already been consumed/removed from the
    * Socket's underlying InputStream.
    *
    * @since 1.8
    */
  @throws[IOException]
  def createSocket(s: Socket, consumed: InputStream, autoClose: Boolean): Socket =
    throw new UnsupportedOperationException()
}
