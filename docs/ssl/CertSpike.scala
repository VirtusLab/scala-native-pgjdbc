/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

//> using scala 3.3.4
//> using platform native
//> using nativeVersion 0.5.12
//> using nativeLinking -L/opt/homebrew/opt/openssl@3/lib

// Spike: X.509 / key parsing with OpenSSL 3 for the JCA shims, and java.net.Socket subclass delegation.

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*
import java.nio.file.{Files, Paths}
import java.net.{InetSocketAddress, Socket}

@link("ssl") @link("crypto") @extern
object C:
  def BIO_new_mem_buf(b: Ptr[Byte], len: CInt): Ptr[Byte] = extern
  def BIO_s_mem(): Ptr[Byte] = extern
  def BIO_new(m: Ptr[Byte]): Ptr[Byte] = extern
  def BIO_free(b: Ptr[Byte]): CInt = extern
  def BIO_read(b: Ptr[Byte], d: Ptr[Byte], n: CInt): CInt = extern
  def BIO_ctrl_pending(b: Ptr[Byte]): CSize = extern
  def PEM_read_bio_X509(b: Ptr[Byte], x: Ptr[Byte], cb: Ptr[Byte], u: Ptr[Byte]): Ptr[Byte] = extern
  def X509_free(x: Ptr[Byte]): Unit = extern
  def X509_get_subject_name(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get_issuer_name(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_NAME_print_ex(b: Ptr[Byte], n: Ptr[Byte], indent: CInt, flags: CUnsignedLong): CInt = extern
  def X509_get_ext_d2i(x: Ptr[Byte], nid: CInt, crit: Ptr[CInt], idx: Ptr[CInt]): Ptr[Byte] = extern
  def OPENSSL_sk_num(s: Ptr[Byte]): CInt = extern
  def OPENSSL_sk_value(s: Ptr[Byte], i: CInt): Ptr[Byte] = extern
  def GENERAL_NAMES_free(g: Ptr[Byte]): Unit = extern
  def GENERAL_NAME_get0_value(g: Ptr[Byte], ptype: Ptr[CInt]): Ptr[Byte] = extern
  def ASN1_STRING_get0_data(s: Ptr[Byte]): Ptr[Byte] = extern
  def ASN1_STRING_length(s: Ptr[Byte]): CInt = extern
  def X509_get0_notBefore(x: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get0_notAfter(x: Ptr[Byte]): Ptr[Byte] = extern
  def ASN1_TIME_to_tm(t: Ptr[Byte], tm: Ptr[Byte]): CInt = extern
  def X509_get_signature_nid(x: Ptr[Byte]): CInt = extern
  def OBJ_nid2ln(n: CInt): CString = extern
  def X509_get0_pubkey(x: Ptr[Byte]): Ptr[Byte] = extern
  def EVP_PKEY_get0_type_name(k: Ptr[Byte]): CString = extern
  def EVP_PKEY_get_bits(k: Ptr[Byte]): CInt = extern
  def EVP_PKEY_free(k: Ptr[Byte]): Unit = extern
  def d2i_AutoPrivateKey(a: Ptr[Byte], pp: Ptr[Ptr[Byte]], len: CLong): Ptr[Byte] = extern
  def d2i_X509_SIG(a: Ptr[Byte], pp: Ptr[Ptr[Byte]], len: CLong): Ptr[Byte] = extern
  def X509_SIG_get0(sig: Ptr[Byte], palg: Ptr[Ptr[Byte]], pdigest: Ptr[Ptr[Byte]]): Unit = extern
  def X509_ALGOR_get0(paobj: Ptr[Ptr[Byte]], pptype: Ptr[CInt], ppval: Ptr[Ptr[Byte]], algor: Ptr[Byte]): Unit = extern
  def OBJ_obj2nid(o: Ptr[Byte]): CInt = extern
  def OBJ_obj2txt(buf: CString, len: CInt, o: Ptr[Byte], noName: CInt): CInt = extern
  def PKCS8_decrypt(p8: Ptr[Byte], pass: CString, passlen: CInt): Ptr[Byte] = extern
  def EVP_PKCS82PKEY(p8inf: Ptr[Byte]): Ptr[Byte] = extern
  def X509_SIG_free(s: Ptr[Byte]): Unit = extern
  def OSSL_PROVIDER_load(libctx: Ptr[Byte], name: CString): Ptr[Byte] = extern
  def X509_STORE_new(): Ptr[Byte] = extern
  def X509_STORE_set_default_paths(s: Ptr[Byte]): CInt = extern
  def X509_STORE_get0_objects(s: Ptr[Byte]): Ptr[Byte] = extern
  def X509_get_default_cert_file(): CString = extern
  def X509_get_default_cert_dir(): CString = extern
  def ERR_get_error(): CUnsignedLong = extern
  def ERR_error_string_n(e: CUnsignedLong, buf: CString, len: CSize): Unit = extern

import C.*

def errs(): String =
  val sb = new StringBuilder
  var e = ERR_get_error()
  while e.toLong != 0L do
    val buf = stackalloc[Byte](256); ERR_error_string_n(e, buf, 256.toUSize); sb.append(fromCString(buf)).append("; "); e = ERR_get_error()
  sb.toString

def rfc2253(n: Ptr[Byte]): String =
  val bio = BIO_new(BIO_s_mem())
  // XN_FLAG_RFC2253 = ASN1_STRFLGS_RFC2253 | XN_FLAG_SEP_COMMA_PLUS | XN_FLAG_DN_REV | XN_FLAG_FN_SN | XN_FLAG_DUMP_UNKNOWN_FIELDS
  X509_NAME_print_ex(bio, n, 0, (0x1L | 0x2L | 0x4L | 0x10L | 0x100L | 0x200L | 0x10000L | 0x100000L | 0x1000000L).toUSize)
  val len = BIO_ctrl_pending(bio).toInt; val buf = new Array[Byte](len max 1)
  if len > 0 then BIO_read(bio, buf.at(0), len)
  BIO_free(bio); new String(buf, 0, len, "UTF-8")

def readAll(p: String) = Files.readAllBytes(Paths.get(p))

def certs(path: String): List[Ptr[Byte]] =
  val b = readAll(path); val bio = BIO_new_mem_buf(b.at(0), b.length)
  val out = List.newBuilder[Ptr[Byte]]
  var x = PEM_read_bio_X509(bio, null, null, null)
  while x != null do { out += x; x = PEM_read_bio_X509(bio, null, null, null) }
  ERR_get_error() // PEM end-of-data error
  BIO_free(bio); out.result()

def sans(x: Ptr[Byte]): List[(Int, String)] =
  val g = X509_get_ext_d2i(x, 85 /* NID_subject_alt_name */, null, null)
  if g == null then Nil
  else
    val r = (0 until OPENSSL_sk_num(g)).toList.map { i =>
      val gn = OPENSSL_sk_value(g, i); val t = stackalloc[CInt]()
      val v = GENERAL_NAME_get0_value(gn, t)
      val data = ASN1_STRING_get0_data(v); val len = ASN1_STRING_length(v)
      val bytes = Array.tabulate(len)(j => data(j))
      // JDK getSubjectAlternativeNames: type ids 1 rfc822, 2 dNSName, 7 iPAddress (as text)
      (!t) match
        case 7 => (7, java.net.InetAddress.getByAddress(bytes).getHostAddress)
        case 2 => (2, new String(bytes, "US-ASCII"))
        case 1 => (1, new String(bytes, "US-ASCII"))
        case other => (other, s"<${bytes.length} bytes>")
    }
    GENERAL_NAMES_free(g); r

def tmStr(t: Ptr[Byte]): String =
  val tm = stackalloc[Byte](64)
  ASN1_TIME_to_tm(t, tm)
  val ints = tm.asInstanceOf[Ptr[CInt]]
  f"${ints(5) + 1900}%04d-${ints(4) + 1}%02d-${ints(3)}%02d ${ints(2)}%02d:${ints(1)}%02d:${ints(0)}%02d"

def keyInfo(der: Array[Byte]): String =
  val pp = stackalloc[Ptr[Byte]](); !pp = der.at(0)
  val k = d2i_AutoPrivateKey(null, pp, der.length.toSize)
  if k == null then "d2i failed: " + errs() else { val s = s"${fromCString(EVP_PKEY_get0_type_name(k))} ${EVP_PKEY_get_bits(k)} bits"; EVP_PKEY_free(k); s }

def pemBody(path: String): Array[Byte] =
  val lines = new String(readAll(path), "US-ASCII").linesIterator.filterNot(_.startsWith("-----")).mkString
  java.util.Base64.getDecoder.decode(lines)

def encPk8(path: String, pass: String): String =
  val der = readAll(path)
  val pp = stackalloc[Ptr[Byte]](); !pp = der.at(0)
  val sig = d2i_X509_SIG(null, pp, der.length.toSize)
  val palg = stackalloc[Ptr[Byte]](); X509_SIG_get0(sig, palg, null)
  val aobj = stackalloc[Ptr[Byte]](); X509_ALGOR_get0(aobj, null, null, !palg)
  val buf = stackalloc[Byte](128); OBJ_obj2txt(buf, 128, !aobj, 1)
  val nid = OBJ_obj2nid(!aobj)
  val oid = fromCString(buf)
  val p8 = Zone { PKCS8_decrypt(sig, toCString(pass), pass.length) }
  val res = if p8 == null then "decrypt FAILED: " + errs() else { val k = EVP_PKCS82PKEY(p8); s"decrypted -> ${fromCString(EVP_PKEY_get0_type_name(k))}" }
  s"alg oid=$oid (${fromCString(OBJ_nid2ln(nid))}) $res"

class DelegatingSocket(val under: Socket) extends Socket():
  override def getInputStream = under.getInputStream
  override def getOutputStream = under.getOutputStream
  override def setSoTimeout(t: Int): Unit = under.setSoTimeout(t)
  override def getSoTimeout(): Int = under.getSoTimeout()
  override def getTcpNoDelay(): Boolean = under.getTcpNoDelay()
  override def setTcpNoDelay(on: Boolean): Unit = under.setTcpNoDelay(on)
  override def getKeepAlive(): Boolean = under.getKeepAlive()
  override def getReceiveBufferSize(): Int = under.getReceiveBufferSize()
  override def getSendBufferSize(): Int = under.getSendBufferSize()
  override def isConnected(): Boolean = under.isConnected()
  override def isClosed(): Boolean = under.isClosed()
  override def getInetAddress = under.getInetAddress
  override def getPort(): Int = under.getPort()
  override def close(): Unit = under.close()

@main def run(dir: String, certdir: String): Unit =
  println("== X.509")
  for (path <- Seq(s"$dir/san.crt", s"$certdir/server/server.crt", s"$dir/bundle.pem")) do
    val cs = certs(path)
    println(s"$path: ${cs.size} cert(s)")
    for x <- cs do
      println(s"  subject=${rfc2253(X509_get_subject_name(x))}")
      println(s"  issuer =${rfc2253(X509_get_issuer_name(x))}")
      println(s"  SAN=${sans(x)} notBefore=${tmStr(X509_get0_notBefore(x))} notAfter=${tmStr(X509_get0_notAfter(x))}")
      println(s"  sigAlg=${fromCString(OBJ_nid2ln(X509_get_signature_nid(x)))} pubKey=${fromCString(EVP_PKEY_get0_type_name(X509_get0_pubkey(x)))}")
  println("== keys")
  println(s"goodclient.key (PEM PKCS8): ${keyInfo(pemBody(s"$certdir/goodclient.key"))}")
  println(s"ec.key (PEM PKCS8 EC):      ${keyInfo(pemBody(s"$dir/ec.key"))}")
  println(s"plain.pk8 (DER):            ${keyInfo(readAll(s"$dir/plain.pk8"))}")
  println(s"v2.pk8 (PBES2 aes-256-cbc): ${encPk8(s"$dir/v2.pk8", "sslpwd")}")
  println(s"v2.pk8 wrong password:      ${encPk8(s"$dir/v2.pk8", "nope")}")
  println(s"v1md5des.pk8, default prov: ${encPk8(s"$dir/v1md5des.pk8", "sslpwd")}")
  Zone { OSSL_PROVIDER_load(null, toCString("legacy")); OSSL_PROVIDER_load(null, toCString("default")) }
  println(s"v1md5des.pk8, +legacy prov: ${encPk8(s"$dir/v1md5des.pk8", "sslpwd")}")
  println("== system roots")
  val st = X509_STORE_new()
  println(s"default cert file=${fromCString(X509_get_default_cert_file())} dir=${fromCString(X509_get_default_cert_dir())}")
  println(s"set_default_paths=${X509_STORE_set_default_paths(st)} objects=${OPENSSL_sk_num(X509_STORE_get0_objects(st))}")
  println("== Socket subclass")
  val s = new Socket(); s.connect(new InetSocketAddress("localhost", 5433), 3000)
  val d = new DelegatingSocket(s)
  d.setSoTimeout(1234); d.setTcpNoDelay(true)
  println(s"soTimeout via sub=${d.getSoTimeout()} under=${s.getSoTimeout()} noDelay=${s.getTcpNoDelay()} connected=${d.isConnected()} port=${d.getPort()}")
  val t0 = System.nanoTime()
  try { d.setSoTimeout(300); d.getInputStream.read() } catch case e: Throwable => println(s"read timeout -> ${e.getClass.getName} after ${(System.nanoTime() - t0) / 1000000} ms")
  d.close(); println(s"closed under=${s.isClosed()}")
