/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

import java.security.cert.{CertificateException, X509Certificate}

/** JDK-shaped `javax.net.ssl.X509TrustManager` for Scala Native (missing from javalib).
  *
  * Decides whether the server's certificate chain is trusted: the OpenSSL engine replaces its own
  * chain verification with a call to `checkServerTrusted(chain, authType)`, leaf first, with JSSE's
  * `authType` (docs/SSL.md 5.3).
  */
trait X509TrustManager extends TrustManager {
  @throws[CertificateException]
  def checkClientTrusted(chain: Array[X509Certificate], authType: String): Unit

  @throws[CertificateException]
  def checkServerTrusted(chain: Array[X509Certificate], authType: String): Unit

  def getAcceptedIssuers(): Array[X509Certificate]
}
