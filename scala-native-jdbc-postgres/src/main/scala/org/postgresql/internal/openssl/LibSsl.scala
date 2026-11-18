/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import scala.scalanative.unsafe._

/** Raw bindings to OpenSSL `libssl` (TLS client side only).
  *
  * Not part of pgjdbc: Scala Native's javalib has no JSSE, so the `javax.net.ssl` shims in this
  * module (`SSLContext`, `SSLSocketFactory`, the TLS socket [[OpenSslSocket]]) drive OpenSSL
  * through these functions. Only API that is present and not deprecated in OpenSSL 3.0 through 4.x is
  * bound. Macros (`SSL_set_tlsext_host_name`, `SSL_set_min_proto_version`, ...) are expressed through
  * [[SSL_ctrl]] with the constants in [[LibSsl.Const]].
  *
  * Handles are opaque and typed as `Ptr[Byte]`. See docs/SSL.md (section 5) for the design.
  */
@link("ssl")
@extern
object LibSsl {

  // ---- contexts ----

  def TLS_client_method(): Ptr[Byte] = extern

  def SSL_CTX_new(method: Ptr[Byte]): Ptr[Byte] = extern

  def SSL_CTX_free(ctx: Ptr[Byte]): Unit = extern

  def SSL_CTX_set_verify(ctx: Ptr[Byte], mode: CInt, cb: Ptr[Byte]): Unit =
    extern

  /** Replaces OpenSSL's chain verification with `cb(X509_STORE_CTX*, arg)`. */
  def SSL_CTX_set_cert_verify_callback(
      ctx: Ptr[Byte],
      cb: CFuncPtr2[Ptr[Byte], Ptr[Byte], CInt],
      arg: Ptr[Byte]
  ): Unit = extern

  /** `cb(SSL*, arg)` runs when the server asks for a client certificate. */
  def SSL_CTX_set_cert_cb(
      ctx: Ptr[Byte],
      cb: CFuncPtr2[Ptr[Byte], Ptr[Byte], CInt],
      arg: Ptr[Byte]
  ): Unit = extern

  /** `cb(const SSL*, int where, int ret)`: state changes and alerts. */
  def SSL_CTX_set_info_callback(
      ctx: Ptr[Byte],
      cb: CFuncPtr3[Ptr[Byte], CInt, CInt, Unit]
  ): Unit = extern

  // ---- connections ----

  def SSL_new(ctx: Ptr[Byte]): Ptr[Byte] = extern

  def SSL_free(ssl: Ptr[Byte]): Unit = extern

  def SSL_set_bio(ssl: Ptr[Byte], rbio: Ptr[Byte], wbio: Ptr[Byte]): Unit =
    extern

  def SSL_set_connect_state(ssl: Ptr[Byte]): Unit = extern

  def SSL_do_handshake(ssl: Ptr[Byte]): CInt = extern

  def SSL_get_error(ssl: Ptr[Byte], ret: CInt): CInt = extern

  def SSL_read(ssl: Ptr[Byte], buf: Ptr[Byte], num: CInt): CInt = extern

  def SSL_write(ssl: Ptr[Byte], buf: Ptr[Byte], num: CInt): CInt = extern

  def SSL_pending(ssl: Ptr[Byte]): CInt = extern

  def SSL_shutdown(ssl: Ptr[Byte]): CInt = extern

  def SSL_get_shutdown(ssl: Ptr[Byte]): CInt = extern

  def SSL_ctrl(ssl: Ptr[Byte], cmd: CInt, larg: CLong, parg: Ptr[Byte]): CLong =
    extern

  def SSL_set_options(ssl: Ptr[Byte], op: CUnsignedLongLong): CUnsignedLongLong =
    extern

  def SSL_set_alpn_protos(
      ssl: Ptr[Byte],
      protos: Ptr[Byte],
      len: CUnsignedInt
  ): CInt = extern

  def SSL_get0_alpn_selected(
      ssl: Ptr[Byte],
      data: Ptr[Ptr[Byte]],
      len: Ptr[CUnsignedInt]
  ): Unit = extern

  def SSL_set_cipher_list(ssl: Ptr[Byte], str: CString): CInt = extern

  def SSL_set_ciphersuites(ssl: Ptr[Byte], str: CString): CInt = extern

  /** `STACK_OF(SSL_CIPHER)` of the ciphers configured on `ssl` (not owned). */
  def SSL_get_ciphers(ssl: Ptr[Byte]): Ptr[Byte] = extern

  def SSL_set_ex_data(ssl: Ptr[Byte], idx: CInt, data: Ptr[Byte]): CInt =
    extern

  def SSL_get_ex_data(ssl: Ptr[Byte], idx: CInt): Ptr[Byte] = extern

  def SSL_get_ex_data_X509_STORE_CTX_idx(): CInt = extern

  // ---- session information ----

  def SSL_get_version(ssl: Ptr[Byte]): CString = extern

  def SSL_version(ssl: Ptr[Byte]): CInt = extern

  def SSL_get_current_cipher(ssl: Ptr[Byte]): Ptr[Byte] = extern

  def SSL_get_pending_cipher(ssl: Ptr[Byte]): Ptr[Byte] = extern

  def SSL_CIPHER_standard_name(c: Ptr[Byte]): CString = extern

  def SSL_CIPHER_get_name(c: Ptr[Byte]): CString = extern

  def SSL_CIPHER_get_kx_nid(c: Ptr[Byte]): CInt = extern

  def SSL_CIPHER_get_auth_nid(c: Ptr[Byte]): CInt = extern

  def SSL_CIPHER_get_protocol_id(c: Ptr[Byte]): CUnsignedShort = extern

  def OPENSSL_cipher_name(rfcName: CString): CString = extern

  /** `STACK_OF(X509)`, leaf first on the client side (not owned). */
  def SSL_get_peer_cert_chain(ssl: Ptr[Byte]): Ptr[Byte] = extern

  def SSL_get_session(ssl: Ptr[Byte]): Ptr[Byte] = extern

  def SSL_SESSION_get_id(s: Ptr[Byte], len: Ptr[CUnsignedInt]): Ptr[Byte] =
    extern

  // ---- client certificates ----

  /** `STACK_OF(X509_NAME)`: the CAs the server accepts (not owned). */
  def SSL_get_client_CA_list(ssl: Ptr[Byte]): Ptr[Byte] = extern

  def SSL_get_sigalgs(
      ssl: Ptr[Byte],
      idx: CInt,
      psign: Ptr[CInt],
      phash: Ptr[CInt],
      psignhash: Ptr[CInt],
      rsig: Ptr[CUnsignedChar],
      rhash: Ptr[CUnsignedChar]
  ): CInt = extern

  def SSL_use_certificate(ssl: Ptr[Byte], x509: Ptr[Byte]): CInt = extern

  def SSL_use_PrivateKey(ssl: Ptr[Byte], pkey: Ptr[Byte]): CInt = extern

  def SSL_check_private_key(ssl: Ptr[Byte]): CInt = extern

  def SSL_get_certificate(ssl: Ptr[Byte]): Ptr[Byte] = extern

  /** `SSL_` prefixed constants and macros that are `SSL_ctrl` commands. */
  object Const {
    final val SSL_VERIFY_PEER = 0x01

    final val SSL_ERROR_NONE = 0
    final val SSL_ERROR_SSL = 1
    final val SSL_ERROR_WANT_READ = 2
    final val SSL_ERROR_WANT_WRITE = 3
    final val SSL_ERROR_WANT_X509_LOOKUP = 4
    final val SSL_ERROR_SYSCALL = 5
    final val SSL_ERROR_ZERO_RETURN = 6

    final val SSL_SENT_SHUTDOWN = 1
    final val SSL_RECEIVED_SHUTDOWN = 2

    final val SSL_CB_READ = 0x04
    final val SSL_CB_WRITE = 0x08
    final val SSL_CB_ALERT = 0x4000

    final val SSL_CTRL_SET_TLSEXT_HOSTNAME = 55
    final val TLSEXT_NAMETYPE_host_name = 0
    final val SSL_CTRL_CHAIN = 88
    final val SSL_CTRL_CHAIN_CERT = 89
    final val SSL_CTRL_GET_CLIENT_CERT_TYPES = 103
    final val SSL_CTRL_SET_MIN_PROTO_VERSION = 123
    final val SSL_CTRL_SET_MAX_PROTO_VERSION = 124

    final val TLS1_VERSION = 0x0301
    final val TLS1_1_VERSION = 0x0302
    final val TLS1_2_VERSION = 0x0303
    final val TLS1_3_VERSION = 0x0304

    final val CRYPTO_EX_INDEX_SSL = 0

    final val NID_kx_rsa = 1037
    final val NID_kx_ecdhe = 1038
    final val NID_kx_dhe = 1039
    final val NID_kx_any = 1063
    final val NID_auth_rsa = 1046
    final val NID_auth_ecdsa = 1047
    final val NID_auth_dss = 1049
    final val NID_auth_any = 1064
  }
}
