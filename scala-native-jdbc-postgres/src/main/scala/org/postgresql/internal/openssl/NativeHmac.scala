/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import scala.scalanative.libc.string
import scala.scalanative.unsafe._
import scala.scalanative.unsigned._

/** A streaming HMAC over an OpenSSL 3 `EVP_MAC_CTX`.
  *
  * The key is kept on the Scala heap. The native context is allocated lazily on
  * the first update and freed when the MAC is finished or reset, so a MAC
  * computed to completion holds no native memory afterwards.
  *
  * Not thread-safe, like `javax.crypto.Mac`.
  *
  * @param digestName
  *   OpenSSL digest name (static C string), e.g. `SHA256`
  * @param length
  *   MAC length in bytes
  */
final class NativeHmac(digestName: CString, val length: Int) {

  private var key: Array[Byte] = null
  private var ctx: Ptr[Byte] = null

  def isInitialized: Boolean = key != null

  /** Sets the key (copied) and discards any data processed so far. */
  def init(newKey: Array[Byte]): Unit = {
    reset()
    key = newKey.clone()
  }

  private def context(): Ptr[Byte] = {
    if (ctx == null) {
      val c = LibCrypto.EVP_MAC_CTX_new(OpenSsl.hmac)
      if (c == null) OpenSsl.fail("EVP_MAC_CTX_new")
      val params = stackalloc[LibCrypto.OSSL_PARAM](2)
      // OSSL_PARAM_UTF8_STRING = 4; return_size = OSSL_PARAM_UNMODIFIED
      params(0)._1 = c"digest"
      params(0)._2 = 4.toUInt
      params(0)._3 = digestName
      params(0)._4 = string.strlen(digestName)
      params(0)._5 = (-1L).toCSize
      // terminating OSSL_PARAM_END (all zero)
      params(1)._1 = null
      params(1)._2 = 0.toUInt
      params(1)._3 = null
      params(1)._4 = 0.toCSize
      params(1)._5 = 0.toCSize
      // An empty key must still be passed as a non-null pointer: a null key
      // means "keep the previous key", and this context has none.
      val keyPtr = if (key.length == 0) stackalloc[Byte](1) else key.at(0)
      if (LibCrypto.EVP_MAC_init(c, keyPtr, key.length.toCSize, params) != 1) {
        LibCrypto.EVP_MAC_CTX_free(c)
        OpenSsl.fail("EVP_MAC_init")
      }
      ctx = c
    }
    ctx
  }

  def update(input: Array[Byte], offset: Int, len: Int): Unit =
    if (len > 0) {
      if (
        LibCrypto.EVP_MAC_update(context(), input.at(offset), len.toCSize) != 1
      ) {
        OpenSsl.fail("EVP_MAC_update")
      }
    }

  /** Returns the MAC and resets to the initialized state (same key). */
  def finish(): Array[Byte] = {
    val c = context()
    try {
      val out = new Array[Byte](length)
      val outl = stackalloc[CSize]()
      if (LibCrypto.EVP_MAC_final(c, out.at(0), outl, length.toCSize) != 1) {
        OpenSsl.fail("EVP_MAC_final")
      }
      out
    } finally reset()
  }

  /** Discards data processed so far; the key is kept. */
  def reset(): Unit =
    if (ctx != null) {
      LibCrypto.EVP_MAC_CTX_free(ctx)
      ctx = null
    }

  /** An independent copy including the key and any data processed so far. */
  def copy(): NativeHmac = {
    val that = new NativeHmac(digestName, length)
    that.key = key
    if (ctx != null) {
      val c = LibCrypto.EVP_MAC_CTX_dup(ctx)
      if (c == null) OpenSsl.fail("EVP_MAC_CTX_dup")
      that.ctx = c
    }
    that
  }
}
