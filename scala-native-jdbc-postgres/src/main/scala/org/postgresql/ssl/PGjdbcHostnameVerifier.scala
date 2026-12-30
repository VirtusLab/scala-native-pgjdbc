/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import org.postgresql.util.GT

import java.net.IDN
import java.security.cert.{CertificateParsingException, X509Certificate}
import java.util.{ArrayList, Collection, Collections, Comparator, List => JList}
import java.util.logging.{Level, Logger}
import javax.naming.InvalidNameException
import javax.naming.ldap.{LdapName, Rdn}
import javax.net.ssl.{HostnameVerifier, SSLPeerUnverifiedException, SSLSession}
import javax.security.auth.x500.X500Principal

class PGjdbcHostnameVerifier extends HostnameVerifier {
  import PGjdbcHostnameVerifier._

  override def verify(hostname: String, session: SSLSession): Boolean = {
    var peerCerts: Array[X509Certificate] = null
    try {
      peerCerts = session.getPeerCertificates().asInstanceOf[Array[X509Certificate]]
    } catch {
      case e: SSLPeerUnverifiedException =>
        LOGGER.log(
          Level.SEVERE,
          GT.tr("Unable to parse X509Certificate for hostname {0}", hostname),
          e
        )
        return false
    }
    if (peerCerts == null || peerCerts.length == 0) {
      LOGGER.log(Level.SEVERE, GT.tr("No certificates found for hostname {0}", hostname))
      return false
    }

    var canonicalHostname: String = null
    if (hostname.startsWith("[") && hostname.endsWith("]")) {
      // IPv6 address like [2001:db8:0:1:1:1:1:1]
      canonicalHostname = hostname.substring(1, hostname.length() - 1)
    } else {
      // This converts unicode domain name to ASCII
      try {
        canonicalHostname = IDN.toASCII(hostname)
        if (LOGGER.isLoggable(Level.FINEST)) {
          LOGGER.log(
            Level.FINEST,
            "Canonical host name for {0} is {1}",
            Array[Object](hostname, canonicalHostname)
          )
        }
      } catch {
        case e: IllegalArgumentException =>
          // e.g. hostname is invalid
          LOGGER.log(Level.SEVERE, GT.tr("Hostname {0} is invalid", hostname), e)
          return false
      }
    }

    val serverCert = peerCerts(0)

    // Check for Subject Alternative Names (see RFC 6125)

    var subjectAltNames: Collection[JList[_]] = null
    try {
      subjectAltNames = serverCert.getSubjectAlternativeNames()
      if (subjectAltNames == null) {
        subjectAltNames = Collections.emptyList()
      }
    } catch {
      case e: CertificateParsingException =>
        LOGGER.log(
          Level.SEVERE,
          GT.tr("Unable to parse certificates for hostname {0}", hostname),
          e
        )
        return false
    }

    var anyDnsSan = false
    /*
     * Each item in the SAN collection is a 2-element list.
     * See {@link X509Certificate#getSubjectAlternativeNames}
     * The first element in each list is a number indicating the type of entry.
     */
    val sanIt = subjectAltNames.iterator()
    while (sanIt.hasNext()) {
      val sanItem = sanIt.next()
      if (sanItem.size() == 2) {
        val sanType = sanItem.get(0).asInstanceOf[Integer]
        // sanType == null: just in case
        if (sanType != null && (sanType.intValue == TYPE_IP_ADDRESS || sanType.intValue == TYPE_DNS_NAME)) {
          val san = sanItem.get(1).asInstanceOf[String]
          // Wildcards should not be present in the IP Address field
          if (!(sanType.intValue == TYPE_IP_ADDRESS && san != null && san.startsWith("*"))) {
            anyDnsSan |= sanType.intValue == TYPE_DNS_NAME
            if (verifyHostName(canonicalHostname, san)) {
              if (LOGGER.isLoggable(Level.FINEST)) {
                LOGGER.log(
                  Level.FINEST,
                  GT.tr("Server name validation pass for {0}, subjectAltName {1}", hostname, san)
                )
              }
              return true
            }
          }
        }
      }
    }

    if (anyDnsSan) {
      /*
       * RFC2818, section 3.1 (I bet you won't recheck :)
       * If a subjectAltName extension of type dNSName is present, that MUST
       * be used as the identity. Otherwise, the (most specific) Common Name
       * field in the Subject field of the certificate MUST be used. Although
       * the use of the Common Name is existing practice, it is deprecated and
       * Certification Authorities are encouraged to use the dNSName instead.
       */
      LOGGER.log(
        Level.SEVERE,
        GT.tr(
          "Server name validation failed: certificate for host {0} dNSName entries subjectAltName,"
            + " but none of them match. Assuming server name validation failed",
          hostname
        )
      )
      return false
    }

    // Last attempt: no DNS Subject Alternative Name entries detected, try common name
    var dn: LdapName = null
    try {
      dn = new LdapName(serverCert.getSubjectX500Principal().getName(X500Principal.RFC2253))
    } catch {
      case e: InvalidNameException =>
        LOGGER.log(
          Level.SEVERE,
          GT.tr(
            "Server name validation failed: unable to extract common name"
              + " from X509Certificate for hostname {0}",
            hostname
          ),
          e
        )
        return false
    }

    val commonNames: JList[String] = new ArrayList[String](1)
    val rdnIt = dn.getRdns().iterator()
    while (rdnIt.hasNext()) {
      val rdn: Rdn = rdnIt.next()
      if ("CN".equals(rdn.getType())) {
        commonNames.add(rdn.getValue().asInstanceOf[String])
      }
    }
    if (commonNames.isEmpty()) {
      LOGGER.log(
        Level.SEVERE,
        GT.tr(
          "Server name validation failed: certificate for hostname {0} has no DNS subjectAltNames,"
            + " and it CommonName is missing as well",
          hostname
        )
      )
      return false
    }
    if (commonNames.size() > 1) {
      /*
       * RFC2818, section 3.1
       * If a subjectAltName extension of type dNSName is present, that MUST
       * be used as the identity. Otherwise, the (most specific) Common Name
       * field in the Subject field of the certificate MUST be used
       *
       * The sort is from less specific to most specific.
       */
      Collections.sort(commonNames, HOSTNAME_PATTERN_COMPARATOR)
    }
    val commonName = commonNames.get(commonNames.size() - 1)
    val result = verifyHostName(canonicalHostname, commonName)
    if (!result) {
      LOGGER.log(
        Level.SEVERE,
        GT.tr(
          "Server name validation failed: hostname {0} does not match common name {1}",
          hostname,
          commonName
        )
      )
    }
    result
  }

  def verifyHostName(hostname: String | Null, pattern: String | Null): Boolean = {
    if (hostname == null || pattern == null) {
      return false
    }
    val lastStar = pattern.lastIndexOf('*')
    if (lastStar == -1) {
      // No wildcard => just compare hostnames
      return hostname.equalsIgnoreCase(pattern)
    }
    if (lastStar > 0) {
      // Wildcards like foo*.com are not supported yet
      return false
    }
    if (pattern.indexOf('.') == -1) {
      // Wildcard certificates should contain at least one dot
      return false
    }
    // pattern starts with *, so hostname should be at least (pattern.length-1) long
    if (hostname.length() < pattern.length() - 1) {
      return false
    }
    // Use case insensitive comparison
    val ignoreCase = true
    // Below code is "hostname.endsWithIgnoreCase(pattern.withoutFirstStar())"

    // E.g. hostname==sub.host.com; pattern==*.host.com
    // We need to start the offset of ".host.com" in hostname
    // For this we take hostname.length() - pattern.length()
    // and +1 is required since pattern is known to start with *
    val toffset = hostname.length() - pattern.length() + 1

    // Wildcard covers just one domain level
    // a.b.c.com should not be covered by *.c.com
    if (hostname.lastIndexOf('.', toffset - 1) >= 0) {
      // If there's a dot in between 0..toffset
      return false
    }

    hostname.regionMatches(ignoreCase, toffset, pattern, 1, pattern.length() - 1)
  }
}

object PGjdbcHostnameVerifier {
  private val LOGGER: Logger = Logger.getLogger(classOf[PGjdbcHostnameVerifier].getName)

  val INSTANCE: PGjdbcHostnameVerifier = new PGjdbcHostnameVerifier()

  private final val TYPE_DNS_NAME = 2
  private final val TYPE_IP_ADDRESS = 7

  val HOSTNAME_PATTERN_COMPARATOR: Comparator[String] = new Comparator[String] {
    private def countChars(value: String, ch: Char): Int = {
      var count = 0
      var pos = -1
      var continue = true
      while (continue) {
        pos = value.indexOf(ch.toInt, pos + 1)
        if (pos == -1) continue = false
        else count += 1
      }
      count
    }

    override def compare(o1: String, o2: String): Int = {
      // The more the dots the better: a.b.c.postgresql.org is more specific than postgresql.org
      val d1 = countChars(o1, '.')
      val d2 = countChars(o2, '.')
      if (d1 != d2) return if (d1 > d2) 1 else -1

      // The less the stars the better: postgresql.org is more specific than *.*.postgresql.org
      val s1 = countChars(o1, '*')
      val s2 = countChars(o2, '*')
      if (s1 != s2) return if (s1 < s2) 1 else -1

      // The longer the better: postgresql.org is more specific than sql.org
      val l1 = o1.length
      val l2 = o2.length
      if (l1 != l2) return if (l1 > l2) 1 else -1

      0
    }
  }
}
