/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

//> using scala 3.3.4
//> using platform native
//> using nativeVersion 0.5.12
//> using nativeLinking -L/opt/homebrew/opt/openssl@3/lib

// Spike: OpenSSL 3 TLS client driven through memory BIOs over a java.net.Socket,
// with Scala callbacks for trust (X509TrustManager-like) and client cert (X509KeyManager-like).

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*
import scala.scalanative.runtime.{Intrinsics, fromRawPtr, toRawPtr}
import java.io.{DataInputStream, InputStream, OutputStream, ByteArrayOutputStream}
import java.net.{InetSocketAddress, Socket}
import java.nio.file.{Files, Paths}
import java.util.concurrent.ConcurrentHashMap

@link("ssl") @link("crypto") @extern
object Ssl:
  def TLS_client_method(): Ptr[Byte] = extern
  def SSL_CTX_new(m: Ptr[Byte]): Ptr[Byte] = extern
  def SSL_CTX_free(c: Ptr[Byte]): Unit = extern
  def SSL_CTX_set_cert_verify_callback(c: Ptr[Byte], cb: CFuncPtr2[Ptr[Byte], Ptr[Byte], CInt], arg: Ptr[Byte]): Unit = extern
  def SSL_CTX_set_client_cert_cb(c: Ptr[Byte], cb: CFuncPtr3[Ptr[Byte], Ptr[Ptr[Byte]], Ptr[Ptr[Byte]], CInt]): Unit = extern
  def SSL_CTX_set_verify(c: Ptr[Byte], mode: CInt, cb: Ptr[Byte]): Unit = extern
  def SSL_new(c: Ptr[Byte]): Ptr[Byte] = extern
  def SSL_free(s: Ptr[Byte]): Unit = extern
  def SSL_set_bio(s: Ptr[Byte], r: Ptr[Byte], w: Ptr[Byte]): Unit = extern
  def SSL_set_connect_state(s: Ptr[Byte]): Unit = extern
  def SSL_do_handshake(s: Ptr[Byte]): CInt = extern
  def SSL_get_error(s: Ptr[Byte], r: CInt): CInt = extern
  def SSL_read(s: Ptr[Byte], b: Ptr[Byte], n: CInt): CInt = extern
  def SSL_write(s: Ptr[Byte], b: Ptr[Byte], n: CInt): CInt = extern
  def SSL_ctrl(s: Ptr[Byte], cmd: CInt, larg: CLong, parg: Ptr[Byte]): CLong = extern
  def SSL_set_alpn_protos(s: Ptr[Byte], p: Ptr[Byte], len: CUnsignedInt): CInt = extern
  def SSL_get_version(s: Ptr[Byte]): CString = extern
  def SSL_get_current_cipher(s: Ptr[Byte]): Ptr[Byte] = extern
  def SSL_CIPHER_get_name(c: Ptr[Byte]): CString = extern
  def SSL_get1_peer_certificate(s: Ptr[Byte]): Ptr[Byte] = extern
  def SSL_set_ex_data(s: Ptr[Byte], idx: CInt, d: Ptr[Byte]): CInt = extern
  def SSL_get_ex_data(s: Ptr[Byte], idx: CInt): Ptr[Byte] = extern
  def SSL_get_ex_data_X509_STORE_CTX_idx(): CInt = extern
  def CRYPTO_get_ex_new_index(classIndex: CInt, argl: CLong, argp: Ptr[Byte], n: Ptr[Byte], d: Ptr[Byte], f: Ptr[Byte]): CInt = extern
  def BIO_s_mem(): Ptr[Byte] = extern
  def BIO_new(m: Ptr[Byte]): Ptr[Byte] = extern
  def BIO_new_mem_buf(b: Ptr[Byte], len: CInt): Ptr[Byte] = extern
  def BIO_free(b: Ptr[Byte]): CInt = extern
  def BIO_read(b: Ptr[Byte], d: Ptr[Byte], n: CInt): CInt = extern
  def BIO_write(b: Ptr[Byte], d: Ptr[Byte], n: CInt): CInt = extern
  def BIO_ctrl_pending(b: Ptr[Byte]): CSize = extern
  def X509_STORE_CTX_get_ex_data(c: Ptr[Byte], idx: CInt): Ptr[Byte] = extern
  def X509_STORE_CTX_get0_cert(c: Ptr[Byte]): Ptr[Byte] = extern
  def X509_STORE_CTX_get0_untrusted(c: Ptr[Byte]): Ptr[Byte] = extern
  def X509_STORE_CTX_new(): Ptr[Byte] = extern
  def X509_STORE_CTX_free(c: Ptr[Byte]): Unit = extern
  def X509_STORE_CTX_init(c: Ptr[Byte], st: Ptr[Byte], x: Ptr[Byte], chain: Ptr[Byte]): CInt = extern
  def X509_STORE_CTX_get_error(c: Ptr[Byte]): CInt = extern
  def X509_verify_cert_error_string(e: CLong): CString = extern
  def X509_verify_cert(c: Ptr[Byte]): CInt = extern
  def X509_STORE_new(): Ptr[Byte] = extern
  def X509_STORE_free(s: Ptr[Byte]): Unit = extern
  def X509_STORE_add_cert(s: Ptr[Byte], x: Ptr[Byte]): CInt = extern
  def OPENSSL_sk_num(s: Ptr[Byte]): CInt = extern
  def OPENSSL_sk_value(s: Ptr[Byte], i: CInt): Ptr[Byte] = extern
  def OPENSSL_sk_new_null(): Ptr[Byte] = extern
  def OPENSSL_sk_push(s: Ptr[Byte], v: Ptr[Byte]): CInt = extern
  def OPENSSL_sk_free(s: Ptr[Byte]): Unit = extern
  def i2d_X509(x: Ptr[Byte], out: Ptr[Ptr[Byte]]): CInt = extern
  def d2i_X509(x: Ptr[Ptr[Byte]], in: Ptr[Ptr[Byte]], len: CLong): Ptr[Byte] = extern
  def X509_free(x: Ptr[Byte]): Unit = extern
  def X509_get_subject_name(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get_issuer_name(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_NAME_print_ex(b: Ptr[Byte], n: Ptr[Byte], indent: CInt, flags: CUnsignedLong): CInt = extern
  def PEM_read_bio_X509(b: Ptr[Byte], x: Ptr[Byte], cb: Ptr[Byte], u: Ptr[Byte]): Ptr[Byte] = extern
  def PKCS12_parse(p12: Ptr[Byte], pass: CString, pkey: Ptr[Ptr[Byte]], cert: Ptr[Ptr[Byte]], ca: Ptr[Ptr[Byte]]): CInt = extern
  def d2i_PKCS12_bio(b: Ptr[Byte], p: Ptr[Byte]): Ptr[Byte] = extern
  def PKCS12_free(p: Ptr[Byte]): Unit = extern
  def EVP_PKEY_free(k: Ptr[Byte]): Unit = extern
  def EVP_PKEY_up_ref(k: Ptr[Byte]): CInt = extern
  def X509_up_ref(x: Ptr[Byte]): CInt = extern
  def EVP_PKEY2PKCS8(k: Ptr[Byte]): Ptr[Byte] = extern
  def i2d_PKCS8_PRIV_KEY_INFO(p: Ptr[Byte], out: Ptr[Ptr[Byte]]): CInt = extern
  def d2i_AutoPrivateKey(a: Ptr[Byte], pp: Ptr[Ptr[Byte]], len: CLong): Ptr[Byte] = extern
  def ERR_get_error(): CUnsignedLong = extern
  def ERR_error_string_n(e: CUnsignedLong, buf: CString, len: CSize): Unit = extern
  def CRYPTO_free(p: Ptr[Byte], file: CString, line: CInt): Unit = extern

import Ssl.*

def errs(): String =
  val sb = new StringBuilder
  var e = ERR_get_error()
  while e.toLong != 0L do
    val buf = stackalloc[Byte](256)
    ERR_error_string_n(e, buf, 256.toUSize)
    sb.append(fromCString(buf)).append("; ")
    e = ERR_get_error()
  sb.toString

def der(x: Ptr[Byte]): Array[Byte] =
  val n = i2d_X509(x, null)
  val out = new Array[Byte](n)
  val pp = stackalloc[Ptr[Byte]]()
  !pp = out.at(0)
  i2d_X509(x, pp)
  out

def fromDer(b: Array[Byte]): Ptr[Byte] =
  val pp = stackalloc[Ptr[Byte]]()
  !pp = b.at(0)
  d2i_X509(null, pp, b.length.toSize)

def nameRfc2253(n: Ptr[Byte]): String =
  val bio = BIO_new(BIO_s_mem())
  X509_NAME_print_ex(bio, n, 0, (0x1L | 0x2L | 0x4L | 0x10L | 0x100L | 0x200L | 0x10000L | 0x1000000L).toUSize) // XN_FLAG_RFC2253
  val len = BIO_ctrl_pending(bio).toInt
  val buf = new Array[Byte](len max 1)
  if len > 0 then BIO_read(bio, buf.at(0), len)
  BIO_free(bio)
  new String(buf, 0, len, "UTF-8")

// ---- Java-like manager interfaces (stand-ins for X509TrustManager / X509KeyManager) ----
trait TrustMgr { def checkServerTrusted(chain: Array[Array[Byte]], authType: String): Unit }
trait KeyMgr { def chooseClientAlias(): String | Null; def chain(alias: String): Array[Array[Byte]]; def keyPkcs8(alias: String): Array[Byte] }

final class Conn(val trust: TrustMgr, val keys: KeyMgr | Null):
  var lastTrustError: Throwable | Null = null
  var keyCallbackCalls = 0

// registry: C side only holds an integer id in ex_data
object Registry:
  private val map = new ConcurrentHashMap[java.lang.Long, Conn]()
  private val next = new java.util.concurrent.atomic.AtomicLong(1)
  def put(c: Conn): Long = { val id = next.getAndIncrement(); map.put(id, c); id }
  def get(id: Long): Conn = map.get(id)
  def remove(id: Long): Unit = map.remove(id)

lazy val exIdx: Int = CRYPTO_get_ex_new_index(0 /* CRYPTO_EX_INDEX_SSL */, 0, null, null, null, null)

def connOf(ssl: Ptr[Byte]): Conn =
  val p = SSL_get_ex_data(ssl, exIdx)
  Registry.get(Intrinsics.castRawPtrToLong(toRawPtr(p)))

val verifyCb: CFuncPtr2[Ptr[Byte], Ptr[Byte], CInt] = CFuncPtr2.fromScalaFunction { (storeCtx: Ptr[Byte], _: Ptr[Byte]) =>
  val ssl = X509_STORE_CTX_get_ex_data(storeCtx, SSL_get_ex_data_X509_STORE_CTX_idx())
  val c = connOf(ssl)
  val untrusted = X509_STORE_CTX_get0_untrusted(storeCtx)
  val n = OPENSSL_sk_num(untrusted)
  val chain = Array.tabulate(n)(i => der(OPENSSL_sk_value(untrusted, i)))
  val r: CInt = try { c.trust.checkServerTrusted(chain, "UNKNOWN"); 1 }
  catch case t: Throwable => { c.lastTrustError = t; 0 }
  r
}

val clientCertCb: CFuncPtr3[Ptr[Byte], Ptr[Ptr[Byte]], Ptr[Ptr[Byte]], CInt] = CFuncPtr3.fromScalaFunction {
  (ssl: Ptr[Byte], x509Out: Ptr[Ptr[Byte]], pkeyOut: Ptr[Ptr[Byte]]) =>
    val c = connOf(ssl)
    c.keyCallbackCalls += 1
    val km = c.keys
    if km == null then 0
    else
      val alias = km.chooseClientAlias()
      if alias == null then 0
      else
        val chainDer = km.chain(alias)
        val k = km.keyPkcs8(alias)
        val pp = stackalloc[Ptr[Byte]]()
        !pp = k.at(0)
        val pkey = d2i_AutoPrivateKey(null, pp, k.length.toSize)
        !x509Out = fromDer(chainDer(0))
        !pkeyOut = pkey
        1
}

// PKIX-like trust manager implemented with OpenSSL X509_verify_cert against given roots
final class RootsTrust(roots: Seq[Array[Byte]]) extends TrustMgr:
  def checkServerTrusted(chain: Array[Array[Byte]], authType: String): Unit =
    val store = X509_STORE_new()
    roots.foreach(r => { val x = fromDer(r); X509_STORE_add_cert(store, x); X509_free(x) })
    val leaf = fromDer(chain(0))
    val sk = OPENSSL_sk_new_null()
    chain.drop(1).foreach(c => OPENSSL_sk_push(sk, fromDer(c)))
    val ctx = X509_STORE_CTX_new()
    X509_STORE_CTX_init(ctx, store, leaf, sk)
    val ok = X509_verify_cert(ctx)
    val err = X509_STORE_CTX_get_error(ctx)
    X509_STORE_CTX_free(ctx); X509_STORE_free(store); X509_free(leaf)
    if ok != 1 then throw new CertEx("PKIX: " + fromCString(X509_verify_cert_error_string(err.toSize)))

object AcceptAll extends TrustMgr:
  def checkServerTrusted(chain: Array[Array[Byte]], authType: String): Unit = ()

final class P12Keys(path: String, pass: String) extends KeyMgr:
  private val (certDer, keyDer) =
    val bytes = Files.readAllBytes(Paths.get(path))
    val bio = BIO_new_mem_buf(bytes.at(0), bytes.length)
    val p12 = d2i_PKCS12_bio(bio, null)
    val pk = stackalloc[Ptr[Byte]](); val cert = stackalloc[Ptr[Byte]](); val ca = stackalloc[Ptr[Byte]]()
    !ca = null
    Zone { if PKCS12_parse(p12, toCString(pass), pk, cert, ca) != 1 then throw new RuntimeException("PKCS12_parse: " + errs()) }
    val p8 = EVP_PKEY2PKCS8(!pk)
    val n = i2d_PKCS8_PRIV_KEY_INFO(p8, null)
    val kb = new Array[Byte](n); val pp = stackalloc[Ptr[Byte]](); !pp = kb.at(0); i2d_PKCS8_PRIV_KEY_INFO(p8, pp)
    val r = (der(!cert), kb)
    X509_free(!cert); EVP_PKEY_free(!pk); PKCS12_free(p12); BIO_free(bio)
    r
  def chooseClientAlias(): String | Null = "user"
  def chain(alias: String) = Array(certDer)
  def keyPkcs8(alias: String) = keyDer

// ---- SSLSocket-like engine over memory BIOs ----
final class TlsStream(sock: Socket, host: String, conn: Conn, alpn: Option[String]):
  private val in = sock.getInputStream; private val out = sock.getOutputStream
  private val ctx = SSL_CTX_new(TLS_client_method())
  SSL_CTX_set_verify(ctx, 0x01 /* SSL_VERIFY_PEER */, null)
  SSL_CTX_set_cert_verify_callback(ctx, verifyCb, null)
  SSL_CTX_set_client_cert_cb(ctx, clientCertCb)
  val ssl = SSL_new(ctx)
  private val rbio = BIO_new(BIO_s_mem()); private val wbio = BIO_new(BIO_s_mem())
  SSL_set_bio(ssl, rbio, wbio)
  SSL_set_connect_state(ssl)
  private val id = Registry.put(conn)
  SSL_set_ex_data(ssl, exIdx, fromRawPtr(Intrinsics.castLongToRawPtr(id)))
  Zone { SSL_ctrl(ssl, 55 /* SSL_CTRL_SET_TLSEXT_HOSTNAME */, 0 /* TLSEXT_NAMETYPE_host_name */, toCString(host)) }
  alpn.foreach { p =>
    val wire = Array[Byte](p.length.toByte) ++ p.getBytes("US-ASCII")
    SSL_set_alpn_protos(ssl, wire.at(0), wire.length.toUInt)
  }
  private val buf = new Array[Byte](16384)

  private def flushOut(): Unit =
    var n = BIO_ctrl_pending(wbio).toInt
    while n > 0 do
      val r = BIO_read(wbio, buf.at(0), math.min(n, buf.length))
      out.write(buf, 0, r)
      n = BIO_ctrl_pending(wbio).toInt
    out.flush()

  private def fillIn(): Boolean =
    val r = in.read(buf)
    if r < 0 then false else { BIO_write(rbio, buf.at(0), r); true }

  // drive an SSL op until it is not WANT_READ/WANT_WRITE
  private def drive(op: => Int): Int =
    var res = 0
    var done = false
    while !done do
      res = op
      flushOut()
      if res > 0 then done = true
      else SSL_get_error(ssl, res) match
        case 2 /* WANT_READ */ => if !fillIn() then throw new java.io.EOFException("EOF during TLS")
        case 3 /* WANT_WRITE */ => ()
        case e =>
          val te = conn.lastTrustError
          throw new HandshakeEx(s"SSL error $e: ${errs()}" + (if te != null then s" (trust: ${te.getMessage})" else ""))
    res

  def handshake(): Unit = drive(SSL_do_handshake(ssl))
  def write(b: Array[Byte]): Unit = drive(SSL_write(ssl, b.at(0), b.length))
  def read(b: Array[Byte]): Int = drive(SSL_read(ssl, b.at(0), b.length))
  def info: String =
    val pc = SSL_get1_peer_certificate(ssl)
    val subj = nameRfc2253(X509_get_subject_name(pc)); X509_free(pc)
    s"${fromCString(SSL_get_version(ssl))} ${fromCString(SSL_CIPHER_get_name(SSL_get_current_cipher(ssl)))} peer=[$subj]"
  def close(): Unit = { SSL_free(ssl); SSL_CTX_free(ctx); Registry.remove(id) }

def pemToDer(path: String): Array[Byte] =
  val bytes = Files.readAllBytes(Paths.get(path))
  val bio = BIO_new_mem_buf(bytes.at(0), bytes.length)
  val x = PEM_read_bio_X509(bio, null, null, null)
  val d = der(x); X509_free(x); BIO_free(bio); d

def startup(user: String, db: String): Array[Byte] =
  val body = new ByteArrayOutputStream()
  def i32(v: Int) = body.write(Array((v >>> 24).toByte, (v >>> 16).toByte, (v >>> 8).toByte, v.toByte))
  i32(196608)
  for (k, v) <- Seq("user" -> user, "database" -> db) do { body.write(k.getBytes); body.write(0); body.write(v.getBytes); body.write(0) }
  body.write(0)
  val b = body.toByteArray
  val len = b.length + 4
  Array((len >>> 24).toByte, (len >>> 16).toByte, (len >>> 8).toByte, len.toByte) ++ b

def attempt(label: String, db: String, trust: TrustMgr, keys: KeyMgr | Null, alpn: Option[String] = None, port: Int = 5433, direct: Boolean = false): Unit =
  val sock = new Socket()
  sock.connect(new InetSocketAddress("localhost", port), 5000)
  sock.setSoTimeout(5000)
  val o = sock.getOutputStream
  val resp = if direct then 'D'.toInt else { o.write(Array[Byte](0, 0, 0, 8, 0x04, 0xd2.toByte, 0x16, 0x2f)); o.flush(); sock.getInputStream.read() } // SSLRequest 80877103
  val conn = new Conn(trust, keys)
  val t = new TlsStream(sock, "localhost", conn, alpn)
  try
    t.handshake()
    t.write(startup("test", db))
    val b = new Array[Byte](64)
    val n = t.read(b)
    val tag = b(0).toChar
    val authCode = if n >= 9 then ((b(5) & 0xff) << 24) | ((b(6) & 0xff) << 16) | ((b(7) & 0xff) << 8) | (b(8) & 0xff) else -1
    println(f"$label%-38s resp=${resp.toChar} ${t.info} | first msg '$tag' auth=$authCode keyCb=${conn.keyCallbackCalls}")
  catch case e: Throwable => println(f"$label%-38s resp=${resp.toChar} FAILED ${e.getClass.getSimpleName}: ${e.getMessage}")
  finally { t.close(); sock.close() }

@main def run(certdir: String): Unit =
  val good = new RootsTrust(Seq(pemToDer(s"$certdir/goodroot.crt")))
  val bad = new RootsTrust(Seq(pemToDer(s"$certdir/badroot.crt")))
  val keys = new P12Keys(s"$certdir/goodclient.p12", "sslpwd")
  attempt("hostssldb, accept-all trust", "hostssldb", AcceptAll, null)
  attempt("hostssldb, goodroot trust", "hostssldb", good, null)
  attempt("hostssldb, badroot trust (must fail)", "hostssldb", bad, null)
  attempt("certdb, no client cert (must fail)", "certdb", good, null)
  attempt("certdb, goodclient.p12", "certdb", good, keys)
  attempt("certdb, badclient.p12 (must fail)", "certdb", good, new P12Keys(s"$certdir/badclient.p12", "sslpwd"))
  // GC pressure while callbacks are registered
  for _ <- 1 to 200 do Array.ofDim[Byte](1 << 16)
  System.gc()
  attempt("certdb, after GC", "certdb", good, keys)
  attempt("PG17 direct + ALPN postgresql", "certdb", good, keys, Some("postgresql"), 5435, direct = true)
  attempt("PG17 direct, no ALPN (must fail)", "certdb", good, keys, None, 5435, direct = true)
  attempt("PG17 SSLRequest negotiation", "hostssldb", good, null, None, 5435)

final class CertEx(m: String) extends Exception(m)
final class HandshakeEx(m: String) extends java.io.IOException(m)
