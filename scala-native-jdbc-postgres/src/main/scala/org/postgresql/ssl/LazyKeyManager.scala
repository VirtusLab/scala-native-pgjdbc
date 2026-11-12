/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import org.postgresql.util.PSQLException

import java.net.Socket
import java.security.Principal
import java.security.cert.X509Certificate
import javax.net.ssl.X509KeyManager
import javax.security.auth.callback.CallbackHandler

/** Stub implementation. In pgjdbc this lazy-loads X509 key material. libpq
  * handles SSL natively in this reimplementation.
  */
class LazyKeyManager(
    certfile: String | Null,
    keyfile: String | Null,
    cbh: CallbackHandler,
    defaultFile: Boolean
) extends X509KeyManager {

  private def stub(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"LazyKeyManager.$method should not be called — libpq handles SSL natively."
    )

  @throws[PSQLException]
  def throwKeyManagerException(): Unit = stub("throwKeyManagerException")

  override def getClientAliases(
      keyType: String,
      principals: Array[Principal]
  ): Array[String] =
    stub("getClientAliases")

  override def chooseClientAlias(
      keyType: Array[String],
      principals: Array[Principal],
      socket: Socket
  ): String = stub("chooseClientAlias")

  override def getServerAliases(
      s: String,
      principals: Array[Principal]
  ): Array[String] =
    stub("getServerAliases")

  override def chooseServerAlias(
      s: String,
      principals: Array[Principal],
      socket: Socket
  ): String = stub("chooseServerAlias")

  override def getCertificateChain(alias: String): Array[X509Certificate] =
    stub("getCertificateChain")

  override def getPrivateKey(alias: String): java.security.PrivateKey = stub(
    "getPrivateKey"
  )
}
