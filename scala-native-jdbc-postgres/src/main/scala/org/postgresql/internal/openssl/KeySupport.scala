/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.{InvalidKeyException, Key}
import java.security.spec.InvalidKeySpecException
import java.util.Arrays

import scala.scalanative.unsafe._

import LibX509._

/** OpenSSL helpers for private and public keys, encrypted PKCS#8 and PKCS#12 files. Not part of
  * pgjdbc; backs `KeyFactory`, `KeyStore` and the PBE carrier `Cipher` (docs/SSL.md 5.5).
  */
object KeySupport {

  @volatile private var legacyLoaded = false

  /** Loads OpenSSL's `legacy` provider (PKCS#5 v1.5 / PKCS#12 PBE ciphers such as DES and RC2),
    * plus `default`, which loading any provider explicitly would otherwise disable. Returns false
    * when it was loaded before or cannot be loaded (the module is missing).
    */
  def loadLegacyProvider(): Boolean = synchronized {
    if (legacyLoaded) false
    else {
      legacyLoaded = true
      Zone.acquire { implicit z =>
        val legacy = OSSL_PROVIDER_load(null, toCString("legacy"))
        OSSL_PROVIDER_load(null, toCString("default"))
        ERR_clear_error()
        legacy != null
      }
    }
  }

  /** `chars` as NUL-terminated UTF-8, for OpenSSL password arguments. */
  private def passwordBytes(chars: Array[Char]): Array[Byte] = {
    val bb = StandardCharsets.UTF_8.encode(java.nio.CharBuffer.wrap(chars))
    val out = new Array[Byte](bb.remaining() + 1)
    bb.get(out, 0, bb.remaining())
    out
  }

  /** Runs `f` with an `EVP_PKEY*` decoded from PKCS#8 DER; null when it does not decode. */
  def withPkcs8[A](der: Array[Byte])(f: Ptr[Byte] => A): A = {
    ERR_clear_error()
    val pkey = X509Support.d2i(der)((pp, n) => d2i_AutoPrivateKey(null, pp, n))
    try f(pkey)
    finally {
      if (pkey != null) EVP_PKEY_free(pkey)
      ERR_clear_error()
    }
  }

  /** PKCS#8 `PrivateKeyInfo` DER of an `EVP_PKEY*`. */
  def pkcs8Of(pkey: Ptr[Byte]): Array[Byte] = {
    val p8 = EVP_PKEY2PKCS8(pkey)
    if (p8 == null) throw new IllegalStateException("cannot encode key: " + X509Support.errors())
    try X509Support.i2d(pp => i2d_PKCS8_PRIV_KEY_INFO(p8, pp))
    finally PKCS8_PRIV_KEY_INFO_free(p8)
  }

  /** Decodes PKCS#8 DER into a key; `expectedAlgorithm` (a JDK name, or null) must match. */
  @throws[InvalidKeySpecException]
  def privateKey(der: Array[Byte], expectedAlgorithm: String): OpenSslPrivateKey =
    withPkcs8(der) { pkey =>
      if (pkey == null)
        throw new InvalidKeySpecException(
          "Inappropriate key specification: " + X509Support.errorsOr("invalid PKCS#8 encoding")
        )
      val alg = X509Support.keyAlgorithm(pkey)
      if (expectedAlgorithm != null && !sameAlgorithm(expectedAlgorithm, alg))
        throw new InvalidKeySpecException(
          "Inappropriate key specification: expected a " + expectedAlgorithm + " key, found " + alg
        )
      new OpenSslPrivateKey(alg, pkcs8Of(pkey))
    }

  /** Decodes X.509 `SubjectPublicKeyInfo` DER into a key. */
  @throws[InvalidKeySpecException]
  def publicKey(der: Array[Byte], expectedAlgorithm: String): OpenSslPublicKey = {
    ERR_clear_error()
    val pkey = X509Support.d2i(der)((pp, n) => d2i_PUBKEY(null, pp, n))
    if (pkey == null)
      throw new InvalidKeySpecException(
        "Inappropriate key specification: " + X509Support.errorsOr("invalid X.509 encoding")
      )
    try {
      val alg = X509Support.keyAlgorithm(pkey)
      if (expectedAlgorithm != null && !sameAlgorithm(expectedAlgorithm, alg))
        throw new InvalidKeySpecException(
          "Inappropriate key specification: expected a " + expectedAlgorithm + " key, found " + alg
        )
      new OpenSslPublicKey(alg, X509Support.i2d(pp => i2d_PUBKEY(pkey, pp)))
    } finally EVP_PKEY_free(pkey)
  }

  /** JDK algorithm names and their aliases (`KeyFactory.getInstance` takes either). */
  def sameAlgorithm(requested: String, actual: String): Boolean = {
    val r = requested.toUpperCase(java.util.Locale.ROOT)
    val a = actual.toUpperCase(java.util.Locale.ROOT)
    r == a || (a == "EDDSA" && (r == "ED25519" || r == "ED448")) ||
      (a == "XDH" && (r == "X25519" || r == "X448")) ||
      (a == "EC" && r == "ECDSA") || (a == "DH" && r == "DIFFIEHELLMAN")
  }

  /** Runs `f` with an `EVP_PKEY*` for `key` (from its X.509 encoding). */
  @throws[InvalidKeyException]
  def withPublicKey[A](key: Key)(f: Ptr[Byte] => A): A = {
    val der = if (key == null) null else key.getEncoded()
    val pkey = X509Support.d2i(der)((pp, n) => d2i_PUBKEY(null, pp, n))
    if (pkey == null) {
      LibX509.ERR_clear_error()
      throw new InvalidKeyException("Unsupported public key: " + key)
    }
    try f(pkey)
    finally EVP_PKEY_free(pkey)
  }

  /** Decrypts an `EncryptedPrivateKeyInfo` (PBES2 or PKCS#5/#12 PBE) to PKCS#8 DER. */
  @throws[InvalidKeySpecException]
  def decryptPkcs8(encryptedInfo: Array[Byte], password: Array[Char]): Array[Byte] = {
    def attempt(): Array[Byte] = {
      ERR_clear_error()
      val sig = X509Support.d2i(encryptedInfo)((pp, n) => d2i_X509_SIG(null, pp, n))
      if (sig == null) null
      else
        try {
          val pass = passwordBytes(if (password == null) new Array[Char](0) else password)
          try {
            val p8 = PKCS8_decrypt(sig, pass.at(0), pass.length - 1)
            if (p8 == null) null
            else
              try X509Support.i2d(pp => i2d_PKCS8_PRIV_KEY_INFO(p8, pp))
              finally PKCS8_PRIV_KEY_INFO_free(p8)
          } finally Arrays.fill(pass, 0.toByte)
        } finally X509_SIG_free(sig)
    }
    var out = attempt()
    if (out == null) {
      val err = X509Support.errors()
      if (err.contains("unsupported") && loadLegacyProvider()) out = attempt()
      if (out == null)
        throw new InvalidKeySpecException(
          "Cannot retrieve the PKCS8EncodedKeySpec: " + (if (err.isEmpty) X509Support.errors() else err)
        )
    }
    out
  }

  /** The contents of a PKCS#12 file. */
  final class Pkcs12(
      val key: OpenSslPrivateKey, // null when the file holds only certificates
      val keyAlias: String,
      val chain: List[Array[Byte]], // leaf first, when there is a key
      val others: List[(String, Array[Byte])] // certificates not in the key's chain, with aliases
  )

  /** Parses a PKCS#12 file with `PKCS12_parse`; a wrong password or a corrupt file is an
    * `IOException`, as from the JDK's `KeyStore.load`.
    */
  @throws[IOException]
  def parsePkcs12(bytes: Array[Byte], password: Array[Char]): Pkcs12 =
    if (password == null) parsePkcs12WithoutPassword(bytes) else parsePkcs12WithPassword(bytes, password)

  /** `KeyStore.load(stream, null)`: as the JDK, the integrity check is skipped and only what is
    * not encrypted is read. Scala Native: unencrypted certificate bags become trusted certificate
    * entries; key bags are skipped (the JDK keeps them encrypted, to be decrypted by `getKey`).
    */
  @throws[IOException]
  private def parsePkcs12WithoutPassword(bytes: Array[Byte]): Pkcs12 = {
    ERR_clear_error()
    X509Support.withBio(bytes) { bio =>
      val p12 = d2i_PKCS12_bio(bio, null)
      if (p12 == null) throw new IOException("Invalid keystore format: " + X509Support.errors())
      try {
        val certs = List.newBuilder[(String, Array[Byte])]
        val safes = PKCS12_unpack_authsafes(p12)
        if (safes == null) throw new IOException("Invalid keystore format: " + X509Support.errors())
        try {
          var i = 0
          val n = OPENSSL_sk_num(safes)
          while (i < n) {
            val bags = PKCS12_unpack_p7data(OPENSSL_sk_value(safes, i)) // null for encrypted data
            if (bags != null) {
              var j = 0
              val m = OPENSSL_sk_num(bags)
              while (j < m) {
                val bag = OPENSSL_sk_value(bags, j)
                if (PKCS12_SAFEBAG_get_nid(bag) == Const.NID_certBag) {
                  val x = PKCS12_SAFEBAG_get1_cert(bag)
                  if (x != null) {
                    val nameC = PKCS12_get_friendlyname(bag)
                    val name =
                      if (nameC == null) null
                      else {
                        val s = fromCString(nameC, StandardCharsets.UTF_8).toLowerCase(java.util.Locale.ROOT)
                        CRYPTO_free(nameC, null, 0)
                        s
                      }
                    try certs += ((name, X509Support.x509ToDer(x)))
                    finally X509_free(x)
                  }
                }
                PKCS12_SAFEBAG_free(bag)
                j += 1
              }
              OPENSSL_sk_free(bags)
            }
            PKCS7_free(OPENSSL_sk_value(safes, i))
            i += 1
          }
        } finally OPENSSL_sk_free(safes)
        ERR_clear_error()
        val others = certs.result().zipWithIndex.map { case ((a, der), i) =>
          (if (a == null) Integer.toString(i + 1) else a, der)
        }
        new Pkcs12(null, null, Nil, others)
      } finally PKCS12_free(p12)
    }
  }

  @throws[IOException]
  private def parsePkcs12WithPassword(bytes: Array[Byte], password: Array[Char]): Pkcs12 = {
    def attempt(): Either[String, Pkcs12] = {
      ERR_clear_error()
      X509Support.withBio(bytes) { bio =>
        val p12 = d2i_PKCS12_bio(bio, null)
        if (p12 == null) Left("not a PKCS#12 file: " + X509Support.errors())
        else
          try {
            val pkey = stackalloc[Ptr[Byte]]()
            val cert = stackalloc[Ptr[Byte]]()
            val ca = stackalloc[Ptr[Byte]]()
            !pkey = null
            !cert = null
            !ca = null
            val pass = passwordBytes(password)
            val ok =
              try PKCS12_parse(p12, pass.at(0), pkey, cert, ca)
              finally Arrays.fill(pass, 0.toByte)
            if (ok != 1) Left(X509Support.errorsOr("PKCS12_parse failed"))
            else
              try Right(collect(!pkey, !cert, !ca))
              finally {
                if (!pkey != null) EVP_PKEY_free(!pkey)
                if (!cert != null) X509_free(!cert)
                if (!ca != null) {
                  var i = 0
                  val n = OPENSSL_sk_num(!ca)
                  while (i < n) { X509_free(OPENSSL_sk_value(!ca, i)); i += 1 }
                  OPENSSL_sk_free(!ca)
                }
              }
          } finally PKCS12_free(p12)
      }
    }
    attempt() match {
      case Right(p) => p
      case Left(err) =>
        val retried =
          if (err.contains("unsupported") && loadLegacyProvider()) attempt() else Left(err)
        retried match {
          case Right(p) => p
          case Left(e) =>
            val ioe =
              if (e.contains("mac verify failure") || e.contains("invalid password"))
                new IOException("keystore password was incorrect")
              else new IOException("Invalid keystore format: " + e)
            ioe.initCause(new java.security.UnrecoverableKeyException(e))
            throw ioe
        }
    }
  }

  private def alias(x: Ptr[Byte]): String = {
    val len = stackalloc[CInt]()
    val p = X509_alias_get0(x, len)
    if (p == null) null
    else new String(X509Support.copyOut(p, !len), StandardCharsets.UTF_8).toLowerCase(java.util.Locale.ROOT)
  }

  private def collect(pkey: Ptr[Byte], cert: Ptr[Byte], ca: Ptr[Byte]): Pkcs12 = {
    val cas = List.newBuilder[(String, Array[Byte], Array[Byte], Array[Byte])] // alias, der, subject, issuer
    if (ca != null) {
      var i = 0
      val n = OPENSSL_sk_num(ca)
      while (i < n) {
        val x = OPENSSL_sk_value(ca, i)
        cas += ((
          alias(x),
          X509Support.x509ToDer(x),
          X509Support.nameToDer(X509_get_subject_name(x)),
          X509Support.nameToDer(X509_get_issuer_name(x))
        ))
        i += 1
      }
    }
    var remaining = cas.result()
    if (pkey == null || cert == null) {
      val others = remaining.zipWithIndex.map { case ((a, der, _, _), i) =>
        (if (a == null) Integer.toString(i + 1) else a, der)
      }
      new Pkcs12(null, null, Nil, others)
    } else {
      val key = new OpenSslPrivateKey(X509Support.keyAlgorithm(pkey), pkcs8Of(pkey))
      val keyAlias = Option(alias(cert)).getOrElse("1")
      // the key's chain: follow issuer names through the other certificates, as the JDK does
      val chain = List.newBuilder[Array[Byte]]
      chain += X509Support.x509ToDer(cert)
      var issuer = X509Support.nameToDer(X509_get_issuer_name(cert))
      var subject = X509Support.nameToDer(X509_get_subject_name(cert))
      var continue = !X509Support.sameName(issuer, subject)
      while (continue) {
        remaining.find(c => X509Support.sameName(c._3, issuer)) match {
          case Some(c) =>
            chain += c._2
            remaining = remaining.filterNot(_ eq c)
            subject = c._3
            issuer = c._4
            continue = !X509Support.sameName(issuer, subject)
          case None => continue = false
        }
      }
      val others = remaining.zipWithIndex.map { case ((a, der, _, _), i) =>
        (if (a == null) Integer.toString(i + 2) else a, der)
      }
      new Pkcs12(key, keyAlias, chain.result(), others)
    }
  }
}
