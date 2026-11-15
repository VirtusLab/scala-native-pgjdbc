/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.net.ssl

import java.io.IOException
import java.net.Socket

/** JDK-shaped `javax.net.ssl.SSLSocket` for Scala Native (missing from
  * javalib).
  *
  * The protocol core only needs the type (channel binding in
  * `ScramAuthenticator` tests `socket instanceof SSLSocket`) and
  * `getSession()`. The SSL slice provides the implementation over OpenSSL
  * libssl and completes the API (`SSLParameters`, handshake listeners).
  */
abstract class SSLSocket protected () extends Socket() {

  def getSupportedCipherSuites(): Array[String]
  def getEnabledCipherSuites(): Array[String]
  def setEnabledCipherSuites(suites: Array[String]): Unit
  def getSupportedProtocols(): Array[String]
  def getEnabledProtocols(): Array[String]
  def setEnabledProtocols(protocols: Array[String]): Unit
  def getSession(): SSLSession

  def getHandshakeSession(): SSLSession =
    throw new UnsupportedOperationException()

  @throws[IOException]
  def startHandshake(): Unit

  def setUseClientMode(mode: Boolean): Unit
  def getUseClientMode(): Boolean
  def setNeedClientAuth(need: Boolean): Unit
  def getNeedClientAuth(): Boolean
  def setWantClientAuth(want: Boolean): Unit
  def getWantClientAuth(): Boolean
  def setEnableSessionCreation(flag: Boolean): Unit
  def getEnableSessionCreation(): Boolean

  override def toString(): String = "SSL" + super.toString()
}
