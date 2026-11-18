/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import scala.scalanative.unsafe._

/** Raw bindings to the X.509, key, PKCS#8/#12 and BIO parts of OpenSSL `libcrypto`.
  *
  * Not part of pgjdbc: backs the `java.security.cert`, `java.security` key/key store,
  * `javax.crypto` PBE and `javax.security.auth.x500` shims (see [[X509Support]], [[KeySupport]] and
  * docs/SSL.md section 5.5). Kept apart from [[LibCrypto]] (digests, MACs, PBKDF2) only for size.
  * Only API present and not deprecated in OpenSSL 3.0 through 4.x is bound.
  *
  * Handles are opaque and typed as `Ptr[Byte]`.
  */
@link("crypto")
@extern
object LibX509 {

  // ---- memory BIOs ----

  def BIO_s_mem(): Ptr[Byte] = extern
  def BIO_new(method: Ptr[Byte]): Ptr[Byte] = extern
  def BIO_new_mem_buf(buf: Ptr[Byte], len: CInt): Ptr[Byte] = extern
  def BIO_free(bio: Ptr[Byte]): CInt = extern
  def BIO_read(bio: Ptr[Byte], data: Ptr[Byte], dlen: CInt): CInt = extern
  def BIO_write(bio: Ptr[Byte], data: Ptr[Byte], dlen: CInt): CInt = extern
  def BIO_ctrl_pending(bio: Ptr[Byte]): CSize = extern

  // ---- stacks ----

  def OPENSSL_sk_num(st: Ptr[Byte]): CInt = extern
  def OPENSSL_sk_value(st: Ptr[Byte], i: CInt): Ptr[Byte] = extern
  def OPENSSL_sk_new_null(): Ptr[Byte] = extern
  def OPENSSL_sk_push(st: Ptr[Byte], data: Ptr[Byte]): CInt = extern
  def OPENSSL_sk_free(st: Ptr[Byte]): Unit = extern

  // ---- certificates ----

  def d2i_X509(a: Ptr[Byte], in: Ptr[Ptr[Byte]], len: CLong): Ptr[Byte] = extern
  def i2d_X509(x: Ptr[Byte], out: Ptr[Ptr[Byte]]): CInt = extern
  def X509_free(x: Ptr[Byte]): Unit = extern
  def X509_up_ref(x: Ptr[Byte]): CInt = extern
  def PEM_read_bio_X509(bio: Ptr[Byte], x: Ptr[Byte], cb: Ptr[Byte], u: Ptr[Byte]): Ptr[Byte] =
    extern
  def X509_get_subject_name(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get_issuer_name(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get_version(x: Ptr[Byte]): CLong = extern
  def X509_get0_serialNumber(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get0_notBefore(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get0_notAfter(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get0_signature(psig: Ptr[Ptr[Byte]], palg: Ptr[Ptr[Byte]], x: Ptr[Byte]): Unit = extern
  def i2d_re_X509_tbs(x: Ptr[Byte], out: Ptr[Ptr[Byte]]): CInt = extern
  def X509_get0_pubkey(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get_ext_d2i(x: Ptr[Byte], nid: CInt, crit: Ptr[CInt], idx: Ptr[CInt]): Ptr[Byte] =
    extern
  def X509_get_ext_count(x: Ptr[Byte]): CInt = extern
  def X509_get_ext(x: Ptr[Byte], loc: CInt): Ptr[Byte] = extern
  def X509_EXTENSION_get_object(ex: Ptr[Byte]): Ptr[Byte] = extern
  def X509_EXTENSION_get_critical(ex: Ptr[Byte]): CInt = extern
  def X509_EXTENSION_get_data(ex: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get_extension_flags(x: Ptr[Byte]): CUnsignedInt = extern
  def X509_get_key_usage(x: Ptr[Byte]): CUnsignedInt = extern
  def X509_get_pathlen(x: Ptr[Byte]): CLong = extern
  def X509_get0_uids(x: Ptr[Byte], piuid: Ptr[Ptr[Byte]], psuid: Ptr[Ptr[Byte]]): Unit = extern
  def X509_verify(x: Ptr[Byte], pkey: Ptr[Byte]): CInt = extern
  def X509_alias_get0(x: Ptr[Byte], len: Ptr[CInt]): Ptr[Byte] = extern
  def ASN1_TIME_to_tm(s: Ptr[Byte], tm: Ptr[Byte]): CInt = extern

  // ---- names ----

  def d2i_X509_NAME(a: Ptr[Byte], in: Ptr[Ptr[Byte]], len: CLong): Ptr[Byte] = extern
  def i2d_X509_NAME(a: Ptr[Byte], out: Ptr[Ptr[Byte]]): CInt = extern
  def X509_NAME_new(): Ptr[Byte] = extern
  def X509_NAME_free(a: Ptr[Byte]): Unit = extern
  def X509_NAME_entry_count(name: Ptr[Byte]): CInt = extern
  def X509_NAME_get_entry(name: Ptr[Byte], loc: CInt): Ptr[Byte] = extern
  def X509_NAME_ENTRY_get_object(ne: Ptr[Byte]): Ptr[Byte] = extern
  def X509_NAME_ENTRY_get_data(ne: Ptr[Byte]): Ptr[Byte] = extern
  def X509_NAME_ENTRY_set(ne: Ptr[Byte]): CInt = extern
  def X509_NAME_add_entry_by_OBJ(
      name: Ptr[Byte],
      obj: Ptr[Byte],
      tpe: CInt,
      bytes: Ptr[Byte],
      len: CInt,
      loc: CInt,
      set: CInt
  ): CInt = extern
  def X509_NAME_cmp(a: Ptr[Byte], b: Ptr[Byte]): CInt = extern

  // ---- ASN.1 ----

  def ASN1_STRING_get0_data(x: Ptr[Byte]): Ptr[Byte] = extern
  def ASN1_STRING_length(x: Ptr[Byte]): CInt = extern
  def ASN1_STRING_type(x: Ptr[Byte]): CInt = extern
  def ASN1_STRING_to_UTF8(out: Ptr[Ptr[Byte]], in: Ptr[Byte]): CInt = extern
  def i2d_ASN1_INTEGER(a: Ptr[Byte], out: Ptr[Ptr[Byte]]): CInt = extern
  def i2d_ASN1_OCTET_STRING(a: Ptr[Byte], out: Ptr[Ptr[Byte]]): CInt = extern
  def i2d_X509_ALGOR(a: Ptr[Byte], out: Ptr[Ptr[Byte]]): CInt = extern
  def X509_ALGOR_get0(
      paobj: Ptr[Ptr[Byte]],
      pptype: Ptr[CInt],
      ppval: Ptr[Ptr[Byte]],
      algor: Ptr[Byte]
  ): Unit = extern
  def OBJ_obj2txt(buf: CString, len: CInt, a: Ptr[Byte], noName: CInt): CInt = extern
  def OBJ_txt2obj(s: CString, noName: CInt): Ptr[Byte] = extern
  def OBJ_obj2nid(a: Ptr[Byte]): CInt = extern
  def ASN1_OBJECT_free(a: Ptr[Byte]): Unit = extern
  def GENERAL_NAMES_free(a: Ptr[Byte]): Unit = extern
  def GENERAL_NAME_get0_value(a: Ptr[Byte], ptype: Ptr[CInt]): Ptr[Byte] = extern
  def i2d_GENERAL_NAME(a: Ptr[Byte], out: Ptr[Ptr[Byte]]): CInt = extern
  def EXTENDED_KEY_USAGE_free(a: Ptr[Byte]): Unit = extern

  // ---- keys ----

  def d2i_AutoPrivateKey(a: Ptr[Byte], pp: Ptr[Ptr[Byte]], length: CLong): Ptr[Byte] = extern
  def d2i_PUBKEY(a: Ptr[Byte], pp: Ptr[Ptr[Byte]], length: CLong): Ptr[Byte] = extern
  def i2d_PUBKEY(a: Ptr[Byte], pp: Ptr[Ptr[Byte]]): CInt = extern
  def EVP_PKEY_free(pkey: Ptr[Byte]): Unit = extern
  def EVP_PKEY_up_ref(pkey: Ptr[Byte]): CInt = extern
  def EVP_PKEY_get0_type_name(pkey: Ptr[Byte]): CString = extern
  def EVP_PKEY_get_base_id(pkey: Ptr[Byte]): CInt = extern
  def EVP_PKEY_eq(a: Ptr[Byte], b: Ptr[Byte]): CInt = extern
  def EVP_PKEY2PKCS8(pkey: Ptr[Byte]): Ptr[Byte] = extern
  def EVP_PKCS82PKEY(p8: Ptr[Byte]): Ptr[Byte] = extern
  def d2i_PKCS8_PRIV_KEY_INFO(a: Ptr[Byte], pp: Ptr[Ptr[Byte]], length: CLong): Ptr[Byte] = extern
  def i2d_PKCS8_PRIV_KEY_INFO(a: Ptr[Byte], pp: Ptr[Ptr[Byte]]): CInt = extern
  def PKCS8_PRIV_KEY_INFO_free(a: Ptr[Byte]): Unit = extern
  def d2i_X509_SIG(a: Ptr[Byte], pp: Ptr[Ptr[Byte]], length: CLong): Ptr[Byte] = extern
  def X509_SIG_free(a: Ptr[Byte]): Unit = extern
  def PKCS8_decrypt(p8: Ptr[Byte], pass: CString, passlen: CInt): Ptr[Byte] = extern

  // ---- PKCS#12 ----

  def d2i_PKCS12_bio(bio: Ptr[Byte], p12: Ptr[Byte]): Ptr[Byte] = extern
  def PKCS12_parse(
      p12: Ptr[Byte],
      pass: CString,
      pkey: Ptr[Ptr[Byte]],
      cert: Ptr[Ptr[Byte]],
      ca: Ptr[Ptr[Byte]]
  ): CInt = extern
  def PKCS12_free(p12: Ptr[Byte]): Unit = extern
  def PKCS12_unpack_authsafes(p12: Ptr[Byte]): Ptr[Byte] = extern
  def PKCS12_unpack_p7data(p7: Ptr[Byte]): Ptr[Byte] = extern
  def PKCS7_free(p7: Ptr[Byte]): Unit = extern
  def PKCS12_SAFEBAG_get_nid(bag: Ptr[Byte]): CInt = extern
  def PKCS12_SAFEBAG_get1_cert(bag: Ptr[Byte]): Ptr[Byte] = extern
  def PKCS12_SAFEBAG_free(bag: Ptr[Byte]): Unit = extern
  def PKCS12_get_friendlyname(bag: Ptr[Byte]): CString = extern

  // ---- chain verification ----

  def X509_STORE_new(): Ptr[Byte] = extern
  def X509_STORE_free(st: Ptr[Byte]): Unit = extern
  def X509_STORE_add_cert(st: Ptr[Byte], x: Ptr[Byte]): CInt = extern
  def X509_STORE_set_default_paths(st: Ptr[Byte]): CInt = extern
  def X509_STORE_set_flags(st: Ptr[Byte], flags: CUnsignedLong): CInt = extern
  def X509_STORE_get0_objects(st: Ptr[Byte]): Ptr[Byte] = extern
  def X509_OBJECT_get0_X509(a: Ptr[Byte]): Ptr[Byte] = extern
  def X509_STORE_CTX_new(): Ptr[Byte] = extern
  def X509_STORE_CTX_free(ctx: Ptr[Byte]): Unit = extern
  def X509_STORE_CTX_init(ctx: Ptr[Byte], st: Ptr[Byte], x: Ptr[Byte], chain: Ptr[Byte]): CInt =
    extern
  def X509_STORE_CTX_set_purpose(ctx: Ptr[Byte], purpose: CInt): CInt = extern
  def X509_STORE_CTX_get_error(ctx: Ptr[Byte]): CInt = extern
  def X509_STORE_CTX_get_error_depth(ctx: Ptr[Byte]): CInt = extern
  def X509_STORE_CTX_set_error(ctx: Ptr[Byte], err: CInt): Unit = extern
  def X509_STORE_CTX_get_ex_data(ctx: Ptr[Byte], idx: CInt): Ptr[Byte] = extern
  def X509_STORE_CTX_get0_untrusted(ctx: Ptr[Byte]): Ptr[Byte] = extern
  def X509_STORE_CTX_get0_cert(ctx: Ptr[Byte]): Ptr[Byte] = extern
  def X509_verify_cert(ctx: Ptr[Byte]): CInt = extern
  def X509_verify_cert_error_string(n: CLong): CString = extern

  // ---- misc ----

  def OSSL_PROVIDER_load(libctx: Ptr[Byte], name: CString): Ptr[Byte] = extern
  def CRYPTO_get_ex_new_index(
      classIndex: CInt,
      argl: CLong,
      argp: Ptr[Byte],
      newFunc: Ptr[Byte],
      dupFunc: Ptr[Byte],
      freeFunc: Ptr[Byte]
  ): CInt = extern
  def CRYPTO_free(ptr: Ptr[Byte], file: CString, line: CInt): Unit = extern
  def ERR_get_error(): CUnsignedLong = extern
  def ERR_clear_error(): Unit = extern
  def ERR_error_string_n(e: CUnsignedLong, buf: CString, len: CSize): Unit = extern

  /** Constants used with the functions above. */
  object Const {
    final val NID_subject_alt_name = 85
    final val NID_ext_key_usage = 126
    final val NID_issuer_alt_name = 86
    final val NID_certBag = 152

    final val EXFLAG_BCONS = 0x1
    final val EXFLAG_KUSAGE = 0x2
    final val EXFLAG_CA = 0x10
    final val EXFLAG_CRITICAL = 0x200

    final val X509_PURPOSE_SSL_CLIENT = 1
    final val X509_PURPOSE_SSL_SERVER = 2
    final val X509_V_FLAG_PARTIAL_CHAIN = 0x80000L

    final val X509_V_ERR_UNABLE_TO_GET_ISSUER_CERT = 2
    final val X509_V_ERR_CERT_SIGNATURE_FAILURE = 7
    final val X509_V_ERR_CERT_NOT_YET_VALID = 9
    final val X509_V_ERR_CERT_HAS_EXPIRED = 10
    final val X509_V_ERR_DEPTH_ZERO_SELF_SIGNED_CERT = 18
    final val X509_V_ERR_SELF_SIGNED_CERT_IN_CHAIN = 19
    final val X509_V_ERR_UNABLE_TO_GET_ISSUER_CERT_LOCALLY = 20
    final val X509_V_ERR_UNABLE_TO_VERIFY_LEAF_SIGNATURE = 21
    final val X509_V_ERR_CERT_REVOKED = 23
    final val X509_V_ERR_INVALID_CA = 79
    final val X509_V_ERR_PATH_LENGTH_EXCEEDED = 25
    final val X509_V_ERR_INVALID_PURPOSE = 26
    final val X509_V_ERR_CERT_UNTRUSTED = 27
    final val X509_V_ERR_CERT_REJECTED = 28
    final val X509_V_ERR_APPLICATION_VERIFICATION = 50

    final val MBSTRING_UTF8 = 0x1000

    final val GEN_OTHERNAME = 0
    final val GEN_EMAIL = 1
    final val GEN_DNS = 2
    final val GEN_X400 = 3
    final val GEN_DIRNAME = 4
    final val GEN_EDIPARTY = 5
    final val GEN_URI = 6
    final val GEN_IPADD = 7
    final val GEN_RID = 8
  }
}
