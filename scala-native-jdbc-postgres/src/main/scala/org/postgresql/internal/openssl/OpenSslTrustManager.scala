/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import java.security.cert.{CertPathValidatorException, CertificateException, CertificateFactory, PKIXReason, X509Certificate}
import java.util.Arrays

import javax.net.ssl.X509TrustManager

import scala.scalanative.unsafe._
import scala.scalanative.unsigned._

import LibX509._

/** The trust manager of `TrustManagerFactory` (PKIX): validates a chain with OpenSSL's
  * `X509_verify_cert` against fixed trust anchors, or against OpenSSL's default CA paths
  * (`anchors == null`). Not part of pgjdbc.
  *
  * As the JDK's PKIX validator: any anchor ends a path (`X509_V_FLAG_PARTIAL_CHAIN`), the TLS
  * purpose (server or client authentication) is checked, and failures are a `CertificateException`
  * caused by a `CertPathValidatorException` with the matching reason (`NO_TRUST_ANCHOR` for an
  * unknown root, docs/SSL.md 5.4).
  */
final class OpenSslTrustManager private (anchors: List[OpenSslX509Certificate]) extends X509TrustManager {

  override def checkClientTrusted(chain: Array[X509Certificate], authType: String): Unit =
    validate(chain, authType, Const.X509_PURPOSE_SSL_CLIENT)

  override def checkServerTrusted(chain: Array[X509Certificate], authType: String): Unit =
    validate(chain, authType, Const.X509_PURPOSE_SSL_SERVER)

  override def getAcceptedIssuers(): Array[X509Certificate] =
    if (anchors != null) anchors.toArray[X509Certificate]
    else OpenSslTrustManager.systemAnchors.toArray[X509Certificate]

  private def newStore(): Ptr[Byte] = {
    val store = X509_STORE_new()
    if (anchors == null) X509_STORE_set_default_paths(store)
    else
      anchors.foreach { a =>
        val x = X509Support.x509FromDer(a.getEncoded())
        X509_STORE_add_cert(store, x)
        X509_free(x)
      }
    X509_STORE_set_flags(store, Const.X509_V_FLAG_PARTIAL_CHAIN.toUSize)
    store
  }

  private def validate(chain: Array[X509Certificate], authType: String, purpose: Int): Unit = {
    if (chain == null || chain.length == 0)
      throw new IllegalArgumentException("null or zero-length certificate chain")
    if (authType == null || authType.isEmpty)
      throw new IllegalArgumentException("null or zero-length authentication type")
    ERR_clear_error()
    val ders = chain.map(_.getEncoded())
    val store = newStore()
    val leaf = X509Support.x509FromDer(ders(0))
    val untrusted = OPENSSL_sk_new_null()
    var i = 1
    while (i < ders.length) {
      val x = X509Support.x509FromDer(ders(i))
      if (x != null) OPENSSL_sk_push(untrusted, x)
      i += 1
    }
    val ctx = X509_STORE_CTX_new()
    try {
      if (leaf == null) throw new CertificateException("Could not parse certificate: " + X509Support.errors())
      X509_STORE_CTX_init(ctx, store, leaf, untrusted)
      X509_STORE_CTX_set_purpose(ctx, purpose)
      if (X509_verify_cert(ctx) != 1) {
        val err = X509_STORE_CTX_get_error(ctx)
        val depth = X509_STORE_CTX_get_error_depth(ctx)
        throw OpenSslTrustManager.failure(err, depth, chain)
      }
    } finally {
      X509_STORE_CTX_free(ctx)
      var j = 0
      val n = OPENSSL_sk_num(untrusted)
      while (j < n) { X509_free(OPENSSL_sk_value(untrusted, j)); j += 1 }
      OPENSSL_sk_free(untrusted)
      if (leaf != null) X509_free(leaf)
      X509_STORE_free(store)
      ERR_clear_error()
    }
  }
}

object OpenSslTrustManager {

  def of(anchors: List[OpenSslX509Certificate]): OpenSslTrustManager = new OpenSslTrustManager(anchors)

  def system(): OpenSslTrustManager = new OpenSslTrustManager(null)

  private lazy val systemAnchors: List[OpenSslX509Certificate] = {
    val store = X509_STORE_new()
    try {
      X509_STORE_set_default_paths(store)
      val objs = X509_STORE_get0_objects(store)
      val out = List.newBuilder[OpenSslX509Certificate]
      val n = OPENSSL_sk_num(objs)
      var i = 0
      while (i < n) {
        val x = X509_OBJECT_get0_X509(OPENSSL_sk_value(objs, i))
        if (x != null) {
          try out += OpenSslX509Certificate.fromNative(x)
          catch { case _: CertificateException => () }
        }
        i += 1
      }
      out.result()
    } finally {
      X509_STORE_free(store)
      ERR_clear_error()
    }
  }

  /** The JDK's exception for an OpenSSL verification error. */
  private[openssl] def failure(err: Int, depth: Int, chain: Array[X509Certificate]): CertificateException = {
    import CertPathValidatorException.BasicReason
    val text = fromCString(X509_verify_cert_error_string(err.toLong.toSize))
    val (message, reason): (String, CertPathValidatorException.Reason) = err match {
      case Const.X509_V_ERR_UNABLE_TO_GET_ISSUER_CERT_LOCALLY | Const.X509_V_ERR_SELF_SIGNED_CERT_IN_CHAIN |
          Const.X509_V_ERR_DEPTH_ZERO_SELF_SIGNED_CERT | Const.X509_V_ERR_UNABLE_TO_GET_ISSUER_CERT |
          Const.X509_V_ERR_UNABLE_TO_VERIFY_LEAF_SIGNATURE | Const.X509_V_ERR_CERT_UNTRUSTED =>
        ("Path does not chain with any of the trust anchors", PKIXReason.NO_TRUST_ANCHOR)
      case Const.X509_V_ERR_CERT_HAS_EXPIRED    => ("validity check failed", BasicReason.EXPIRED)
      case Const.X509_V_ERR_CERT_NOT_YET_VALID  => ("validity check failed", BasicReason.NOT_YET_VALID)
      case Const.X509_V_ERR_CERT_SIGNATURE_FAILURE => ("signature check failed", BasicReason.INVALID_SIGNATURE)
      case Const.X509_V_ERR_CERT_REVOKED        => ("revoked", BasicReason.REVOKED)
      case Const.X509_V_ERR_INVALID_CA          => ("basic constraints check failed", PKIXReason.NOT_CA_CERT)
      case Const.X509_V_ERR_PATH_LENGTH_EXCEEDED => ("basic constraints check failed", PKIXReason.PATH_TOO_LONG)
      case Const.X509_V_ERR_INVALID_PURPOSE     => ("Extended key usage does not permit use for TLS", PKIXReason.INVALID_KEY_USAGE)
      case _                                     => (text, BasicReason.UNSPECIFIED)
    }
    val cpve =
      if (reason == PKIXReason.NO_TRUST_ANCHOR || depth < 0 || depth >= chain.length)
        new CertPathValidatorException(message + " (" + text + ")", null, null, -1, reason)
      else {
        val path = CertificateFactory.getInstance("X.509").generateCertPath(Arrays.asList(chain: _*))
        new CertPathValidatorException(message + " (" + text + ")", null, path, depth, reason)
      }
    new CertificateException("PKIX path validation failed: " + cpve, cpve)
  }
}
