/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import org.postgresql.PGProperty
import org.postgresql.jdbc.SslMode
import org.postgresql.ssl.NonValidatingFactory.NonValidatingTM
import org.postgresql.util.{GT, ObjectFactory, PSQLException, PSQLState}
import org.postgresql.util.internal.FileUtils
import org.postgresql.util.internal.Nullness.castNonNull

import java.io.{FileNotFoundException, IOException, InputStream}
import java.security.{GeneralSecurityException, KeyManagementException, KeyStore, KeyStoreException, NoSuchAlgorithmException}
import java.security.cert.{Certificate, CertificateFactory}
import java.util.{Locale, Properties}
import javax.net.ssl.{KeyManager, SSLContext, TrustManager, TrustManagerFactory}
import javax.security.auth.callback.{Callback, CallbackHandler, PasswordCallback, UnsupportedCallbackException}

/** Provide an SSLSocketFactory that is compatible with the libpq behaviour.
  *
  * @param info
  *   the connection parameters The following parameters are used:
  *   sslmode,sslcert,sslkey,sslrootcert,sslhostnameverifier,sslpasswordcallback,sslpassword
  * @throws PSQLException
  *   if security error appears when initializing factory
  */
class LibPQFactory @throws[PSQLException] (info: Properties) extends WrappedFactory {

  private[ssl] var km: KeyManager | Null = null
  private[ssl] var defaultfile: Boolean = false

  @throws[PSQLException]
  private def getCallbackHandler(info: Properties): CallbackHandler = {
    // Determine the callback handler
    var cbh: CallbackHandler = null
    val sslpasswordcallback = PGProperty.SSL_PASSWORD_CALLBACK.getOrDefault(info)
    if (sslpasswordcallback != null) {
      try {
        cbh = ObjectFactory.instantiate(classOf[CallbackHandler], sslpasswordcallback, info, false, null)
      } catch {
        case e: Exception =>
          throw new PSQLException(
            GT.tr(
              "The password callback class provided {0} could not be instantiated.",
              sslpasswordcallback
            ),
            PSQLState.CONNECTION_FAILURE,
            e
          )
      }
    } else {
      cbh = new LibPQFactory.ConsoleCallbackHandler(PGProperty.SSL_PASSWORD.getOrDefault(info))
    }
    cbh
  }

  private def getCertFilePath(defaultdir: String, info: Properties): String = {
    // Load the client's certificate and key
    var sslcertfile = PGProperty.SSL_CERT.getOrDefault(info)
    if (sslcertfile == null) { // Fall back to default
      defaultfile = true
      sslcertfile = defaultdir + "postgresql.crt"
    }
    sslcertfile
  }

  @throws[PSQLException]
  private def initPk8(sslkeyfile: String, defaultdir: String, info: Properties): Unit = {
    val sslcertfile = getCertFilePath(defaultdir, info)
    // If the properties are empty, give null to prevent client key selection
    km = new LazyKeyManager(
      if ("".equals(sslcertfile)) null else sslcertfile,
      if ("".equals(sslkeyfile)) null else sslkeyfile,
      getCallbackHandler(info),
      defaultfile
    )
  }

  @throws[PSQLException]
  private def initP12(sslkeyfile: String, info: Properties): Unit =
    km = new PKCS12KeyManager(sslkeyfile, getCallbackHandler(info))

  @throws[PSQLException]
  private def initPEM(sslKeyFile: String, defaultdir: String, info: Properties): Unit = {
    try {
      val sslCertFile = getCertFilePath(defaultdir, info)
      val algorithm = castNonNull(PGProperty.PEM_KEY_ALGORITHM.getOrDefault(info))
      km = new PEMKeyManager(sslKeyFile, sslCertFile, algorithm)
    } catch {
      case ex: Exception =>
        throw new PSQLException(
          GT.tr("Could not initialize PEMKeyManager."),
          PSQLState.CONNECTION_FAILURE,
          ex
        )
    }
  }

  locally {
    try {
      val ctx = SSLContext.getInstance("TLS") // or "SSL" ?

      // Determining the default file location
      val pathsep = System.getProperty("file.separator")
      var defaultdir: String = null

      if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("windows")) { // It is Windows
        defaultdir = System.getenv("APPDATA") + pathsep + "postgresql" + pathsep
      } else {
        defaultdir = System.getProperty("user.home") + pathsep + ".postgresql" + pathsep
      }

      var sslkeyfile = PGProperty.SSL_KEY.getOrDefault(info)
      if (sslkeyfile == null) { // Fall back to default
        defaultfile = true
        sslkeyfile = defaultdir + "postgresql.pk8"
      }

      if (sslkeyfile.endsWith(".p12") || sslkeyfile.endsWith(".pfx")) {
        initP12(sslkeyfile, info)
      } else if (sslkeyfile.endsWith(".key") || sslkeyfile.endsWith(".pem")) {
        initPEM(sslkeyfile, defaultdir, info)
      } else {
        initPk8(sslkeyfile, defaultdir, info)
      }

      var tm: Array[TrustManager] = null
      val sslMode = SslMode.of(info)
      if (!sslMode.verifyCertificate()) {
        // server validation is not required
        tm = Array[TrustManager](new NonValidatingTM())
      } else {
        // Load the server certificate

        val tmf = TrustManagerFactory.getInstance("PKIX")
        var ks: KeyStore = null
        try {
          ks = KeyStore.getInstance("jks")
        } catch {
          case e: KeyStoreException =>
            // this should never happen
            throw new NoSuchAlgorithmException("jks KeyStore not available")
        }
        var sslrootcertfile = PGProperty.SSL_ROOT_CERT.getOrDefault(info)
        if (sslrootcertfile == null) { // Fall back to default
          sslrootcertfile = defaultdir + "root.crt"
        }
        var is: InputStream = null
        try {
          is = FileUtils.newBufferedInputStream(sslrootcertfile) // NOSONAR
        } catch {
          case ex: FileNotFoundException =>
            throw new PSQLException(
              GT.tr("Could not open SSL root certificate file {0}.", sslrootcertfile),
              PSQLState.CONNECTION_FAILURE,
              ex
            )
        }
        try {
          val cf = CertificateFactory.getInstance("X.509")
          // Certificate[] certs = cf.generateCertificates(is).toArray(new Certificate[]{}); //Does
          // not work in java 1.4
          val certs: Array[Object] = cf.generateCertificates(is).toArray(new Array[Certificate](0)).asInstanceOf[Array[Object]]
          ks.load(null, null)
          var i = 0
          while (i < certs.length) {
            ks.setCertificateEntry("cert" + i, certs(i).asInstanceOf[Certificate])
            i += 1
          }
          tmf.init(ks)
        } catch {
          case ioex: IOException =>
            throw new PSQLException(
              GT.tr("Could not read SSL root certificate file {0}.", sslrootcertfile),
              PSQLState.CONNECTION_FAILURE,
              ioex
            )
          case gsex: GeneralSecurityException =>
            throw new PSQLException(
              GT.tr("Loading the SSL root certificate {0} into a TrustManager failed.", sslrootcertfile),
              PSQLState.CONNECTION_FAILURE,
              gsex
            )
        } finally {
          try {
            is.close()
          } catch {
            case e: IOException => /* ignore */
          }
        }
        tm = tmf.getTrustManagers()
      }

      // finally we can initialize the context
      try {
        val km = this.km
        ctx.init(if (km == null) null else Array[KeyManager](km.nn), tm, null)
      } catch {
        case ex: KeyManagementException =>
          throw new PSQLException(
            GT.tr("Could not initialize SSL context."),
            PSQLState.CONNECTION_FAILURE,
            ex
          )
      }

      factory = ctx.getSocketFactory()
    } catch {
      case ex: NoSuchAlgorithmException =>
        throw new PSQLException(
          GT.tr("Could not find a java cryptographic algorithm: {0}.", ex.getMessage()),
          PSQLState.CONNECTION_FAILURE,
          ex
        )
    }
  }

  /** Propagates any exception from [[LazyKeyManager]].
    *
    * @throws PSQLException
    *   if there is an exception to propagate
    */
  @throws[PSQLException]
  def throwKeyManagerException(): Unit = {
    if (km != null) {
      km match {
        case k: LazyKeyManager => k.throwKeyManagerException()
        case _                 =>
      }
      km match {
        case k: PKCS12KeyManager => k.throwKeyManagerException()
        case _                   =>
      }
      km match {
        case k: PEMKeyManager => k.throwKeyManagerException()
        case _                =>
      }
    }
  }
}

object LibPQFactory {

  /** A CallbackHandler that reads the password from the console or returns the password given to
    * its constructor.
    */
  class ConsoleCallbackHandler private[ssl] (password: String | Null) extends CallbackHandler {
    private var passwordChars: Array[Char] | Null = null

    if (password != null) {
      this.passwordChars = password.toCharArray()
    }

    /** Handles the callbacks.
      *
      * @param callbacks
      *   The callbacks to handle
      * @throws UnsupportedCallbackException
      *   If the console is not available or other than PasswordCallback is supplied
      */
    @throws[IOException]
    @throws[UnsupportedCallbackException]
    override def handle(callbacks: Array[Callback]): Unit = {
      // Scala Native: javalib has no java.io.Console and System.console() cannot be added to its
      // java.lang.System, so the console is always reported as unavailable (decided 2026-11-18,
      // docs/SSL.md 5.7 and 8.3; a real /dev/tty console is a TODO.md item). pgjdbc reads the
      // password with cons.readPassword("%s", prompt) when there is a console and no password.
      val consoleAvailable = false
      val password = this.passwordChars
      if (!consoleAvailable && password == null) {
        throw new UnsupportedCallbackException(callbacks(0), "Console is not available")
      }
      for (callback <- callbacks) {
        if (!callback.isInstanceOf[PasswordCallback]) {
          throw new UnsupportedCallbackException(callback)
        }
        val pwdCallback = callback.asInstanceOf[PasswordCallback]
        if (password != null) {
          pwdCallback.setPassword(password.nn)
        } else {
          // It is used instead of cons.readPassword(prompt), because the prompt may contain '%'
          // characters
          // Scala Native: unreachable while there is no console (see above); pgjdbc:
          // pwdCallback.setPassword(castNonNull(cons, "System.console()").readPassword("%s", pwdCallback.getPrompt()))
          throw new UnsupportedCallbackException(callback, "Console is not available")
        }
      }
    }
  }
}
