/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import java.security.GeneralSecurityException
import java.security.cert.X509Certificate
import javax.net.ssl.{SSLContext, TrustManager, X509TrustManager}

/** Provide a SSLSocketFactory that allows SSL connections to be made without validating the
  * server's certificate. This is more convenient for some applications, but is less secure as it
  * allows "man in the middle" attacks.
  */
class NonValidatingFactory @throws[GeneralSecurityException] (arg: String) extends WrappedFactory {

  /** We provide a constructor that takes an unused argument solely because the ssl calling code will
    * look for this constructor first and then fall back to the no argument constructor, so we avoid
    * an exception and additional reflection lookups.
    *
    * @param arg
    *   input argument
    * @throws GeneralSecurityException
    *   if something goes wrong
    */
  locally {
    val ctx = SSLContext.getInstance("TLS") // or "SSL" ?

    ctx.init(null, Array[TrustManager](new NonValidatingFactory.NonValidatingTM()), null)

    factory = ctx.getSocketFactory()
  }
}

object NonValidatingFactory {
  class NonValidatingTM extends X509TrustManager {

    override def getAcceptedIssuers(): Array[X509Certificate] = new Array[X509Certificate](0)

    override def checkClientTrusted(certs: Array[X509Certificate], authType: String): Unit = ()

    override def checkServerTrusted(certs: Array[X509Certificate], authType: String): Unit = ()
  }
}
