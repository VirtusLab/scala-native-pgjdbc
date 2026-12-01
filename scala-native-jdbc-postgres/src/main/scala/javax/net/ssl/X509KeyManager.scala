/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

import java.net.Socket
import java.security.{Principal, PrivateKey}
import java.security.cert.X509Certificate

/** JDK-shaped `javax.net.ssl.X509KeyManager` for Scala Native (missing from javalib).
  *
  * Chooses the client certificate and key. The OpenSSL engine calls `chooseClientAlias` once per
  * key type the server accepts, with the server's acceptable issuers, then `getCertificateChain`
  * and `getPrivateKey`, as JSSE does (docs/SSL.md 5.3).
  */
trait X509KeyManager extends KeyManager {
  def getClientAliases(keyType: String, issuers: Array[Principal]): Array[String]
  def chooseClientAlias(keyType: Array[String], issuers: Array[Principal], socket: Socket): String
  def getServerAliases(keyType: String, issuers: Array[Principal]): Array[String]
  def chooseServerAlias(keyType: String, issuers: Array[Principal], socket: Socket): String
  def getCertificateChain(alias: String): Array[X509Certificate]
  def getPrivateKey(alias: String): PrivateKey
}
