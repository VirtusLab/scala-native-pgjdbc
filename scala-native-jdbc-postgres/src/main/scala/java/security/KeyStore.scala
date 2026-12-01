/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security

import java.io.{IOException, InputStream, OutputStream}
import java.security.cert.{Certificate, CertificateException, X509Certificate}
import java.util.{Collections, Date, Enumeration, LinkedHashMap, Locale, Objects}

import javax.security.auth.Destroyable

import org.postgresql.internal.openssl.{KeySupport, OpenSsl, OpenSslX509Certificate}

/** JDK-shaped `java.security.KeyStore` for Scala Native (missing from javalib).
  *
  * An in-memory store of private-key and trusted-certificate entries. Types `pkcs12` (the default
  * type, as in JDK 9+) and `jks` behave the same; both read PKCS#12 files through OpenSSL, as the
  * JDK's `jks` type also reads PKCS#12. Aliases are case-insensitive (kept in lower case), as in
  * both JDK types.
  *
  * Scala Native: JKS / JCEKS key store files cannot be read (docs/SSL.md 8.2): `load` reports them
  * as an invalid format. A PKCS#12 file is read with `PKCS12_parse`: its private key becomes one
  * key entry (alias from the friendly name, chain built from the other certificates by issuer), and
  * certificates outside that chain become trusted certificate entries. Storing (`store`) is not
  * supported.
  */
class KeyStore private (`type`: String) {
  import KeyStore._

  private val entries = new LinkedHashMap[String, Stored]()
  private var initialized = false

  private def check(): Unit =
    if (!initialized) throw new KeyStoreException("Uninitialized keystore")

  private def key(alias: String): String = alias.toLowerCase(Locale.ENGLISH)

  final def getType(): String = `type`

  final def getProvider(): String = "SUN"

  @throws[KeyStoreException]
  @throws[NoSuchAlgorithmException]
  @throws[UnrecoverableKeyException]
  final def getKey(alias: String, password: Array[Char]): Key = {
    check()
    entries.get(key(alias)) match {
      case k: StoredKey =>
        k.checkPassword(password)
        k.privateKey
      case _ => null
    }
  }

  @throws[KeyStoreException]
  final def getCertificateChain(alias: String): Array[Certificate] = {
    check()
    entries.get(key(alias)) match {
      case k: StoredKey => k.chain.clone().asInstanceOf[Array[Certificate]]
      case _            => null
    }
  }

  @throws[KeyStoreException]
  final def getCertificate(alias: String): Certificate = {
    check()
    entries.get(key(alias)) match {
      case k: StoredKey if k.chain.nonEmpty => k.chain(0)
      case c: StoredCert                    => c.cert
      case _                                => null
    }
  }

  @throws[KeyStoreException]
  final def getCreationDate(alias: String): Date = {
    check()
    val e = entries.get(key(alias))
    if (e == null) null else new Date(e.created)
  }

  @throws[KeyStoreException]
  final def setKeyEntry(alias: String, k: Key, password: Array[Char], chain: Array[Certificate]): Unit = {
    check()
    k match {
      case pk: PrivateKey =>
        if (chain == null || chain.isEmpty)
          throw new IllegalArgumentException("Private key must be accompanied by certificate chain")
        entries.put(
          key(alias),
          new StoredKey(pk, chain.clone(), if (password == null) null else password.clone())
        )
      case _ => throw new KeyStoreException("Scala Native: only private keys can be stored")
    }
  }

  @throws[KeyStoreException]
  final def setKeyEntry(alias: String, k: Array[Byte], chain: Array[Certificate]): Unit = {
    check()
    throw new KeyStoreException("Scala Native: protected key bytes are not supported")
  }

  @throws[KeyStoreException]
  final def setCertificateEntry(alias: String, cert: Certificate): Unit = {
    check()
    entries.get(key(alias)) match {
      case _: StoredKey =>
        throw new KeyStoreException("Cannot overwrite own certificate")
      case _ => entries.put(key(alias), new StoredCert(cert))
    }
  }

  @throws[KeyStoreException]
  final def deleteEntry(alias: String): Unit = {
    check()
    entries.remove(key(alias))
  }

  @throws[KeyStoreException]
  final def aliases(): Enumeration[String] = {
    check()
    Collections.enumeration(new java.util.ArrayList[String](entries.keySet()))
  }

  @throws[KeyStoreException]
  final def containsAlias(alias: String): Boolean = {
    check()
    entries.containsKey(key(alias))
  }

  @throws[KeyStoreException]
  final def size(): Int = {
    check()
    entries.size()
  }

  @throws[KeyStoreException]
  final def isKeyEntry(alias: String): Boolean = {
    check()
    entries.get(key(alias)).isInstanceOf[StoredKey]
  }

  @throws[KeyStoreException]
  final def isCertificateEntry(alias: String): Boolean = {
    check()
    entries.get(key(alias)).isInstanceOf[StoredCert]
  }

  @throws[KeyStoreException]
  final def getCertificateAlias(cert: Certificate): String = {
    check()
    val it = entries.entrySet().iterator()
    while (it.hasNext()) {
      val e = it.next()
      e.getValue match {
        case c: StoredCert if c.cert == cert                         => return e.getKey
        case k: StoredKey if k.chain.nonEmpty && k.chain(0) == cert => return e.getKey
        case _                                                       =>
      }
    }
    null
  }

  @throws[KeyStoreException]
  @throws[IOException]
  @throws[NoSuchAlgorithmException]
  @throws[CertificateException]
  final def store(stream: OutputStream, password: Array[Char]): Unit = {
    check()
    throw new KeyStoreException("Scala Native: storing a KeyStore is not supported")
  }

  @throws[KeyStoreException]
  @throws[IOException]
  @throws[NoSuchAlgorithmException]
  @throws[CertificateException]
  final def store(param: LoadStoreParameter): Unit = {
    check()
    throw new KeyStoreException("Scala Native: storing a KeyStore is not supported")
  }

  /** Loads the store from a PKCS#12 stream, or initializes an empty store when `stream` is null. */
  @throws[IOException]
  @throws[NoSuchAlgorithmException]
  @throws[CertificateException]
  final def load(stream: InputStream, password: Array[Char]): Unit = {
    entries.clear()
    if (stream != null) {
      val bytes = stream.readAllBytes()
      if (bytes.length >= 4) {
        val magic = ((bytes(0) & 0xff) << 24) | ((bytes(1) & 0xff) << 16) |
          ((bytes(2) & 0xff) << 8) | (bytes(3) & 0xff)
        if (magic == 0xfeedfeed || magic == 0xcececece)
          throw new IOException(
            "Invalid keystore format (Scala Native: JKS and JCEKS key store files are not " +
              "supported, convert the key store to PKCS#12)"
          )
      }
      val p12 = KeySupport.parsePkcs12(bytes, password)
      if (p12.key != null) {
        val chain: Array[Certificate] =
          p12.chain.map(d => OpenSslX509Certificate.fromEncoded(d): Certificate).toArray
        entries.put(
          p12.keyAlias,
          new StoredKey(p12.key, chain, if (password == null) null else password.clone())
        )
      }
      p12.others.foreach { case (a, der) =>
        if (!entries.containsKey(a)) entries.put(a, new StoredCert(OpenSslX509Certificate.fromEncoded(der)))
      }
    }
    initialized = true
  }

  @throws[IOException]
  @throws[NoSuchAlgorithmException]
  @throws[CertificateException]
  final def load(param: LoadStoreParameter): Unit =
    if (param == null) load(null: InputStream, null: Array[Char])
    else throw new IllegalArgumentException("Scala Native: LoadStoreParameter is not supported")

  @throws[NoSuchAlgorithmException]
  @throws[UnrecoverableEntryException]
  @throws[KeyStoreException]
  final def getEntry(alias: String, protParam: ProtectionParameter): Entry = {
    check()
    Objects.requireNonNull(alias, "invalid null input")
    entries.get(key(alias)) match {
      case k: StoredKey =>
        val pwd = protParam match {
          case p: PasswordProtection => p.getPassword()
          case null => throw new UnrecoverableKeyException("requested entry requires a password")
          case _ =>
            throw new UnsupportedOperationException("unsupported protection parameter")
        }
        k.checkPassword(pwd)
        new PrivateKeyEntry(k.privateKey, k.chain.clone())
      case c: StoredCert => new TrustedCertificateEntry(c.cert)
      case _             => null
    }
  }

  @throws[KeyStoreException]
  final def setEntry(alias: String, entry: Entry, protParam: ProtectionParameter): Unit = {
    check()
    Objects.requireNonNull(alias, "invalid null input")
    Objects.requireNonNull(entry, "invalid null input")
    entry match {
      case e: TrustedCertificateEntry => setCertificateEntry(alias, e.getTrustedCertificate())
      case e: PrivateKeyEntry =>
        val pwd = protParam match {
          case p: PasswordProtection => p.getPassword()
          case _                     => null
        }
        setKeyEntry(alias, e.getPrivateKey(), pwd, e.getCertificateChain())
      case _ => throw new KeyStoreException("unsupported entry type")
    }
  }

  @throws[KeyStoreException]
  final def entryInstanceOf(alias: String, entryClass: Class[_ <: Entry]): Boolean = {
    check()
    entries.get(key(alias)) match {
      case _: StoredKey  => entryClass == classOf[PrivateKeyEntry]
      case _: StoredCert => entryClass == classOf[TrustedCertificateEntry]
      case _             => false
    }
  }
}

object KeyStore {

  private[security] sealed abstract class Stored {
    val created: Long = System.currentTimeMillis()
  }

  private[security] final class StoredKey(
      val privateKey: PrivateKey,
      val chain: Array[Certificate],
      password: Array[Char]
  ) extends Stored {
    def checkPassword(supplied: Array[Char]): Unit =
      if (password != null && !java.util.Arrays.equals(password, supplied))
        throw new UnrecoverableKeyException("Get Key failed: the given password is not correct")
  }

  private[security] final class StoredCert(val cert: Certificate) extends Stored

  private val types = Set("PKCS12", "JKS", "PKCS12KEYSTORE", "CASEEXACTJKS")

  @throws[KeyStoreException]
  final def getInstance(`type`: String): KeyStore = {
    Objects.requireNonNull(`type`, "null type name")
    if (!types.contains(`type`.toUpperCase(Locale.ROOT)))
      throw new KeyStoreException(`type` + " not found")
    new KeyStore(`type`)
  }

  @throws[KeyStoreException]
  @throws[NoSuchProviderException]
  final def getInstance(`type`: String, provider: String): KeyStore = {
    if (provider == null || provider.isEmpty) throw new IllegalArgumentException("missing provider")
    if (!OpenSsl.SunProviders.contains(provider))
      throw new NoSuchProviderException("no such provider: " + provider)
    getInstance(`type`)
  }

  /** The `keystore.type` security property in the JDK; `pkcs12` here (a system property of that
    * name overrides it).
    */
  final def getDefaultType(): String = {
    val t = System.getProperty("keystore.type")
    if (t == null || t.isEmpty) "pkcs12" else t
  }

  /** Parameters for `load` and `store`. */
  trait LoadStoreParameter {
    def getProtectionParameter(): ProtectionParameter
  }

  /** A marker for key store protection parameters. */
  trait ProtectionParameter

  /** A password-based protection parameter. */
  class PasswordProtection(password: Array[Char], protectionAlgorithm: String, protectionParameters: AnyRef)
      extends ProtectionParameter
      with Destroyable {

    if (protectionAlgorithm == null && protectionParameters != null)
      throw new NullPointerException("invalid null input")

    private val pwd: Array[Char] = if (password == null) null else password.clone()
    @volatile private var destroyed = false

    def this(password: Array[Char]) = this(password, null, null)

    def getProtectionAlgorithm(): String = protectionAlgorithm

    def getPassword(): Array[Char] = {
      if (destroyed) throw new IllegalStateException("password has been cleared")
      pwd
    }

    override def destroy(): Unit = {
      destroyed = true
      if (pwd != null) java.util.Arrays.fill(pwd, ' ')
    }

    override def isDestroyed(): Boolean = destroyed
  }

  /** A marker for key store entries. */
  trait Entry {
    def getAttributes(): java.util.Set[Entry.Attribute] = Collections.emptySet[Entry.Attribute]()
  }

  object Entry {

    /** An attribute of a key store entry. */
    trait Attribute {
      def getName(): String
      def getValue(): String
    }
  }

  /** A private key and its certificate chain. */
  final class PrivateKeyEntry(privateKey: PrivateKey, chain: Array[Certificate]) extends Entry {
    if (privateKey == null || chain == null) throw new NullPointerException("invalid null input")
    if (chain.isEmpty) throw new IllegalArgumentException("invalid zero-length input chain")
    if (chain.exists(_.getType() != chain(0).getType()))
      throw new IllegalArgumentException("chain does not contain certificates of the same type")

    private val certs = chain.clone()

    def getPrivateKey(): PrivateKey = privateKey

    def getCertificateChain(): Array[Certificate] = certs.clone()

    def getCertificate(): Certificate = certs(0)

    override def toString(): String = {
      val sb = new java.lang.StringBuilder
      sb.append("Private key entry and certificate chain with ").append(certs.length)
        .append(" elements:\r\n")
      certs.foreach(c => sb.append(c).append("\r\n"))
      sb.toString
    }
  }

  /** A trusted certificate. */
  final class TrustedCertificateEntry(trustedCert: Certificate) extends Entry {
    if (trustedCert == null) throw new NullPointerException("invalid null input")

    def getTrustedCertificate(): Certificate = trustedCert

    override def toString(): String = "Trusted certificate entry:\r\n" + trustedCert.toString
  }
}
