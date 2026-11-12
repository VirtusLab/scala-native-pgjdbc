/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ssl

import java.util.Comparator
import java.util.logging.{Level, Logger}

import javax.net.ssl.{HostnameVerifier, SSLSession}

/** Stub implementation. In pgjdbc this verifies server hostname against the SSL
  * certificate. In our reimplementation, libpq handles SSL hostname
  * verification natively.
  *
  * The type signatures and constants are preserved for API compatibility.
  */
class PGjdbcHostnameVerifier extends HostnameVerifier {
  private val LOGGER: Logger =
    Logger.getLogger(classOf[PGjdbcHostnameVerifier].getName)

  override def verify(hostname: String, session: SSLSession): Boolean =
    throw new UnsupportedOperationException(
      "PGjdbcHostnameVerifier.verify should not be called -- libpq handles SSL hostname verification natively."
    )

  def verifyHostName(hostname: String | Null, pattern: String | Null): Boolean =
    throw new UnsupportedOperationException(
      "PGjdbcHostnameVerifier.verifyHostName should not be called -- libpq handles SSL hostname verification natively."
    )
}

object PGjdbcHostnameVerifier {
  val INSTANCE: PGjdbcHostnameVerifier = new PGjdbcHostnameVerifier()

  /** Comparator for hostname patterns: more specific patterns sort higher.
    * Preserved for API compatibility.
    */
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
