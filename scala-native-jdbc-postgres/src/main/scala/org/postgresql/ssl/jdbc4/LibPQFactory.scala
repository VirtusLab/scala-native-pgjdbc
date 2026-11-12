/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl.jdbc4

import org.postgresql.jdbc.SslMode
import org.postgresql.ssl.PGjdbcHostnameVerifier
import org.postgresql.util.PSQLException

import java.util.Properties

import javax.net.ssl.{HostnameVerifier, SSLSession}

/** Stub implementation. In pgjdbc this is a deprecated wrapper around
  * ssl.LibPQFactory that also implements HostnameVerifier. In our
  * reimplementation, libpq handles SSL natively -- this class should not be
  * used.
  *
  * @deprecated
  *   prefer [[org.postgresql.ssl.LibPQFactory]]
  */
@deprecated("prefer org.postgresql.ssl.LibPQFactory", "")
class LibPQFactory(info: Properties)
    extends org.postgresql.ssl.LibPQFactory(info)
    with HostnameVerifier {

  private val sslMode: SslMode = SslMode.of(info)

  /** @deprecated
    *   use [[PGjdbcHostnameVerifier]]
    */
  @deprecated("use PGjdbcHostnameVerifier", "")
  override def verify(hostname: String, session: SSLSession): Boolean = {
    if (!sslMode.verifyPeerName()) return true
    PGjdbcHostnameVerifier.INSTANCE.verify(hostname, session)
  }
}

object LibPQFactory {

  /** Verifies if given hostname matches pattern.
    *
    * @deprecated
    *   use [[PGjdbcHostnameVerifier]]
    */
  @deprecated("use PGjdbcHostnameVerifier", "")
  def verifyHostName(hostname: String, pattern: String): Boolean = {
    val canonicalHostname =
      if (hostname.startsWith("[") && hostname.endsWith("]"))
        hostname.substring(1, hostname.length - 1)
      else {
        try java.net.IDN.toASCII(hostname)
        catch {
          case _: IllegalArgumentException => return false
        }
      }
    PGjdbcHostnameVerifier.INSTANCE.verifyHostName(canonicalHostname, pattern)
  }
}
