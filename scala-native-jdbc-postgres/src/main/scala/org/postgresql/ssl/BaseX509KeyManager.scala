/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import org.postgresql.util.PSQLException

import java.net.Socket
import java.nio.file.Path
import java.security.Principal
import java.security.cert.X509Certificate
import javax.net.ssl.X509KeyManager

/** Stub implementation. In pgjdbc this provides X509 key manager behavior used
  * during SSL handshake. In our reimplementation, libpq handles SSL natively —
  * this class should not be used. All methods throw to surface any accidental
  * usage.
  */
abstract class BaseX509KeyManager extends X509KeyManager {

  protected var error: PSQLException | Null = null

  private def stub(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"BaseX509KeyManager.$method should not be called — libpq handles SSL natively."
    )

  @throws[PSQLException]
  def throwKeyManagerException(): Unit = {
    if (error != null) throw error.nn
  }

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

object BaseX509KeyManager {
  @throws[PSQLException]
  def validateKeyFilePermissions(keyPath: Path): Unit =
    throw new UnsupportedOperationException(
      "BaseX509KeyManager.validateKeyFilePermissions should not be called — libpq handles SSL natively."
    )
}
