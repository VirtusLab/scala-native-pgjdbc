/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.net

import java.io.IOException
import java.net.{InetAddress, Socket, SocketException, UnknownHostException}

/** JDK-shaped `javax.net.SocketFactory` for Scala Native (missing from
  * javalib).
  *
  * Same contract as the JDK class: `getDefault()` returns a shared factory
  * creating plain `java.net.Socket`s, and the base `createSocket()` throws
  * `SocketException("Unconnected sockets not implemented")` for subclasses
  * that do not override it. `PGStream` creates its socket through
  * `createSocket()` and connects it itself.
  */
// Reflective instantiation: pgjdbc's socketFactory property names a subclass instantiated by
// org.postgresql.util.ObjectFactory; the annotation covers all subclasses on Scala Native.
@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
abstract class SocketFactory protected () {

  /** Creates an unconnected socket. */
  @throws[IOException]
  def createSocket(): Socket = {
    val uop = new UnsupportedOperationException()
    val se = new SocketException("Unconnected sockets not implemented")
    se.initCause(uop)
    throw se
  }

  @throws[IOException]
  @throws[UnknownHostException]
  def createSocket(host: String, port: Int): Socket

  @throws[IOException]
  @throws[UnknownHostException]
  def createSocket(
      host: String,
      port: Int,
      localHost: InetAddress,
      localPort: Int
  ): Socket

  @throws[IOException]
  def createSocket(host: InetAddress, port: Int): Socket

  @throws[IOException]
  def createSocket(
      address: InetAddress,
      port: Int,
      localAddress: InetAddress,
      localPort: Int
  ): Socket
}

object SocketFactory {
  private var theFactory: SocketFactory | Null = null

  /** Returns a copy of the environment's default socket factory. */
  def getDefault(): SocketFactory = synchronized {
    if (theFactory == null) {
      theFactory = new DefaultSocketFactory()
    }
    theFactory.nn
  }
}

/** The default factory: plain, directly connected `java.net.Socket`s. */
private[net] class DefaultSocketFactory extends SocketFactory {

  @throws[IOException]
  override def createSocket(): Socket = new Socket()

  @throws[IOException]
  @throws[UnknownHostException]
  override def createSocket(host: String, port: Int): Socket =
    new Socket(host, port)

  @throws[IOException]
  @throws[UnknownHostException]
  override def createSocket(
      host: String,
      port: Int,
      localHost: InetAddress,
      localPort: Int
  ): Socket = new Socket(host, port, localHost, localPort)

  @throws[IOException]
  override def createSocket(host: InetAddress, port: Int): Socket =
    new Socket(host, port)

  @throws[IOException]
  override def createSocket(
      address: InetAddress,
      port: Int,
      localAddress: InetAddress,
      localPort: Int
  ): Socket = new Socket(address, port, localAddress, localPort)
}
