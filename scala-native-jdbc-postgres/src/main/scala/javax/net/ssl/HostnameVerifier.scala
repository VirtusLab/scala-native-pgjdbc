/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

/** JDK-shaped `javax.net.ssl.HostnameVerifier` for Scala Native (missing from javalib): checks the
  * host name against the session's peer. pgjdbc instantiates the class named by
  * `sslhostnameverifier` reflectively, so implementations are enabled for reflective instantiation.
  */
@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
trait HostnameVerifier {

  /** Verify that the host name is an acceptable match with the server's authentication scheme. */
  def verify(hostname: String, session: SSLSession): Boolean
}
