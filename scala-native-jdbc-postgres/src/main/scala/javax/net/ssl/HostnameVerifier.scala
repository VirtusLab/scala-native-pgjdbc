/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.net.ssl

/** JDK-shaped `javax.net.ssl.HostnameVerifier` for Scala Native (missing from
  * javalib): the base interface used during the handshake to check the host
  * name.
  */
trait HostnameVerifier {

  /** Verify that the host name is an acceptable match with the server's
    * authentication scheme.
    */
  def verify(hostname: String, session: SSLSession): Boolean
}
