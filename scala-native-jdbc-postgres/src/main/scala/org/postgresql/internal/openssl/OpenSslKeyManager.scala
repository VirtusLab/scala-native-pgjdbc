/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import java.net.Socket
import java.security.{KeyStore, Principal, PrivateKey}
import java.security.cert.X509Certificate

import javax.net.ssl.X509KeyManager

/** The key manager of `KeyManagerFactory` (SunX509): the private-key entries of a key store,
  * recovered with one password. An alias is chosen when its key type is acceptable and, if the
  * server names acceptable issuers, one certificate of its chain was issued by one of them, as
  * SunX509 does. Not part of pgjdbc.
  */
final class OpenSslKeyManager private (entries: Map[String, (PrivateKey, Array[X509Certificate])])
    extends X509KeyManager {

  private val issuerSets = entries.map { case (a, (_, chain)) =>
    a -> chain.map(_.getIssuerX500Principal()).toSet
  }

  private def aliases(keyType: String, issuers: Array[Principal]): Array[String] = {
    val wanted = if (issuers == null) Set.empty[Principal] else issuers.toSet
    entries.collect {
      case (a, (_, chain))
          if chain(0).getPublicKey().getAlgorithm().equalsIgnoreCase(keyType.split("_")(0)) &&
            (wanted.isEmpty || issuerSets(a).exists(p => wanted.exists(_ == p))) =>
        a
    }.toArray.sorted
  }

  override def getClientAliases(keyType: String, issuers: Array[Principal]): Array[String] = {
    val a = aliases(keyType, issuers)
    if (a.isEmpty) null else a
  }

  override def chooseClientAlias(keyType: Array[String], issuers: Array[Principal], socket: Socket): String = {
    if (keyType == null) return null
    keyType.iterator.map(k => aliases(k, issuers)).find(_.nonEmpty).map(_(0)).orNull
  }

  override def getServerAliases(keyType: String, issuers: Array[Principal]): Array[String] =
    getClientAliases(keyType, issuers)

  override def chooseServerAlias(keyType: String, issuers: Array[Principal], socket: Socket): String =
    chooseClientAlias(Array(keyType), issuers, socket)

  override def getCertificateChain(alias: String): Array[X509Certificate] =
    if (alias == null) null else entries.get(alias).map(_._2.clone()).orNull

  override def getPrivateKey(alias: String): PrivateKey =
    if (alias == null) null else entries.get(alias).map(_._1).orNull
}

object OpenSslKeyManager {
  def of(ks: KeyStore, password: Array[Char]): OpenSslKeyManager = {
    val out = Map.newBuilder[String, (PrivateKey, Array[X509Certificate])]
    if (ks != null) {
      val it = ks.aliases()
      while (it.hasMoreElements()) {
        val alias = it.nextElement()
        if (ks.isKeyEntry(alias)) {
          ks.getKey(alias, password) match {
            case pk: PrivateKey =>
              val chain = ks.getCertificateChain(alias)
              if (chain != null && chain.nonEmpty && chain.forall(_.isInstanceOf[X509Certificate]))
                out += alias -> (pk, chain.map(_.asInstanceOf[X509Certificate]))
            case _ =>
          }
        }
      }
    }
    new OpenSslKeyManager(out.result())
  }
}
