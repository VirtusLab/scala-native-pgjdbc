/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.internal.openssl

import java.io.IOException
import java.net.{InetAddress, Socket, SocketException}

import javax.net.ssl.{SSLSocketFactory, X509KeyManager, X509TrustManager}

import scala.scalanative.unsafe._

/** What an initialized `SSLContext` holds: the key manager (or null), the trust manager and the
  * protocols enabled by default. Not part of pgjdbc.
  */
final class OpenSslContextConfig(
    val keyManager: X509KeyManager,
    val trustManager: X509TrustManager,
    val protocols: Array[String]
) {
  def defaultCipherSuites(): Array[String] = OpenSslContextConfig.defaultSuites.clone()
  def supportedCipherSuites(): Array[String] = OpenSslContextConfig.defaultSuites.clone()
}

object OpenSslContextConfig {

  val SupportedProtocols: Array[String] = Array("TLSv1.3", "TLSv1.2", "TLSv1.1", "TLSv1")

  /** OpenSSL protocol version constants by JSSE name. */
  def protocolVersion(name: String): Int = name match {
    case "TLSv1.3" => LibSsl.Const.TLS1_3_VERSION
    case "TLSv1.2" => LibSsl.Const.TLS1_2_VERSION
    case "TLSv1.1" => LibSsl.Const.TLS1_1_VERSION
    case "TLSv1"   => LibSsl.Const.TLS1_VERSION
    case _         => throw new IllegalArgumentException("Unsupported protocol: " + name)
  }

  /** The IANA names of OpenSSL's default client cipher list (the same names JSSE uses). */
  lazy val defaultSuites: Array[String] = {
    val ctx = LibSsl.SSL_CTX_new(LibSsl.TLS_client_method())
    val ssl = LibSsl.SSL_new(ctx)
    try {
      val sk = LibSsl.SSL_get_ciphers(ssl)
      val n = LibX509.OPENSSL_sk_num(sk)
      val out = new Array[String](n)
      var i = 0
      while (i < n) {
        out(i) = fromCString(LibSsl.SSL_CIPHER_standard_name(LibX509.OPENSSL_sk_value(sk, i)))
        i += 1
      }
      out
    } finally {
      LibSsl.SSL_free(ssl)
      LibSsl.SSL_CTX_free(ctx)
    }
  }
}

/** `SSLContext.getSocketFactory()`: layers [[OpenSslSocket]]s over connected sockets. */
final class OpenSslSocketFactory(config: OpenSslContextConfig) extends SSLSocketFactory {

  override def getDefaultCipherSuites(): Array[String] = config.defaultCipherSuites()

  override def getSupportedCipherSuites(): Array[String] = config.supportedCipherSuites()

  @throws[IOException]
  override def createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket = {
    if (s == null) throw new NullPointerException("the existing socket cannot be null")
    if (!s.isConnected()) throw new SocketException("Underlying socket is not connected")
    new OpenSslSocket(config, s, host, port, autoClose)
  }

  private def layered(s: Socket, host: String): Socket =
    try new OpenSslSocket(config, s, host, s.getPort(), true)
    catch {
      case e: Throwable => { s.close(); throw e }
    }

  override def createSocket(host: String, port: Int): Socket = layered(new Socket(host, port), host)

  override def createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
    layered(new Socket(host, port, localHost, localPort), host)

  override def createSocket(host: InetAddress, port: Int): Socket =
    layered(new Socket(host, port), host.getHostName())

  override def createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
    layered(new Socket(address, port, localAddress, localPort), address.getHostName())
}

/** `SSLSocketFactory.getDefault()` when the default context cannot be created: every socket
  * creation fails with the cause, as JSSE's `DefaultSSLSocketFactory` does.
  */
final class FailingSSLSocketFactory(cause: Exception) extends SSLSocketFactory {
  private def fail(): Nothing = {
    val se = new SocketException(cause.toString)
    se.initCause(cause)
    throw se
  }
  override def getDefaultCipherSuites(): Array[String] = new Array[String](0)
  override def getSupportedCipherSuites(): Array[String] = new Array[String](0)
  override def createSocket(): Socket = fail()
  override def createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket = fail()
  override def createSocket(host: String, port: Int): Socket = fail()
  override def createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = fail()
  override def createSocket(host: InetAddress, port: Int): Socket = fail()
  override def createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
    fail()
}
