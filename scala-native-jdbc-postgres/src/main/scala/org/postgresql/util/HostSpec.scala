/*
 * Copyright (c) 2012, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.util.{Locale, Objects}
import java.util.regex.Pattern

class HostSpec(
    val host: String,
    val port: Int,
    val localSocketAddress: String = null
) {

  def this(host: String, port: Int) = this(host, port, null)

  def getHost(): String = host

  def getPort(): Int = port

  def getLocalSocketAddress(): String = localSocketAddress

  def shouldResolve(): Boolean = {
    val socksProxy = System.getProperty("socksProxyHost")
    if (socksProxy == null || socksProxy.trim().isEmpty()) {
      return true
    }
    matchesNonProxyHosts()
  }

  private def matchesNonProxyHosts(): Boolean = {
    val nonProxyHosts =
      System.getProperty("socksNonProxyHosts", HostSpec.DEFAULT_NON_PROXY_HOSTS)
    if (nonProxyHosts == null || host.isEmpty()) {
      return false
    }

    val pattern = HostSpec.toPattern(nonProxyHosts)
    val matcher = if (pattern == null) null else pattern.matcher(host)
    matcher != null && matcher.matches()
  }

  override def toString(): String = host + ":" + port

  override def equals(obj: Any): Boolean = obj match {
    case other: HostSpec =>
      port == other.port && host == other.host && Objects.equals(
        localSocketAddress,
        other.localSocketAddress
      )
    case _ => false
  }

  override def hashCode(): Int =
    Objects.hash(localSocketAddress, host, Int.box(port))
}

object HostSpec {
  val DEFAULT_NON_PROXY_HOSTS: String = "localhost|127.*|[::1]|0.0.0.0|[::0]"

  private def toPattern(mask: String): Pattern = {
    val joiner = new StringBuilder()
    var separator = ""
    for (disjunct <- mask.split("\\|")) {
      if (!disjunct.isEmpty()) {
        val regex = disjunctToRegex(disjunct.toLowerCase(Locale.ROOT))
        joiner.append(separator).append(regex)
        separator = "|"
      }
    }

    if (joiner.length() == 0) null else Pattern.compile(joiner.toString())
  }

  private def disjunctToRegex(disjunct: String): String = {
    if (disjunct.startsWith("*")) {
      ".*" + Pattern.quote(disjunct.substring(1))
    } else if (disjunct.endsWith("*")) {
      Pattern.quote(disjunct.substring(0, disjunct.length() - 1)) + ".*"
    } else {
      Pattern.quote(disjunct)
    }
  }
}
