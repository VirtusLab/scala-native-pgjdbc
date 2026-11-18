/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import java.io.{EOFException, IOException, InputStream, OutputStream}
import java.net.{InetAddress, Socket, SocketAddress, SocketException}
import java.nio.charset.StandardCharsets
import java.security.Principal
import java.security.cert.{Certificate, X509Certificate}
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

import javax.net.ssl.{SSLException, SSLHandshakeException, SSLParameters, SSLPeerUnverifiedException, SSLSession, SSLSocket}
import javax.security.auth.x500.X500Principal

import scala.scalanative.runtime.{Intrinsics, fromRawPtr, toRawPtr}
import scala.scalanative.unsafe._
import scala.scalanative.unsigned._

import LibSsl.Const._

/** The TLS client socket behind `SSLSocketFactory.createSocket(socket, host, port, autoClose)`,
  * layered over an already connected `java.net.Socket` like JSSE's `SSLSocketImpl`. Not part of
  * pgjdbc; design in docs/SSL.md 5.2 - 5.4.
  *
  *   - OpenSSL runs over two memory BIOs. Records OpenSSL produces are written to the wrapped
  *     socket's `OutputStream`; when OpenSSL wants input, one read of the wrapped socket's
  *     `InputStream` is fed to it. The wrapped socket can be any `Socket`, and its `soTimeout`
  *     applies: a `SocketTimeoutException` leaves OpenSSL waiting for input with nothing lost.
  *   - Trust and client certificates are decided by the context's Java `X509TrustManager` and
  *     `X509KeyManager`, called from OpenSSL callbacks (see the companion object).
  *   - Socket options, addresses and timeouts are the wrapped socket's.
  *   - One lock guards the native state. A read waiting for network input does not hold it, and
  *     `close` from another thread closes the wrapped socket first when the lock is busy.
  */
final class OpenSslSocket private[openssl] (
    config: OpenSslContextConfig,
    under: Socket,
    host: String,
    port: Int,
    autoClose: Boolean
) extends SSLSocket {
  import OpenSslSocket._

  private val lock = new ReentrantLock()

  // native state, guarded by `lock`
  private var ctx: Ptr[Byte] = null
  private var ssl: Ptr[Byte] = null
  private var rbio: Ptr[Byte] = null
  private var wbio: Ptr[Byte] = null
  private var id: Long = 0L
  private val outBuf = new Array[Byte](BufferSize)
  private val inBuf = new Array[Byte](BufferSize)

  // configuration (before the handshake)
  private var enabledProtocols: Array[String] = config.protocols.clone()
  private var enabledSuites: Array[String] = config.defaultCipherSuites()
  private var applicationProtocols: Array[String] = new Array[String](0)
  private var endpointIdentification: String = null
  private var clientMode = true
  private var needClientAuth = false
  private var wantClientAuth = false
  private var sessionCreation = true

  // state
  @volatile private var closed = false
  @volatile private var handshakeDone = false
  private var inboundDone = false
  private var session: OpenSslSession = null
  private var underIn: InputStream = null
  private var underOut: OutputStream = null
  private var appIn: InputStream = null
  private var appOut: OutputStream = null

  // recorded by the callbacks
  private[openssl] var trustFailure: Throwable = null
  private[openssl] var keyFailure: Throwable = null
  private[openssl] var receivedAlert: Int = -1
  private[openssl] var sentAlert: Int = -1
  private[openssl] var localCertificates: Array[X509Certificate] = null

  private[openssl] def contextConfig: OpenSslContextConfig = config
  private[openssl] def peerHost: String = host

  // ---- SSLSocket configuration ----

  override def getSupportedCipherSuites(): Array[String] = config.supportedCipherSuites()

  override def getEnabledCipherSuites(): Array[String] = enabledSuites.clone()

  override def setEnabledCipherSuites(suites: Array[String]): Unit = {
    if (suites == null) throw new IllegalArgumentException("CipherSuites cannot be null")
    val supported = config.supportedCipherSuites().toSet
    suites.foreach { s =>
      if (s == null || !supported.contains(s))
        throw new IllegalArgumentException("Unsupported CipherSuite: " + s)
    }
    enabledSuites = suites.clone()
  }

  override def getSupportedProtocols(): Array[String] = OpenSslContextConfig.SupportedProtocols.clone()

  override def getEnabledProtocols(): Array[String] = enabledProtocols.clone()

  override def setEnabledProtocols(protocols: Array[String]): Unit = {
    if (protocols == null) throw new IllegalArgumentException("Protocols cannot be null")
    protocols.foreach(OpenSslContextConfig.protocolVersion)
    enabledProtocols = protocols.clone()
  }

  override def getSSLParameters(): SSLParameters = {
    val p = super.getSSLParameters()
    p.setApplicationProtocols(applicationProtocols)
    p.setEndpointIdentificationAlgorithm(endpointIdentification)
    p
  }

  override def setSSLParameters(params: SSLParameters): Unit = {
    super.setSSLParameters(params)
    applicationProtocols = params.getApplicationProtocols()
    endpointIdentification = params.getEndpointIdentificationAlgorithm()
  }

  override def setUseClientMode(mode: Boolean): Unit = {
    if (!mode) throw new IllegalArgumentException("Scala Native: server mode is not supported")
    clientMode = mode
  }
  override def getUseClientMode(): Boolean = clientMode
  override def setNeedClientAuth(need: Boolean): Unit = { needClientAuth = need; wantClientAuth = false }
  override def getNeedClientAuth(): Boolean = needClientAuth
  override def setWantClientAuth(want: Boolean): Unit = { wantClientAuth = want; needClientAuth = false }
  override def getWantClientAuth(): Boolean = wantClientAuth
  override def setEnableSessionCreation(flag: Boolean): Unit = sessionCreation = flag
  override def getEnableSessionCreation(): Boolean = sessionCreation

  override def getSession(): SSLSession = {
    try startHandshake()
    catch { case _: IOException => () }
    val s = session
    if (s != null) s else OpenSslSession.Null
  }

  override def getHandshakeSession(): SSLSession = null

  override def getApplicationProtocol(): String =
    if (session == null) null else session.applicationProtocol

  override def getHandshakeApplicationProtocol(): String = null

  // ---- the handshake ----

  /** Allocates the `SSL_CTX` and `SSL`, registers this socket for the callbacks. Under `lock`. */
  private def setUp(): Unit = {
    ctx = LibSsl.SSL_CTX_new(LibSsl.TLS_client_method())
    if (ctx == null) throw new SSLException("SSL_CTX_new failed: " + X509Support.errors())
    LibSsl.SSL_CTX_set_verify(ctx, SSL_VERIFY_PEER, null)
    LibSsl.SSL_CTX_set_cert_verify_callback(ctx, verifyCallback, null)
    LibSsl.SSL_CTX_set_cert_cb(ctx, certCallback, null)
    LibSsl.SSL_CTX_set_info_callback(ctx, infoCallback)
    ssl = LibSsl.SSL_new(ctx)
    if (ssl == null) throw new SSLException("SSL_new failed: " + X509Support.errors())
    rbio = LibX509.BIO_new(LibX509.BIO_s_mem())
    wbio = LibX509.BIO_new(LibX509.BIO_s_mem())
    LibSsl.SSL_set_bio(ssl, rbio, wbio)
    LibSsl.SSL_set_connect_state(ssl)
    id = nextId.getAndIncrement()
    registry.put(id, this)
    LibSsl.SSL_set_ex_data(ssl, exIndex, fromRawPtr(Intrinsics.castLongToRawPtr(id)))

    // protocols
    if (enabledProtocols.isEmpty) throw new SSLHandshakeException("No appropriate protocol (protocol is disabled or cipher suites are inappropriate)")
    val versions = enabledProtocols.map(OpenSslContextConfig.protocolVersion)
    LibSsl.SSL_ctrl(ssl, SSL_CTRL_SET_MIN_PROTO_VERSION, versions.min.toLong.toSize, null)
    LibSsl.SSL_ctrl(ssl, SSL_CTRL_SET_MAX_PROTO_VERSION, versions.max.toLong.toSize, null)

    // cipher suites: TLS 1.3 ones by IANA name, the others by their OpenSSL names
    if (!java.util.Arrays.equals(enabledSuites.asInstanceOf[Array[AnyRef]], config.defaultCipherSuites().asInstanceOf[Array[AnyRef]])) {
      val (tls13, older) = enabledSuites.partition(s => !s.contains("_WITH_"))
      Zone.acquire { implicit z =>
        LibSsl.SSL_set_ciphersuites(ssl, toCString(tls13.mkString(":")))
        val names = older.flatMap { s =>
          val n = LibSsl.OPENSSL_cipher_name(toCString(s))
          val str = if (n == null) "" else fromCString(n)
          if (str.isEmpty || str == "(NONE)") None else Some(str)
        }
        if (names.nonEmpty) LibSsl.SSL_set_cipher_list(ssl, toCString(names.mkString(":")))
        else LibSsl.SSL_set_cipher_list(ssl, toCString("-ALL"))
      }
      LibX509.ERR_clear_error()
    }

    // SNI: JSSE sends the host name when it is a fully qualified name, not an IP literal
    if (host != null && sniAllowed(host)) {
      Zone.acquire { implicit z =>
        LibSsl.SSL_ctrl(ssl, SSL_CTRL_SET_TLSEXT_HOSTNAME, TLSEXT_NAMETYPE_host_name.toLong.toSize, toCString(host))
      }
    }

    // ALPN
    if (applicationProtocols.nonEmpty) {
      val wire = new java.io.ByteArrayOutputStream()
      applicationProtocols.foreach { p =>
        val b = p.getBytes(StandardCharsets.UTF_8)
        if (b.length > 255) throw new SSLException("Application protocol name is too long: " + p)
        wire.write(b.length)
        wire.write(b, 0, b.length)
      }
      val bytes = wire.toByteArray
      LibSsl.SSL_set_alpn_protos(ssl, bytes.at(0), bytes.length.toUInt)
    }
  }

  @throws[IOException]
  override def startHandshake(): Unit = {
    if (closed) throw new SocketException("Socket is closed")
    if (handshakeDone) return
    lock.lock()
    try {
      if (closed) throw new SocketException("Socket is closed")
      if (!handshakeDone) {
        if (ssl == null) setUp()
        var done = false
        while (!done) {
          LibX509.ERR_clear_error()
          val r = LibSsl.SSL_do_handshake(ssl)
          flushOut()
          if (r == 1) done = true
          else
            LibSsl.SSL_get_error(ssl, r) match {
              case SSL_ERROR_WANT_READ =>
                val n = readUnder()
                if (n < 0)
                  throw new SSLHandshakeException(
                    "Remote host terminated the handshake",
                    new EOFException("SSL peer shut down incorrectly")
                  )
                feed(n)
              case SSL_ERROR_WANT_WRITE => ()
              case e                    => throw failure(e, handshaking = true)
            }
        }
        session = OpenSslSession.of(this, ssl, host, port, localCertificates)
        handshakeDone = true
      }
    } catch {
      case e: IOException =>
        releaseNative()
        throw e
    } finally lock.unlock()
  }

  // ---- I/O (all under `lock`, except the wait for network input in `read`) ----

  private def checkOpen(): Unit =
    if (closed || ssl == null) throw new SocketException("Socket is closed")

  /** Writes what OpenSSL produced to the wrapped socket. */
  private def flushOut(): Unit = {
    var pending = LibX509.BIO_ctrl_pending(wbio).toInt
    if (pending > 0) {
      if (underOut == null) underOut = under.getOutputStream()
      while (pending > 0) {
        val n = LibX509.BIO_read(wbio, outBuf.at(0), Math.min(pending, outBuf.length))
        if (n > 0) underOut.write(outBuf, 0, n)
        pending = LibX509.BIO_ctrl_pending(wbio).toInt
      }
      underOut.flush()
    }
  }

  /** One read of the wrapped socket into `inBuf`; -1 at end of stream. */
  private def readUnder(): Int = {
    if (underIn == null) underIn = under.getInputStream()
    underIn.read(inBuf, 0, inBuf.length)
  }

  private def feed(n: Int): Unit =
    if (n > 0) LibX509.BIO_write(rbio, inBuf.at(0), n)

  private[openssl] def appRead(b: Array[Byte], off: Int, len: Int): Int = {
    if (b == null) throw new NullPointerException()
    if (off < 0 || len < 0 || len > b.length - off) throw new IndexOutOfBoundsException()
    if (len == 0) return 0
    startHandshake()
    lock.lock()
    try {
      while (true) {
        checkOpen()
        if (inboundDone) return -1
        LibX509.ERR_clear_error()
        val r = LibSsl.SSL_read(ssl, b.at(off), len)
        if (r > 0) {
          flushOut()
          return r
        }
        val err = LibSsl.SSL_get_error(ssl, r)
        flushOut()
        err match {
          case SSL_ERROR_WANT_READ =>
            lock.unlock()
            val n =
              try readUnder()
              finally lock.lock()
            checkOpen()
            if (n < 0) {
              inboundDone = true
              return -1
            }
            feed(n)
          case SSL_ERROR_WANT_WRITE => ()
          case SSL_ERROR_ZERO_RETURN =>
            inboundDone = true
            return -1
          case e => throw failure(e, handshaking = false)
        }
      }
      -1
    } finally lock.unlock()
  }

  private[openssl] def appAvailable(): Int = {
    lock.lock()
    try {
      checkOpen()
      if (!handshakeDone) 0 else LibSsl.SSL_pending(ssl)
    } finally lock.unlock()
  }

  private[openssl] def appWrite(b: Array[Byte], off: Int, len: Int): Unit = {
    if (b == null) throw new NullPointerException()
    if (off < 0 || len < 0 || len > b.length - off) throw new IndexOutOfBoundsException()
    if (len == 0) return
    startHandshake()
    lock.lock()
    try {
      var written = 0
      while (written < len) {
        checkOpen()
        LibX509.ERR_clear_error()
        val r = LibSsl.SSL_write(ssl, b.at(off + written), len - written)
        flushOut()
        if (r > 0) written += r
        else
          LibSsl.SSL_get_error(ssl, r) match {
            case SSL_ERROR_WANT_READ =>
              val n = readUnder()
              if (n < 0) throw new SocketException("Connection closed by remote host")
              feed(n)
            case SSL_ERROR_WANT_WRITE => ()
            case e                    => throw failure(e, handshaking = false)
          }
      }
    } finally lock.unlock()
  }

  private[openssl] def appFlush(): Unit = {
    lock.lock()
    try {
      checkOpen()
      flushOut()
    } finally lock.unlock()
  }

  /** The JSSE exception for a failed OpenSSL call (docs/SSL.md 5.4). Under `lock`. */
  private def failure(sslError: Int, handshaking: Boolean): IOException = {
    val detail = X509Support.errors()
    if (trustFailure != null) {
      val t = trustFailure
      trustFailure = null
      val e = new SSLHandshakeException(t.getMessage)
      e.initCause(t)
      e
    } else if (keyFailure != null) {
      val t = keyFailure
      keyFailure = null
      val e = new SSLHandshakeException(String.valueOf(t))
      e.initCause(t)
      e
    } else if (receivedAlert >= 0) {
      val (name, handshakeOnly) = alertName(receivedAlert)
      val msg = "Received fatal alert: " + name
      if (handshaking || handshakeOnly) new SSLHandshakeException(msg) else new SSLException(msg)
    } else if (sslError == SSL_ERROR_SYSCALL && detail.isEmpty) {
      new SocketException("Connection reset")
    } else {
      val msg = if (detail.isEmpty) "SSL error " + sslError else detail
      if (handshaking) new SSLHandshakeException(msg) else new SSLException(msg)
    }
  }

  /** Frees the native state and unregisters this socket. Under `lock`. */
  private def releaseNative(): Unit = {
    if (ssl != null) {
      LibSsl.SSL_free(ssl) // frees both BIOs
      ssl = null
      rbio = null
      wbio = null
    }
    if (ctx != null) {
      LibSsl.SSL_CTX_free(ctx)
      ctx = null
    }
    if (id != 0L) {
      registry.remove(id)
      id = 0L
    }
  }

  // ---- java.net.Socket ----

  override def getInputStream(): InputStream = {
    if (closed) throw new SocketException("Socket is closed")
    if (appIn == null) appIn = new AppInputStream(this)
    appIn
  }

  override def getOutputStream(): OutputStream = {
    if (closed) throw new SocketException("Socket is closed")
    if (appOut == null) appOut = new AppOutputStream(this)
    appOut
  }

  override def close(): Unit = {
    if (closed) return
    closed = true
    if (lock.tryLock()) {
      try {
        if (ssl != null && handshakeDone) {
          try {
            LibSsl.SSL_shutdown(ssl) // close_notify
            flushOut()
          } catch { case _: IOException => () }
        }
        releaseNative()
      } finally lock.unlock()
    } else {
      // another thread is in an I/O call: closing the wrapped socket ends it
      if (autoClose) under.close()
      lock.lock()
      try releaseNative()
      finally lock.unlock()
    }
    LibX509.ERR_clear_error()
    if (autoClose) under.close()
  }

  override def isClosed(): Boolean = closed || (autoClose && under.isClosed())
  override def isConnected(): Boolean = under.isConnected()
  override def isBound(): Boolean = under.isBound()
  override def isInputShutdown(): Boolean = under.isInputShutdown()
  override def isOutputShutdown(): Boolean = under.isOutputShutdown()

  override def shutdownInput(): Unit =
    throw new UnsupportedOperationException("The method shutdownInput() is not supported in SSLSocket")
  override def shutdownOutput(): Unit =
    throw new UnsupportedOperationException("The method shutdownOutput() is not supported in SSLSocket")

  override def connect(endpoint: SocketAddress): Unit =
    throw new SocketException("Underlying socket is already connected")
  override def connect(endpoint: SocketAddress, timeout: Int): Unit =
    throw new SocketException("Underlying socket is already connected")
  override def bind(bindpoint: SocketAddress): Unit =
    throw new SocketException("Underlying socket is already connected")

  override def getInetAddress(): InetAddress = under.getInetAddress()
  override def getLocalAddress(): InetAddress = under.getLocalAddress()
  override def getPort(): Int = under.getPort()
  override def getLocalPort(): Int = under.getLocalPort()
  override def getRemoteSocketAddress(): SocketAddress = under.getRemoteSocketAddress()
  override def getLocalSocketAddress(): SocketAddress = under.getLocalSocketAddress()

  override def setTcpNoDelay(on: Boolean): Unit = under.setTcpNoDelay(on)
  override def getTcpNoDelay(): Boolean = under.getTcpNoDelay()
  override def setSoLinger(on: Boolean, linger: Int): Unit = under.setSoLinger(on, linger)
  override def getSoLinger(): Int = under.getSoLinger()
  override def setOOBInline(on: Boolean): Unit = under.setOOBInline(on)
  override def getOOBInline(): Boolean = under.getOOBInline()
  override def sendUrgentData(data: Int): Unit =
    throw new SocketException("This method is not supported by SSLSockets")
  override def setSoTimeout(timeout: Int): Unit = under.setSoTimeout(timeout)
  override def getSoTimeout(): Int = under.getSoTimeout()
  override def setSendBufferSize(size: Int): Unit = under.setSendBufferSize(size)
  override def getSendBufferSize(): Int = under.getSendBufferSize()
  override def setReceiveBufferSize(size: Int): Unit = under.setReceiveBufferSize(size)
  override def getReceiveBufferSize(): Int = under.getReceiveBufferSize()
  override def setKeepAlive(on: Boolean): Unit = under.setKeepAlive(on)
  override def getKeepAlive(): Boolean = under.getKeepAlive()
  override def setTrafficClass(tc: Int): Unit = under.setTrafficClass(tc)
  override def getTrafficClass(): Int = under.getTrafficClass()
  override def setReuseAddress(on: Boolean): Unit = under.setReuseAddress(on)
  override def getReuseAddress(): Boolean = under.getReuseAddress()

  override def toString(): String = s"SSLSocket[$host:$port, wrapping $under]"
}

object OpenSslSocket {

  private final val BufferSize = 16709 // one TLS record with overhead, JSSE's packet buffer size

  // ---- callback registry: OpenSSL keeps an id in the SSL's ex-data, the map keeps the socket ----

  private val registry = new ConcurrentHashMap[Long, OpenSslSocket]()
  private val nextId = new AtomicLong(1L)

  private lazy val exIndex: Int =
    LibX509.CRYPTO_get_ex_new_index(CRYPTO_EX_INDEX_SSL, 0L.toSize, null, null, null, null)

  private def socketOf(ssl: Ptr[Byte]): OpenSslSocket = {
    val p = LibSsl.SSL_get_ex_data(ssl, exIndex)
    if (p == null) null else registry.get(Intrinsics.castRawPtrToLong(toRawPtr(p)))
  }

  /** JSSE does not send SNI for IP literals or names without a dot. */
  private def sniAllowed(host: String): Boolean =
    host.indexOf('.') > 0 && !host.endsWith(".") && !host.contains(":") &&
      !host.forall(c => c == '.' || Character.isDigit(c))

  /** `checkServerTrusted`'s `authType`: the key exchange for TLS 1.2, `UNKNOWN` for TLS 1.3. */
  private def authType(ssl: Ptr[Byte]): String = {
    var cipher = LibSsl.SSL_get_pending_cipher(ssl)
    if (cipher == null) cipher = LibSsl.SSL_get_current_cipher(ssl)
    if (cipher == null) "UNKNOWN"
    else {
      val kx = LibSsl.SSL_CIPHER_get_kx_nid(cipher)
      val auth = LibSsl.SSL_CIPHER_get_auth_nid(cipher)
      val a = auth match {
        case NID_auth_rsa   => "RSA"
        case NID_auth_ecdsa => "ECDSA"
        case NID_auth_dss   => "DSS"
        case _              => ""
      }
      kx match {
        case NID_kx_rsa                  => "RSA"
        case NID_kx_ecdhe if a.nonEmpty => "ECDHE_" + a
        case NID_kx_dhe if a.nonEmpty   => "DHE_" + a
        case _                          => "UNKNOWN"
      }
    }
  }

  /** Replaces OpenSSL's chain verification: the context's trust manager decides. */
  private val verifyCallback: CFuncPtr2[Ptr[Byte], Ptr[Byte], CInt] =
    CFuncPtr2.fromScalaFunction { (storeCtx: Ptr[Byte], _: Ptr[Byte]) =>
      val ssl = LibX509.X509_STORE_CTX_get_ex_data(storeCtx, LibSsl.SSL_get_ex_data_X509_STORE_CTX_idx())
      val sock = if (ssl == null) null else socketOf(ssl)
      if (sock == null) 0
      else {
        try {
          val untrusted = LibX509.X509_STORE_CTX_get0_untrusted(storeCtx)
          val chain: Array[X509Certificate] =
            if (untrusted != null && LibX509.OPENSSL_sk_num(untrusted) > 0)
              Array.tabulate(LibX509.OPENSSL_sk_num(untrusted)) { i =>
                OpenSslX509Certificate.fromNative(LibX509.OPENSSL_sk_value(untrusted, i))
              }
            else Array(OpenSslX509Certificate.fromNative(LibX509.X509_STORE_CTX_get0_cert(storeCtx)))
          sock.contextConfig.trustManager.checkServerTrusted(chain, authType(ssl))
          1
        } catch {
          case t: Throwable => {
            sock.trustFailure = t
            LibX509.X509_STORE_CTX_set_error(storeCtx, LibX509.Const.X509_V_ERR_APPLICATION_VERIFICATION)
            0
          }
        }
      }
    }

  /** JSSE key type names for the key types a TLS 1.3 server accepts (its signature schemes). */
  private def sigSchemeKeyType(code: Int): String = code match {
    case 0x0401 | 0x0501 | 0x0601 | 0x0201 | 0x0804 | 0x0805 | 0x0806 => "RSA"
    case 0x0809 | 0x080a | 0x080b                                     => "RSASSA-PSS"
    case 0x0403 | 0x0503 | 0x0603 | 0x0203                            => "EC"
    case 0x0807 | 0x0808                                              => "EdDSA"
    case 0x0402 | 0x0502 | 0x0602 | 0x0202                            => "DSA"
    case _                                                            => null
  }

  private def keyTypes(ssl: Ptr[Byte]): Array[String] = {
    val out = new java.util.LinkedHashSet[String]()
    if (LibSsl.SSL_version(ssl) >= TLS1_3_VERSION) {
      val rsig = stackalloc[CUnsignedChar]()
      val rhash = stackalloc[CUnsignedChar]()
      val n = LibSsl.SSL_get_sigalgs(ssl, -1, null, null, null, null, null)
      var i = 0
      while (i < n) {
        LibSsl.SSL_get_sigalgs(ssl, i, null, null, null, rsig, rhash)
        val kt = sigSchemeKeyType(((!rhash).toInt << 8) | (!rsig).toInt)
        if (kt != null) out.add(kt)
        i += 1
      }
    } else {
      val types = stackalloc[Ptr[Byte]]()
      val n = LibSsl.SSL_ctrl(ssl, SSL_CTRL_GET_CLIENT_CERT_TYPES, 0L.toSize, types.asInstanceOf[Ptr[Byte]]).toInt
      val tp: Ptr[Byte] = !types
      var i = 0
      while (i < n) {
        (tp(i).toInt & 0xff) match {
          case 1  => out.add("RSA") // rsa_sign
          case 2  => out.add("DSA") // dss_sign
          case 64 => out.add("EC") // ecdsa_sign
          case _  =>
        }
        i += 1
      }
    }
    out.toArray(new Array[String](0))
  }

  private def acceptedIssuers(ssl: Ptr[Byte]): Array[Principal] = {
    val names = LibSsl.SSL_get_client_CA_list(ssl)
    if (names == null) new Array[Principal](0)
    else
      Array.tabulate[Principal](LibX509.OPENSSL_sk_num(names)) { i =>
        new X500Principal(X509Support.nameToDer(LibX509.OPENSSL_sk_value(names, i)))
      }
  }

  /** When the server asks for a client certificate: the context's key manager chooses one. */
  private val certCallback: CFuncPtr2[Ptr[Byte], Ptr[Byte], CInt] =
    CFuncPtr2.fromScalaFunction { (ssl: Ptr[Byte], _: Ptr[Byte]) =>
      val sock = socketOf(ssl)
      if (sock == null) 0
      else {
        val km = sock.contextConfig.keyManager
        if (km == null) 1
        else
          try {
            val issuers = acceptedIssuers(ssl)
            val types = keyTypes(ssl)
            // JSSE asks once per acceptable key type, in the server's order
            var alias: String = null
            var i = 0
            while (alias == null && i < types.length) {
              alias = km.chooseClientAlias(Array(types(i)), issuers, sock)
              i += 1
            }
            if (alias != null) {
              val chain = km.getCertificateChain(alias)
              val key = km.getPrivateKey(alias)
              if (chain != null && chain.nonEmpty && key != null) {
                val ok = useCertificate(ssl, chain, key)
                if (ok) sock.localCertificates = chain.clone()
              }
            }
            1
          } catch {
            case t: Throwable => {
              sock.keyFailure = t
              0
            }
          }
      }
    }

  private def useCertificate(ssl: Ptr[Byte], chain: Array[X509Certificate], key: java.security.PrivateKey): Boolean = {
    val leaf = X509Support.x509FromDer(chain(0).getEncoded())
    if (leaf == null) return false
    try {
      if (LibSsl.SSL_use_certificate(ssl, leaf) != 1) return false
    } finally LibX509.X509_free(leaf)
    LibSsl.SSL_ctrl(ssl, SSL_CTRL_CHAIN, 0L.toSize, null) // clear the chain
    var i = 1
    while (i < chain.length) {
      val x = X509Support.x509FromDer(chain(i).getEncoded())
      if (x != null) {
        LibSsl.SSL_ctrl(ssl, SSL_CTRL_CHAIN_CERT, 1L.toSize, x) // add1: takes its own reference
        LibX509.X509_free(x)
      }
      i += 1
    }
    val encoded = key.getEncoded()
    if (encoded == null) return false
    KeySupport.withPkcs8(encoded) { pkey =>
      pkey != null && LibSsl.SSL_use_PrivateKey(ssl, pkey) == 1
    }
  }

  /** Records alerts, for JSSE's "Received fatal alert: ..." messages. */
  private val infoCallback: CFuncPtr3[Ptr[Byte], CInt, CInt, Unit] =
    CFuncPtr3.fromScalaFunction { (ssl: Ptr[Byte], where: CInt, ret: CInt) =>
      if ((where & SSL_CB_ALERT) != 0) {
        val sock = socketOf(ssl)
        if (sock != null) {
          val level = (ret >> 8) & 0xff
          val desc = ret & 0xff
          if ((where & SSL_CB_READ) != 0) {
            if (level == 2 || desc != 0) sock.receivedAlert = desc
          } else sock.sentAlert = desc
        }
      }
    }

  /** JSSE's alert names and whether JSSE reports the alert as a handshake failure. */
  private[openssl] def alertName(desc: Int): (String, Boolean) = desc match {
    case 0   => ("close_notify", false)
    case 10  => ("unexpected_message", false)
    case 20  => ("bad_record_mac", false)
    case 21  => ("decryption_failed", false)
    case 22  => ("record_overflow", false)
    case 30  => ("decompression_failure", false)
    case 40  => ("handshake_failure", true)
    case 41  => ("no_certificate", true)
    case 42  => ("bad_certificate", true)
    case 43  => ("unsupported_certificate", true)
    case 44  => ("certificate_revoked", true)
    case 45  => ("certificate_expired", true)
    case 46  => ("certificate_unknown", true)
    case 47  => ("illegal_parameter", true)
    case 48  => ("unknown_ca", true)
    case 49  => ("access_denied", true)
    case 50  => ("decode_error", true)
    case 51  => ("decrypt_error", true)
    case 60  => ("export_restriction", true)
    case 70  => ("protocol_version", true)
    case 71  => ("insufficient_security", true)
    case 80  => ("internal_error", false)
    case 86  => ("inappropriate_fallback", false)
    case 90  => ("user_canceled", false)
    case 100 => ("no_renegotiation", true)
    case 109 => ("missing_extension", true)
    case 110 => ("unsupported_extension", true)
    case 111 => ("certificate_unobtainable", true)
    case 112 => ("unrecognized_name", true)
    case 113 => ("bad_certificate_status_response", true)
    case 114 => ("bad_certificate_hash_value", true)
    case 115 => ("unknown_psk_identity", true)
    case 116 => ("certificate_required", true)
    case 120 => ("no_application_protocol", true)
    case d   => ("<UNKNOWN ALERT: " + d + ">", false)
  }

  private final class AppInputStream(s: OpenSslSocket) extends InputStream {
    private val one = new Array[Byte](1)
    override def read(): Int = {
      val n = s.appRead(one, 0, 1)
      if (n <= 0) -1 else one(0) & 0xff
    }
    override def read(b: Array[Byte], off: Int, len: Int): Int = s.appRead(b, off, len)
    override def available(): Int = s.appAvailable()
    override def close(): Unit = s.close()
  }

  private final class AppOutputStream(s: OpenSslSocket) extends OutputStream {
    private val one = new Array[Byte](1)
    override def write(b: Int): Unit = {
      one(0) = b.toByte
      s.appWrite(one, 0, 1)
    }
    override def write(b: Array[Byte], off: Int, len: Int): Unit = s.appWrite(b, off, len)
    override def flush(): Unit = s.appFlush()
    override def close(): Unit = s.close()
  }
}

/** The session of an [[OpenSslSocket]], captured when the handshake completes. */
final class OpenSslSession private (
    id: Array[Byte],
    protocol: String,
    cipherSuite: String,
    peerCertificates: Array[Certificate],
    localCertificates: Array[Certificate],
    host: String,
    port: Int,
    private[openssl] val applicationProtocol: String
) extends SSLSession {
  private val created = System.currentTimeMillis()
  @volatile private var valid = true
  private val values = new ConcurrentHashMap[String, Object]()

  override def getId(): Array[Byte] = id.clone()
  override def getCreationTime(): Long = created
  override def getLastAccessedTime(): Long = created
  override def invalidate(): Unit = valid = false
  override def isValid(): Boolean = valid && peerCertificates != null

  override def putValue(name: String, value: Object): Unit = {
    if (name == null || value == null) throw new IllegalArgumentException("arguments can not be null")
    values.put(name, value)
  }
  override def getValue(name: String): Object = {
    if (name == null) throw new IllegalArgumentException("argument can not be null")
    values.get(name)
  }
  override def removeValue(name: String): Unit = {
    if (name == null) throw new IllegalArgumentException("argument can not be null")
    values.remove(name)
  }
  override def getValueNames(): Array[String] = values.keySet().toArray(new Array[String](0))

  override def getPeerCertificates(): Array[Certificate] = {
    if (peerCertificates == null || peerCertificates.isEmpty)
      throw new SSLPeerUnverifiedException("peer not authenticated")
    peerCertificates.clone()
  }

  override def getLocalCertificates(): Array[Certificate] =
    if (localCertificates == null) null else localCertificates.clone()

  override def getPeerPrincipal(): Principal =
    getPeerCertificates()(0).asInstanceOf[X509Certificate].getSubjectX500Principal()

  override def getLocalPrincipal(): Principal =
    if (localCertificates == null || localCertificates.isEmpty) null
    else localCertificates(0).asInstanceOf[X509Certificate].getSubjectX500Principal()

  override def getCipherSuite(): String = cipherSuite
  override def getProtocol(): String = protocol
  override def getPeerHost(): String = host
  override def getPeerPort(): Int = port
  override def getPacketBufferSize(): Int = 16709
  override def getApplicationBufferSize(): Int = 16384

  override def toString(): String = s"Session(${created}|$cipherSuite)"
}

object OpenSslSession {

  /** JSSE's session of a socket whose handshake failed. */
  private[openssl] val Null: OpenSslSession =
    new OpenSslSession(new Array[Byte](0), "NONE", "SSL_NULL_WITH_NULL_NULL", null, null, null, -1, null)

  private[openssl] def of(
      sock: OpenSslSocket,
      ssl: Ptr[Byte],
      host: String,
      port: Int,
      local: Array[X509Certificate]
  ): OpenSslSession = {
    val sk = LibSsl.SSL_get_peer_cert_chain(ssl)
    val peers: Array[Certificate] =
      if (sk == null) new Array[Certificate](0)
      else
        Array.tabulate[Certificate](LibX509.OPENSSL_sk_num(sk)) { i =>
          OpenSslX509Certificate.fromNative(LibX509.OPENSSL_sk_value(sk, i))
        }
    val cipher = LibSsl.SSL_get_current_cipher(ssl)
    val suite = if (cipher == null) "SSL_NULL_WITH_NULL_NULL" else fromCString(LibSsl.SSL_CIPHER_standard_name(cipher))
    val idLen = stackalloc[CUnsignedInt]()
    val sess = LibSsl.SSL_get_session(ssl)
    val sid =
      if (sess == null) new Array[Byte](0)
      else {
        val p = LibSsl.SSL_SESSION_get_id(sess, idLen)
        X509Support.copyOut(p, (!idLen).toInt)
      }
    val alpnData = stackalloc[Ptr[Byte]]()
    val alpnLen = stackalloc[CUnsignedInt]()
    LibSsl.SSL_get0_alpn_selected(ssl, alpnData, alpnLen)
    val alpn =
      if (!alpnData == null || (!alpnLen).toInt == 0) ""
      else new String(X509Support.copyOut(!alpnData, (!alpnLen).toInt), StandardCharsets.UTF_8)
    new OpenSslSession(
      sid,
      fromCString(LibSsl.SSL_get_version(ssl)),
      suite,
      peers,
      if (local == null) null else local.map(c => c: Certificate),
      host,
      port,
      alpn
    )
  }
}
