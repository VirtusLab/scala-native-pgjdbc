/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import org.postgresql.util.GT
import org.postgresql.util.internal.FileUtils

import java.io.{BufferedInputStream, ByteArrayInputStream, IOException, InputStream}
import java.nio.charset.StandardCharsets
import java.security.{GeneralSecurityException, KeyStore}
import java.security.cert.{CertificateException, CertificateFactory, X509Certificate}
import java.util.UUID
import javax.net.ssl.{SSLContext, TrustManager, TrustManagerFactory, X509TrustManager}

/** Provides a SSLSocketFactory that authenticates the remote server against an explicit pre-shared
  * SSL certificate. This is more secure than using the NonValidatingFactory as it prevents "man in
  * the middle" attacks. It is also more secure than relying on a central CA signing your server's
  * certificate as it pins the server's certificate.
  *
  * This class requires a single String parameter specified by setting the connection property
  * `sslfactoryarg`. The value of this property is the PEM-encoded remote server's SSL certificate.
  *
  * Where the certificate is loaded from is based upon the prefix of the `sslfactoryarg` property.
  * The following table lists the valid set of prefixes.
  *
  * | Prefix                        | Example                     | Explanation                                                  |
  * |:------------------------------|:----------------------------|:-------------------------------------------------------------|
  * | `classpath:`                  | `classpath:ssl/server.crt`  | Loaded from the classpath.                                   |
  * | `file:`                       | `file:/foo/bar/server.crt`  | Loaded from the filesystem.                                  |
  * | `env:`                        | `env:mydb_cert`             | Loaded from string value of the `mydb_cert` environment variable. |
  * | `sys:`                        | `sys:mydb_cert`             | Loaded from string value of the `mydb_cert` system property. |
  * | `-----BEGIN CERTIFICATE------` | `-----BEGIN CERTIFICATE----- MIIDQzCCAqygAwIBAgIJAOd1tlfiGoEoMA0GCSqGSIb3DQEBBQUAMHUxCzAJBgNV [... truncated ...] UCmmYqgiVkAGWRETVo+byOSDZ4swb10= -----END CERTIFICATE-----` | Loaded from string value of the argument. |
  */
class SingleCertValidatingFactory @throws[GeneralSecurityException] (sslFactoryArg: String)
    extends WrappedFactory {
  import SingleCertValidatingFactory._

  locally {
    if (sslFactoryArg == null || "".equals(sslFactoryArg)) {
      throw new GeneralSecurityException(GT.tr("The sslfactoryarg property may not be empty."))
    }
    var in: InputStream = null
    try {
      if (sslFactoryArg.startsWith(FILE_PREFIX)) {
        val path = sslFactoryArg.substring(FILE_PREFIX.length())
        in = FileUtils.newBufferedInputStream(path)
      } else if (sslFactoryArg.startsWith(CLASSPATH_PREFIX)) {
        val path = sslFactoryArg.substring(CLASSPATH_PREFIX.length())
        // Scala Native: there are no class loaders (Thread.getContextClassLoader returns null), so
        // pgjdbc's fallback branch runs: Class.getResourceAsStream, which finds the resources
        // embedded at link time (nativeConfig.withEmbedResources).
        val classLoader = Thread.currentThread().getContextClassLoader()
        var inputStream: InputStream = null
        if (classLoader != null) {
          inputStream = classLoader.getResourceAsStream(path)
          if (inputStream == null) {
            throw new IllegalArgumentException(
              GT.tr(
                "Unable to find resource {0} via Thread contextClassLoader {1}",
                path,
                classLoader
              )
            )
          }
        } else {
          inputStream = getClass().getResourceAsStream(path)
          if (inputStream == null) {
            throw new IllegalArgumentException(
              GT.tr(
                "Unable to find resource {0} via class {1} ClassLoader {2}",
                path,
                getClass(),
                getClass().getClassLoader()
              )
            )
          }
        }
        in = new BufferedInputStream(inputStream)
      } else if (sslFactoryArg.startsWith(ENV_PREFIX)) {
        val name = sslFactoryArg.substring(ENV_PREFIX.length())
        val cert = System.getenv(name)
        if (cert == null || "".equals(cert)) {
          throw new GeneralSecurityException(
            GT.tr(
              "The environment variable containing the server's SSL certificate must not be empty."
            )
          )
        }
        in = new ByteArrayInputStream(cert.getBytes(StandardCharsets.UTF_8))
      } else if (sslFactoryArg.startsWith(SYS_PROP_PREFIX)) {
        val name = sslFactoryArg.substring(SYS_PROP_PREFIX.length())
        val cert = System.getProperty(name)
        if (cert == null || "".equals(cert)) {
          throw new GeneralSecurityException(
            GT.tr(
              "The system property containing the server's SSL certificate must not be empty."
            )
          )
        }
        in = new ByteArrayInputStream(cert.getBytes(StandardCharsets.UTF_8))
      } else if (sslFactoryArg.startsWith("-----BEGIN CERTIFICATE-----")) {
        in = new ByteArrayInputStream(sslFactoryArg.getBytes(StandardCharsets.UTF_8))
      } else {
        throw new GeneralSecurityException(
          GT.tr(
            "The sslfactoryarg property must start with the prefix file:, classpath:, env:, sys:, or -----BEGIN CERTIFICATE-----."
          )
        )
      }

      val ctx = SSLContext.getInstance("TLS")
      ctx.init(null, Array[TrustManager](new SingleCertTrustManager(in)), null)
      factory = ctx.getSocketFactory()
    } catch {
      case e: RuntimeException => throw e
      case e: Exception =>
        e match {
          case gse: GeneralSecurityException => throw gse
          case _ =>
            throw new GeneralSecurityException(GT.tr("An error occurred reading the certificate"), e)
        }
    } finally {
      if (in != null) {
        try {
          in.close()
        } catch {
          case _: Exception => // ignore
        }
      }
    }
  }
}

object SingleCertValidatingFactory {
  private val FILE_PREFIX = "file:"
  private val CLASSPATH_PREFIX = "classpath:"
  private val ENV_PREFIX = "env:"
  private val SYS_PROP_PREFIX = "sys:"

  class SingleCertTrustManager @throws[IOException] @throws[GeneralSecurityException] (in: InputStream)
      extends X509TrustManager {
    private[ssl] var cert: X509Certificate = _
    private[ssl] var trustManager: X509TrustManager = _

    locally {
      val ks = KeyStore.getInstance(KeyStore.getDefaultType())
      // Note: KeyStore requires it be loaded even if you don't load anything into it:
      ks.load(null: KeyStore.LoadStoreParameter)
      val cf = CertificateFactory.getInstance("X509")
      cert = cf.generateCertificate(in).asInstanceOf[X509Certificate]
      ks.setCertificateEntry(UUID.randomUUID().toString(), cert)
      val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
      tmf.init(ks)
      val it = tmf.getTrustManagers().iterator
      while (trustManager == null && it.hasNext) {
        it.next() match {
          case tm: X509TrustManager => trustManager = tm
          case _                    =>
        }
      }
      if (trustManager == null) {
        throw new GeneralSecurityException(GT.tr("No X509TrustManager found"))
      }
    }

    @throws[CertificateException]
    override def checkClientTrusted(chain: Array[X509Certificate], authType: String): Unit = ()

    @throws[CertificateException]
    override def checkServerTrusted(chain: Array[X509Certificate], authType: String): Unit =
      trustManager.checkServerTrusted(chain, authType)

    override def getAcceptedIssuers(): Array[X509Certificate] = Array[X509Certificate](cert)
  }
}
