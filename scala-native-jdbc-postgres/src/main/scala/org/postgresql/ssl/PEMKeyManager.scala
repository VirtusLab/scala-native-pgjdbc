/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.io.InputStream
import java.nio.file.{Files, Path, Paths}
import java.security.{KeyFactory, PrivateKey}
import java.security.cert.{Certificate, CertificateFactory, X509Certificate}
import java.security.spec.PKCS8EncodedKeySpec
import java.util.{ArrayList, Arrays, Base64, Collection, List => JList}

class PEMKeyManager(pemKeyPath: String, pemCertsPath: String, keyAlgorithm0: String)
    extends BaseX509KeyManager {

  private val keyFilePath: String = pemKeyPath
  private val certFilePath: String = pemCertsPath
  private val keyAlgorithm: String = keyAlgorithm0

  override def getPrivateKey(s: String): PrivateKey | Null = {
    try {
      val keyPath: Path = Paths.get(keyFilePath)

      // Validate file permissions before reading
      BaseX509KeyManager.validateKeyFilePermissions(keyPath)

      val lines: JList[String] = Files.readAllLines(keyPath)
      val keyContent = new java.lang.StringBuilder()
      var done = false
      val it = lines.iterator()
      while (!done && it.hasNext()) {
        val line = it.next()
        // as we are using PKCS#8 format, we just expect "BEGIN PRIVATE KEY" as the start of the key
        // ref: https://datatracker.ietf.org/doc/html/rfc5208#section-5
        if (line.contains("BEGIN PRIVATE KEY")) {
          // ignore the start of the key
        } else if (line.contains("END PRIVATE KEY")) {
          // as we are using PKCS#8 format, we just expect "END PRIVATE KEY" as the end of the key
          // ref: https://datatracker.ietf.org/doc/html/rfc5208#section-5
          // stop reading after we encounter end of the key
          done = true
        } else {
          keyContent.append(line.trim())
        }
      }
      val privateKeyDERBytes = Base64.getDecoder().decode(keyContent.toString())
      val keySpec = new PKCS8EncodedKeySpec(privateKeyDERBytes)
      val kf = KeyFactory.getInstance(this.keyAlgorithm)
      // to prevent security attacks, lets wipe out the contents of variables holding sensitive data
      Arrays.fill(privateKeyDERBytes, 0.toByte)
      var i = 0
      while (i < keyContent.length()) {
        keyContent.setCharAt(i, '\u0000')
        i += 1
      }
      return kf.generatePrivate(keySpec)
    } catch {
      case e: Exception =>
        error = new PSQLException(GT.tr("Could not load the private key"), PSQLState.CONNECTION_FAILURE, e)
    }
    null
  }

  override def getCertificateChain(alias: String): Array[X509Certificate] | Null = {
    try {
      // try-with-resources: a close() failure is suppressed when the body already failed
      val inStream: InputStream = Files.newInputStream(Paths.get(this.certFilePath))
      var primary: Throwable = null
      try {
        val cf = CertificateFactory.getInstance("X.509")
        val certs: Collection[_ <: Certificate] = cf.generateCertificates(inStream)
        val certChain: JList[X509Certificate] = new ArrayList[X509Certificate]()
        val it = certs.iterator()
        while (it.hasNext()) {
          it.next() match {
            case cert: X509Certificate => certChain.add(cert)
            case _                     =>
          }
        }
        return certChain.toArray(new Array[X509Certificate](0))
      } catch {
        case t: Throwable => { primary = t; throw t }
      } finally {
        if (primary == null) inStream.close()
        else {
          try inStream.close()
          catch { case c: Throwable => primary.addSuppressed(c) }
        }
      }
    } catch {
      case e: Exception =>
        error = new PSQLException(GT.tr("Could not load cert chain"), PSQLState.CONNECTION_FAILURE, e)
    }
    null
  }
}
