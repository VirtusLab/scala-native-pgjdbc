/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import java.security.GeneralSecurityException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/** Stub implementation. libpq handles SSL natively in this reimplementation.
  */
class NonValidatingFactory @throws[GeneralSecurityException] (arg: String)
    extends WrappedFactory {

  def this() = this(null: String)

  private def stub(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"NonValidatingFactory.$method should not be called — libpq handles SSL natively."
    )
}

object NonValidatingFactory {
  class NonValidatingTM extends X509TrustManager {
    override def getAcceptedIssuers(): Array[X509Certificate] =
      new Array[X509Certificate](0)
    override def checkClientTrusted(
        certs: Array[X509Certificate],
        authType: String
    ): Unit = ()
    override def checkServerTrusted(
        certs: Array[X509Certificate],
        authType: String
    ): Unit = ()
  }
}
