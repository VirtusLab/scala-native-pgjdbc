/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl.jdbc4

import org.postgresql.jdbc.SslMode
import org.postgresql.ssl.PGjdbcHostnameVerifier
import org.postgresql.util.PSQLException

import java.util.Properties

import javax.net.ssl.{HostnameVerifier, SSLSession}

/** @param info
  *   the connection parameters The following parameters are used:
  *   sslmode,sslcert,sslkey,sslrootcert,sslhostnameverifier,sslpasswordcallback,sslpassword
  * @throws PSQLException
  *   if security error appears when initializing factory
  * @deprecated
  *   prefer [[org.postgresql.ssl.LibPQFactory]]
  */
@deprecated("prefer org.postgresql.ssl.LibPQFactory", "")
class LibPQFactory @throws[PSQLException] (info: Properties)
    extends org.postgresql.ssl.LibPQFactory(info)
    with HostnameVerifier {

  private val sslMode: SslMode = SslMode.of(info)

  /** Verifies the server certificate according to the libpq rules. The cn attribute of the
    * certificate is matched against the hostname. If the cn attribute starts with an asterisk (*),
    * it will be treated as a wildcard, and will match all characters except a dot (.). This means
    * the certificate will not match subdomains. If the connection is made using an IP address
    * instead of a hostname, the IP address will be matched (without doing any DNS lookups).
    *
    * @param hostname
    *   Hostname or IP address of the server.
    * @param session
    *   The SSL session.
    * @return
    *   true if the certificate belongs to the server, false otherwise.
    * @see
    *   PGjdbcHostnameVerifier
    * @deprecated
    *   use PgjdbcHostnameVerifier
    */
  @deprecated("use PgjdbcHostnameVerifier", "")
  override def verify(hostname: String, session: SSLSession): Boolean = {
    if (!sslMode.verifyPeerName()) return true
    PGjdbcHostnameVerifier.INSTANCE.verify(hostname, session)
  }
}

object LibPQFactory {

  /** Verifies if given hostname matches pattern.
    *
    * @param hostname
    *   input hostname
    * @param pattern
    *   domain name pattern
    * @return
    *   true when domain matches pattern
    * @deprecated
    *   use [[PGjdbcHostnameVerifier]]
    */
  @deprecated("use PGjdbcHostnameVerifier", "")
  def verifyHostName(hostname: String, pattern: String): Boolean = {
    val canonicalHostname =
      if (hostname.startsWith("[") && hostname.endsWith("]"))
        // IPv6 address like [2001:db8:0:1:1:1:1:1]
        hostname.substring(1, hostname.length - 1)
      else {
        // This converts unicode domain name to ASCII
        try java.net.IDN.toASCII(hostname)
        catch {
          // e.g. hostname is invalid
          case _: IllegalArgumentException => return false
        }
      }
    PGjdbcHostnameVerifier.INSTANCE.verifyHostName(canonicalHostname, pattern)
  }
}
