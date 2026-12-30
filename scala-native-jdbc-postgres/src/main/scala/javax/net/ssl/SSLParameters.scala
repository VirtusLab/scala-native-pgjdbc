/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

/** JDK-shaped `javax.net.ssl.SSLParameters` for Scala Native (missing from javalib).
  *
  * Protocols, cipher suites, client authentication flags, ALPN application protocols and the
  * endpoint identification algorithm. The OpenSSL socket applies protocols, cipher suites and
  * application protocols; the endpoint identification algorithm is kept but not acted upon (pgjdbc
  * verifies host names itself, docs/SSL.md 5.7). Server names (SNI) and algorithm constraints are
  * not modelled.
  */
class SSLParameters(cipherSuites: Array[String], protocols: Array[String]) {

  private var suites: Array[String] = if (cipherSuites == null) null else cipherSuites.clone()
  private var protos: Array[String] = if (protocols == null) null else protocols.clone()
  private var wantClientAuth = false
  private var needClientAuth = false
  private var identificationAlgorithm: String = null
  private var applicationProtocols: Array[String] = new Array[String](0)
  private var useCipherSuitesOrder = false
  private var maximumPacketSize = 0

  def this() = this(null, null)
  def this(cipherSuites: Array[String]) = this(cipherSuites, null)

  def getCipherSuites(): Array[String] = if (suites == null) null else suites.clone()
  def setCipherSuites(cipherSuites: Array[String]): Unit =
    suites = if (cipherSuites == null) null else cipherSuites.clone()

  def getProtocols(): Array[String] = if (protos == null) null else protos.clone()
  def setProtocols(protocols: Array[String]): Unit =
    protos = if (protocols == null) null else protocols.clone()

  def getWantClientAuth(): Boolean = wantClientAuth
  def setWantClientAuth(want: Boolean): Unit = { wantClientAuth = want; needClientAuth = false }

  def getNeedClientAuth(): Boolean = needClientAuth
  def setNeedClientAuth(need: Boolean): Unit = { wantClientAuth = false; needClientAuth = need }

  def getEndpointIdentificationAlgorithm(): String = identificationAlgorithm
  def setEndpointIdentificationAlgorithm(algorithm: String): Unit = identificationAlgorithm = algorithm

  def getUseCipherSuitesOrder(): Boolean = useCipherSuitesOrder
  def setUseCipherSuitesOrder(honorOrder: Boolean): Unit = useCipherSuitesOrder = honorOrder

  def getMaximumPacketSize(): Int = maximumPacketSize
  def setMaximumPacketSize(size: Int): Unit = {
    if (size < 0) throw new IllegalArgumentException("The maximum packet size cannot be negative")
    maximumPacketSize = size
  }

  def getApplicationProtocols(): Array[String] = applicationProtocols.clone()

  def setApplicationProtocols(protocols: Array[String]): Unit = {
    if (protocols == null) throw new IllegalArgumentException("protocols was null")
    protocols.foreach { p =>
      if (p == null || p.isEmpty) throw new IllegalArgumentException("An element of protocols was null/empty")
    }
    applicationProtocols = protocols.clone()
  }
}
