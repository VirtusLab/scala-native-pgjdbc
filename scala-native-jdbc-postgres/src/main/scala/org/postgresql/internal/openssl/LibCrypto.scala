/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import scala.scalanative.unsafe._

/** Raw bindings to OpenSSL 3 `libcrypto`.
  *
  * Not part of pgjdbc: Scala Native's javalib has no `java.security` crypto or
  * `javax.crypto`, so the JDK-shaped shims in this module (`MessageDigest`,
  * `Mac`, `SecretKeyFactory`, `SecureRandom`) are implemented on top of these
  * functions. Only non-deprecated OpenSSL 3 entry points are used (HMAC goes
  * through `EVP_MAC`, not the deprecated `HMAC_CTX`).
  *
  * All `EVP_*` handles are opaque and typed as `Ptr[Byte]`. Prefer the safe
  * wrappers in [[NativeDigest]], [[NativeHmac]] and [[OpenSsl]].
  */
@link("crypto")
@extern
object LibCrypto {

  /** `OSSL_PARAM`: `{ const char *key; unsigned int data_type; void *data;
    * size_t data_size; size_t return_size; }`
    */
  type OSSL_PARAM = CStruct5[CString, CUnsignedInt, Ptr[Byte], CSize, CSize]

  // ---- message digests ----

  def EVP_get_digestbyname(name: CString): Ptr[Byte] = extern

  /** `EVP_MD_size` is a macro for this function since OpenSSL 3.0. */
  def EVP_MD_get_size(md: Ptr[Byte]): CInt = extern

  def EVP_MD_CTX_new(): Ptr[Byte] = extern

  def EVP_MD_CTX_free(ctx: Ptr[Byte]): Unit = extern

  def EVP_MD_CTX_copy_ex(out: Ptr[Byte], in: Ptr[Byte]): CInt = extern

  def EVP_DigestInit_ex(
      ctx: Ptr[Byte],
      md: Ptr[Byte],
      engine: Ptr[Byte]
  ): CInt = extern

  def EVP_DigestUpdate(ctx: Ptr[Byte], d: Ptr[Byte], cnt: CSize): CInt =
    extern

  def EVP_DigestFinal_ex(
      ctx: Ptr[Byte],
      md: Ptr[Byte],
      s: Ptr[CUnsignedInt]
  ): CInt = extern

  // ---- MACs (OpenSSL 3 EVP_MAC API) ----

  def EVP_MAC_fetch(
      libctx: Ptr[Byte],
      algorithm: CString,
      properties: CString
  ): Ptr[Byte] = extern

  def EVP_MAC_CTX_new(mac: Ptr[Byte]): Ptr[Byte] = extern

  def EVP_MAC_CTX_free(ctx: Ptr[Byte]): Unit = extern

  def EVP_MAC_CTX_dup(src: Ptr[Byte]): Ptr[Byte] = extern

  def EVP_MAC_init(
      ctx: Ptr[Byte],
      key: Ptr[Byte],
      keylen: CSize,
      params: Ptr[OSSL_PARAM]
  ): CInt = extern

  def EVP_MAC_update(ctx: Ptr[Byte], data: Ptr[Byte], datalen: CSize): CInt =
    extern

  def EVP_MAC_final(
      ctx: Ptr[Byte],
      out: Ptr[Byte],
      outl: Ptr[CSize],
      outsize: CSize
  ): CInt = extern

  // ---- key derivation ----

  def PKCS5_PBKDF2_HMAC(
      pass: Ptr[Byte],
      passlen: CInt,
      salt: Ptr[Byte],
      saltlen: CInt,
      iter: CInt,
      digest: Ptr[Byte],
      keylen: CInt,
      out: Ptr[Byte]
  ): CInt = extern

  // ---- random numbers ----

  def RAND_bytes(buf: Ptr[Byte], num: CInt): CInt = extern

  def RAND_seed(buf: Ptr[Byte], num: CInt): Unit = extern

  // ---- errors ----

  def ERR_get_error(): CUnsignedLong = extern

  def ERR_error_string_n(e: CUnsignedLong, buf: CString, len: CSize): Unit =
    extern
}
