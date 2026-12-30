/*
 * Copyright (c) 2012, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.util.{Locale, Objects}
import java.util.regex.Pattern
import java.util.regex.Pattern.compile

/** Simple container for host and port.
  */
class HostSpec(
    protected val host: String,
    protected val port: Int,
    protected val localSocketAddress: String | Null
) {

  def this(host: String, port: Int) = this(host, port, null)

  def getHost(): String = host

  def getPort(): Int = port

  override def toString(): String = host + ":" + port

  override def equals(obj: Any): Boolean =
    obj.isInstanceOf[HostSpec] && port == obj.asInstanceOf[HostSpec].port
      && host.equals(obj.asInstanceOf[HostSpec].host) && Objects.equals(
        localSocketAddress,
        obj.asInstanceOf[HostSpec].localSocketAddress
      )

  override def hashCode(): Int =
    Objects.hash(localSocketAddress, host, Integer.valueOf(port))

  def getLocalSocketAddress(): String | Null = localSocketAddress

  def shouldResolve(): java.lang.Boolean = {
    val socksProxy = System.getProperty("socksProxyHost")
    if (socksProxy == null || socksProxy.trim().isEmpty()) {
      java.lang.Boolean.TRUE
    } else {
      matchesNonProxyHosts()
    }
  }

  private def matchesNonProxyHosts(): java.lang.Boolean = {
    val nonProxyHosts = System.getProperty("socksNonProxyHosts", HostSpec.DEFAULT_NON_PROXY_HOSTS)
    if (nonProxyHosts == null || this.host.isEmpty()) {
      java.lang.Boolean.FALSE
    } else {
      val pattern = HostSpec.toPattern(nonProxyHosts)
      val matcher = if (pattern == null) null else pattern.matcher(this.host)
      java.lang.Boolean.valueOf(matcher != null && matcher.matches())
    }
  }
}

object HostSpec {
  val DEFAULT_NON_PROXY_HOSTS: String = "localhost|127.*|[::1]|0.0.0.0|[::0]"

  private def toPattern(mask: String): Pattern | Null = {
    val joiner = new java.lang.StringBuilder()
    var separator = ""
    for (disjunct <- mask.split("\\|")) {
      if (!disjunct.isEmpty()) {
        val regex = disjunctToRegex(disjunct.toLowerCase(Locale.ROOT))
        joiner.append(separator).append(regex)
        separator = "|"
      }
    }

    if (joiner.length() == 0) null else compile(joiner.toString())
  }

  private def disjunctToRegex(disjunct: String): String = {
    var regex: String = null

    if (disjunct.startsWith("*")) {
      regex = ".*" + Pattern.quote(disjunct.substring(1))
    } else if (disjunct.endsWith("*")) {
      regex = Pattern.quote(disjunct.substring(0, disjunct.length() - 1)) + ".*"
    } else {
      regex = Pattern.quote(disjunct)
    }

    regex
  }
}
