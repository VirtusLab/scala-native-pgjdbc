/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import scala.scalanative.unsafe._
import scala.scalanative.unsigned._

/** A streaming message digest over an `EVP_MD_CTX`.
  *
  * The native context is allocated lazily on the first update and freed when
  * the digest is finished or reset, so a digest computed to completion (the
  * only way pgjdbc and SCRAM use one) holds no native memory afterwards. Only
  * an instance abandoned mid-stream keeps its context, since Scala Native has
  * no finalizers.
  *
  * Not thread-safe, like `java.security.MessageDigest`.
  */
final class NativeDigest(md: Ptr[Byte]) {

  /** Output length in bytes. */
  val length: Int = LibCrypto.EVP_MD_get_size(md)

  private var ctx: Ptr[Byte] = null

  private def context(): Ptr[Byte] = {
    if (ctx == null) {
      val c = LibCrypto.EVP_MD_CTX_new()
      if (c == null) OpenSsl.fail("EVP_MD_CTX_new")
      if (LibCrypto.EVP_DigestInit_ex(c, md, null) != 1) {
        LibCrypto.EVP_MD_CTX_free(c)
        OpenSsl.fail("EVP_DigestInit_ex")
      }
      ctx = c
    }
    ctx
  }

  def update(input: Array[Byte], offset: Int, len: Int): Unit =
    if (len > 0) {
      if (
        LibCrypto.EVP_DigestUpdate(
          context(),
          input.at(offset),
          len.toCSize
        ) != 1
      ) {
        OpenSsl.fail("EVP_DigestUpdate")
      }
    }

  /** Writes the digest to `out(offset)` and resets to the initial state. */
  def finish(out: Array[Byte], offset: Int): Unit = {
    val c = context()
    try {
      val n = stackalloc[CUnsignedInt]()
      if (LibCrypto.EVP_DigestFinal_ex(c, out.at(offset), n) != 1) {
        OpenSsl.fail("EVP_DigestFinal_ex")
      }
    } finally reset()
  }

  def reset(): Unit =
    if (ctx != null) {
      LibCrypto.EVP_MD_CTX_free(ctx)
      ctx = null
    }

  /** An independent copy including any data hashed so far. */
  def copy(): NativeDigest = {
    val that = new NativeDigest(md)
    if (ctx != null) {
      val c = LibCrypto.EVP_MD_CTX_new()
      if (c == null) OpenSsl.fail("EVP_MD_CTX_new")
      if (LibCrypto.EVP_MD_CTX_copy_ex(c, ctx) != 1) {
        LibCrypto.EVP_MD_CTX_free(c)
        OpenSsl.fail("EVP_MD_CTX_copy_ex")
      }
      that.ctx = c
    }
    that
  }
}
