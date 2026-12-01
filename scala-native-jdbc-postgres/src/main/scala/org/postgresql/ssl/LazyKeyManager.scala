/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import org.postgresql.util.{GT, PSQLException, PSQLState}
import org.postgresql.util.internal.FileUtils

import java.io.{FileNotFoundException, IOException, InputStream, RandomAccessFile}
import java.net.Socket
import java.security.{AlgorithmParameters, GeneralSecurityException, Key, KeyFactory, NoSuchAlgorithmException, Principal, PrivateKey}
import java.security.cert.{Certificate, CertificateException, CertificateFactory, X509Certificate}
import java.security.spec.{InvalidKeySpecException, KeySpec, PKCS8EncodedKeySpec}
import java.util.Collection
import javax.crypto.{Cipher, EncryptedPrivateKeyInfo, NoSuchPaddingException, SecretKeyFactory}
import javax.crypto.spec.PBEKeySpec
import javax.net.ssl.X509KeyManager
import javax.security.auth.callback.{Callback, CallbackHandler, PasswordCallback, UnsupportedCallbackException}
import javax.security.auth.x500.X500Principal

/** A Key manager that only loads the keys, if necessary.
  *
  * Constructor. certfile and keyfile can be null, in that case no certificate is presented to the
  * server.
  *
  * @param certfile
  *   certfile
  * @param keyfile
  *   key file
  * @param cbh
  *   callback handler
  * @param defaultfile
  *   default file
  */
class LazyKeyManager(
    certfile: String | Null,
    keyfile: String | Null,
    cbh: CallbackHandler,
    defaultfile: Boolean
) extends X509KeyManager {
  private var cert: Array[X509Certificate] | Null = null
  private var key: PrivateKey | Null = null
  private var error: PSQLException | Null = null

  /** getCertificateChain and getPrivateKey cannot throw exceptions, therefore any exception is
    * stored in [[error]] and can be raised by this method.
    *
    * @throws PSQLException
    *   if any exception is stored in [[error]] and can be raised
    */
  @throws[PSQLException]
  def throwKeyManagerException(): Unit = {
    if (error != null) {
      throw error.nn
    }
  }

  override def chooseClientAlias(
      keyType: Array[String],
      issuers: Array[Principal] | Null,
      socket: Socket | Null
  ): String | Null = {
    if (certfile == null) {
      null
    } else {
      if (issuers == null || issuers.length == 0) {
        // Postgres 8.4 and earlier do not send the list of accepted certificate authorities
        // to the client. See BUG #5468. We only hope, that our certificate will be accepted.
        "user"
      } else {
        // Sending a wrong certificate makes the connection rejected, even, if clientcert=0 in
        // pg_hba.conf.
        // therefore we only send our certificate, if the issuer is listed in issuers
        val certchain = getCertificateChain("user")
        if (certchain == null) {
          null
        } else {
          val cert = certchain(certchain.length - 1)
          val ourissuer: X500Principal = cert.getIssuerX500Principal()
          val certKeyType = cert.getPublicKey().getAlgorithm()
          var keyTypeFound = false
          var found = false
          if (keyType != null && keyType.length > 0) {
            for (kt <- keyType) {
              if (kt.equalsIgnoreCase(certKeyType)) {
                keyTypeFound = true
              }
            }
          } else {
            // If no key types were passed in, assume we don't care
            // about checking that the cert uses a particular key type.
            keyTypeFound = true
          }
          if (keyTypeFound) {
            for (issuer <- issuers.nn) {
              if (ourissuer.equals(issuer)) {
                found = keyTypeFound
              }
            }
          }
          if (found) "user" else null
        }
      }
    }
  }

  override def chooseServerAlias(
      keyType: String,
      issuers: Array[Principal] | Null,
      socket: Socket | Null
  ): String | Null =
    null // We are not a server

  override def getCertificateChain(alias: String): Array[X509Certificate] | Null = {
    if (cert == null && certfile != null) {
      // If certfile is null, we do not load the certificate
      // The certificate must be loaded
      var cf: CertificateFactory = null
      try {
        cf = CertificateFactory.getInstance("X.509")
      } catch {
        case ex: CertificateException =>
          // For some strange reason it throws CertificateException instead of
          // NoSuchAlgorithmException...
          error = new PSQLException(
            GT.tr("Could not find a java cryptographic algorithm: X.509 CertificateFactory not available."),
            PSQLState.CONNECTION_FAILURE,
            ex
          )
          return null
      }
      var certs: Collection[_ <: Certificate] = null
      var certfileStream: InputStream = null
      try {
        certfileStream = FileUtils.newBufferedInputStream(certfile.nn)
        certs = cf.generateCertificates(certfileStream)
      } catch {
        case ioex: FileNotFoundException =>
          if (!defaultfile) { // It is not an error if there is no file at the default location
            error = new PSQLException(
              GT.tr("Could not open SSL certificate file {0}.", certfile),
              PSQLState.CONNECTION_FAILURE,
              ioex
            )
          }
          return null
        case gsex: CertificateException =>
          error = new PSQLException(
            GT.tr("Loading the SSL certificate {0} into a KeyManager failed.", certfile),
            PSQLState.CONNECTION_FAILURE,
            gsex
          )
          return null
      } finally {
        if (certfileStream != null) {
          try {
            certfileStream.close()
          } catch {
            case ioex: IOException =>
              if (!defaultfile) { // It is not an error if there is no file at the default location
                error = new PSQLException(
                  GT.tr("Could not close SSL certificate file {0}.", certfile),
                  PSQLState.CONNECTION_FAILURE,
                  ioex
                )
              }
          }
        }
      }
      cert = certs.toArray(new Array[X509Certificate](0))
    }
    cert
  }

  override def getClientAliases(keyType: String, issuers: Array[Principal] | Null): Array[String] | Null = {
    val alias = chooseClientAlias(Array[String](keyType), issuers, null: Socket)
    if (alias == null) new Array[String](0) else Array[String](alias)
  }

  override def getPrivateKey(alias: String): PrivateKey | Null = {
    try {
      if (key == null && keyfile != null) {
        // If keyfile is null, we do not load the key
        // The private key must be loaded
        val cert = getCertificateChain("user")
        if (cert == null || cert.length == 0) { // We need the certificate for the algorithm
          return null
        }

        var keydata: Array[Byte] = null
        try {
          keydata = LazyKeyManager.readFileFully(keyfile.nn)
        } catch {
          case ex: FileNotFoundException =>
            if (!defaultfile) {
              // It is not an error if there is no file at the default location
              throw ex
            }
            return null
        }

        val kf = KeyFactory.getInstance(cert(0).getPublicKey().getAlgorithm())
        try {
          val pkcs8KeySpec: KeySpec = new PKCS8EncodedKeySpec(keydata)
          key = kf.generatePrivate(pkcs8KeySpec)
        } catch {
          case ex: InvalidKeySpecException =>
            // The key might be password protected
            val ePKInfo = new EncryptedPrivateKeyInfo(keydata)
            var cipher: Cipher = null
            try {
              cipher = Cipher.getInstance(ePKInfo.getAlgName())
            } catch {
              case npex: NoSuchPaddingException =>
                // Why is it not a subclass of NoSuchAlgorithmException?
                throw new NoSuchAlgorithmException(npex.getMessage(), npex)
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
                return null
            }
            try {
              val pbeKeySpec = new PBEKeySpec(pwdcb.getPassword())
              pwdcb.clearPassword()
              // Now create the Key from the PBEKeySpec
              val skFac = SecretKeyFactory.getInstance(ePKInfo.getAlgName())
              val pbeKey: Key = skFac.generateSecret(pbeKeySpec)
              // Extract the iteration count and the salt
              val algParams: AlgorithmParameters = ePKInfo.getAlgParameters()
              cipher.init(Cipher.DECRYPT_MODE, pbeKey, algParams)
              // Decrypt the encrypted private key into a PKCS8EncodedKeySpec
              val pkcs8KeySpec: KeySpec = ePKInfo.getKeySpec(cipher)
              key = kf.generatePrivate(pkcs8KeySpec)
            } catch {
              case ikex: GeneralSecurityException =>
                error = new PSQLException(
                  GT.tr("Could not decrypt SSL key file {0}.", keyfile),
                  PSQLState.CONNECTION_FAILURE,
                  ikex
                )
                return null
            }
        }
      }
    } catch {
      case ioex: IOException =>
        error = new PSQLException(
          GT.tr("Could not read SSL key file {0}.", keyfile),
          PSQLState.CONNECTION_FAILURE,
          ioex
        )
      case ex: NoSuchAlgorithmException =>
        error = new PSQLException(
          GT.tr("Could not find a java cryptographic algorithm: {0}.", ex.getMessage()),
          PSQLState.CONNECTION_FAILURE,
          ex
        )
        return null
    }

    key
  }

  override def getServerAliases(keyType: String, issuers: Array[Principal] | Null): Array[String] | Null =
    new Array[String](0)
}

object LazyKeyManager {
  @throws[IOException]
  private def readFileFully(path: String): Array[Byte] = {
    val raf = new RandomAccessFile(path, "r")
    try {
      val ret = new Array[Byte](raf.length().toInt)
      raf.readFully(ret)
      ret
    } finally {
      raf.close()
    }
  }
}
