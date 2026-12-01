/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

import java.io.IOException
import java.net.Socket

/** JDK-shaped `javax.net.ssl.SSLSocket` for Scala Native (missing from javalib).
  *
  * The JDK's abstract API; the implementation is
  * `org.postgresql.internal.openssl.OpenSslSocket`, a layered socket over OpenSSL (docs/SSL.md
  * 5.2). Handshake listeners are not modelled.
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

  /** The socket's current parameters. */
  def getSSLParameters(): SSLParameters = {
    val p = new SSLParameters(getEnabledCipherSuites(), getEnabledProtocols())
    if (getNeedClientAuth()) p.setNeedClientAuth(true)
    else if (getWantClientAuth()) p.setWantClientAuth(true)
    p
  }

  /** Applies the non-null settings of `params`. */
  def setSSLParameters(params: SSLParameters): Unit = {
    val s = params.getCipherSuites()
    if (s != null) setEnabledCipherSuites(s)
    val p = params.getProtocols()
    if (p != null) setEnabledProtocols(p)
    if (params.getNeedClientAuth()) setNeedClientAuth(true)
    else if (params.getWantClientAuth()) setWantClientAuth(true)
    else setWantClientAuth(false)
  }

  /** The ALPN protocol negotiated in the handshake: null before it, "" when none was. */
  def getApplicationProtocol(): String = throw new UnsupportedOperationException()

  /** The ALPN protocol of the handshake in progress. */
  def getHandshakeApplicationProtocol(): String = throw new UnsupportedOperationException()

  override def toString(): String = "SSL" + super.toString()
}
