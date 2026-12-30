/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import org.postgresql.jdbc.ResourceLock
import org.postgresql.util.{GT, PSQLException, PSQLState}
import org.postgresql.util.internal.FileUtils

import java.security.{KeyStore, KeyStoreException, PrivateKey}
import java.security.cert.{Certificate, X509Certificate}
import javax.security.auth.callback.{Callback, CallbackHandler, PasswordCallback, UnsupportedCallbackException}

class PKCS12KeyManager @throws[PSQLException] (pkcsFile: String, cbh0: CallbackHandler)
    extends BaseX509KeyManager {

  private val cbh: CallbackHandler = cbh0
  private val keyfile: String = pkcsFile
  private val keyStore: KeyStore =
    try {
      KeyStore.getInstance("pkcs12")
    } catch {
      case kse: KeyStoreException =>
        throw new PSQLException(
          GT.tr("Unable to find pkcs12 keystore."),
          PSQLState.CONNECTION_FAILURE,
          kse
        )
    }
  private[ssl] var keystoreLoaded: Boolean = false
  private val lock = new ResourceLock()

  override def getCertificateChain(alias: String): Array[X509Certificate] | Null = {
    try {
      loadKeyStore()
      val certs: Array[Certificate] = keyStore.getCertificateChain(alias)
      if (certs == null) {
        return null
      }
      val x509Certificates = new Array[X509Certificate](certs.length)
      var i = 0
      for (cert <- certs) {
        x509Certificates(i) = cert.asInstanceOf[X509Certificate]
        i += 1
      }
      return x509Certificates
    } catch {
      case kse: Exception =>
        error = new PSQLException(
          GT.tr("Could not find a java cryptographic algorithm: X.509 CertificateFactory not available."),
          PSQLState.CONNECTION_FAILURE,
          kse
        )
    }
    null
  }

  override def getPrivateKey(s: String): PrivateKey | Null = {
    try {
      loadKeyStore()
      val pwdcb = new PasswordCallback(GT.tr("Enter SSL password: "), false)
      cbh.handle(Array[Callback](pwdcb))

      val protParam: KeyStore.ProtectionParameter = new KeyStore.PasswordProtection(pwdcb.getPassword())
      val pkEntry = keyStore.getEntry("user", protParam).asInstanceOf[KeyStore.PrivateKeyEntry]
      if (pkEntry == null) {
        return null
      }
      return pkEntry.getPrivateKey()
    } catch {
      case ioex: Exception =>
        error = new PSQLException(
          GT.tr("Could not read SSL key file {0}.", keyfile),
          PSQLState.CONNECTION_FAILURE,
          ioex
        )
    }
    null
  }

  @throws[Exception]
  private def loadKeyStore(): Unit = {
    val ignore = lock.obtain()
    try {
      if (keystoreLoaded) {
        return
      }
      // We call back for the password
      val pwdcb = new PasswordCallback(GT.tr("Enter SSL password: "), false)
      try {
        cbh.handle(Array[Callback](pwdcb))
      } catch {
        case ucex: UnsupportedCallbackException =>
          if (
            cbh.isInstanceOf[LibPQFactory.ConsoleCallbackHandler] &&
            "Console is not available".equals(ucex.getMessage())
          ) {
            error = new PSQLException(
              GT.tr("Could not read password for SSL key file, console is not available."),
              PSQLState.CONNECTION_FAILURE,
              ucex
            )
          } else {
            error = new PSQLException(
              GT.tr(
                "Could not read password for SSL key file by callbackhandler {0}.",
                cbh.getClass().getName()
              ),
              PSQLState.CONNECTION_FAILURE,
              ucex
            )
          }
      }

      keyStore.load(FileUtils.newBufferedInputStream(keyfile), pwdcb.getPassword())
      keystoreLoaded = true
    } finally {
      ignore.close()
    }
  }
}
