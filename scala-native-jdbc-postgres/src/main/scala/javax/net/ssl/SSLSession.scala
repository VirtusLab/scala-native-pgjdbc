/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.net.ssl

import java.security.Principal
import java.security.cert.Certificate

/** JDK-shaped `javax.net.ssl.SSLSession` for Scala Native (missing from
  * javalib).
  *
  * Declares the members whose types exist on Scala Native. Left for the SSL
  * slice: `getSessionContext()` (needs `SSLSessionContext`) and the deprecated
  * `getPeerCertificateChain()` (needs `javax.security.cert`).
  */
trait SSLSession {
  def getId(): Array[Byte]
  def getCreationTime(): Long
  def getLastAccessedTime(): Long
  def invalidate(): Unit
  def isValid(): Boolean
  def putValue(name: String, value: Object): Unit
  def getValue(name: String): Object
  def removeValue(name: String): Unit
  def getValueNames(): Array[String]

  @throws[SSLPeerUnverifiedException]
  def getPeerCertificates(): Array[Certificate]

  def getLocalCertificates(): Array[Certificate]

  @throws[SSLPeerUnverifiedException]
  def getPeerPrincipal(): Principal

  def getLocalPrincipal(): Principal
  def getCipherSuite(): String
  def getProtocol(): String
  def getPeerHost(): String
  def getPeerPort(): Int
  def getPacketBufferSize(): Int
  def getApplicationBufferSize(): Int
}
