/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import org.postgresql.PGProperty
import org.postgresql.core.{PGStream, SocketFactoryFactory}
import org.postgresql.jdbc.{SslMode, SslNegotiation}
import org.postgresql.util.{GT, ObjectFactory, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness

import java.io.IOException
import java.util.Properties
import java.util.logging.{Level, Logger}
import javax.net.ssl.{HostnameVerifier, SSLParameters, SSLSocket, SSLSocketFactory}

// Scala Native: pgjdbc's MakeSSL extends ObjectFactory to call its static instantiate; ObjectFactory
// is a Scala object here, so MakeSSL calls ObjectFactory.instantiate directly.
class MakeSSL

object MakeSSL {

  private val LOGGER: Logger = Logger.getLogger(classOf[MakeSSL].getName)

  @throws[PSQLException]
  @throws[IOException]
  def convert(stream: PGStream, info: Properties): Unit = {
    LOGGER.log(Level.FINE, "converting regular socket connection to ssl")

    val factory: SSLSocketFactory = SocketFactoryFactory.getSslSocketFactory(info)
    var newConnection: SSLSocket = null
    try {
      newConnection = factory
        .createSocket(
          stream.getSocket(),
          stream.getHostSpec().getHost(),
          stream.getHostSpec().getPort(),
          true
        )
        .asInstanceOf[SSLSocket]
      val connectTimeoutSeconds = PGProperty.CONNECT_TIMEOUT.getInt(info)
      newConnection.setSoTimeout(connectTimeoutSeconds * 1000)
      if (
        SslNegotiation.of(Nullness.castNonNull(PGProperty.SSL_NEGOTIATION.getOrDefault(info))) ==
          SslNegotiation.DIRECT
      ) {
        val sslParameters: SSLParameters = newConnection.getSSLParameters()
        sslParameters.setApplicationProtocols(Array[String]("postgresql"))
        newConnection.setSSLParameters(sslParameters)
      }
      // We must invoke manually, otherwise the exceptions are hidden
      newConnection.setUseClientMode(true)
      newConnection.startHandshake()
    } catch {
      case ex: IOException =>
        throw new PSQLException(
          GT.tr("SSL error: {0}", ex.getMessage()),
          PSQLState.CONNECTION_FAILURE,
          ex
        )
    }
    factory match {
      case f: LibPQFactory => // throw any KeyManager exception
        f.throwKeyManagerException()
      case _ =>
    }

    val sslMode = SslMode.of(info)
    if (sslMode.verifyPeerName()) {
      verifyPeerName(stream, info, newConnection)
    }
    // Zero timeout (default) means infinite
    val socketTimeout = PGProperty.SOCKET_TIMEOUT.getInt(info)
    newConnection.setSoTimeout(socketTimeout * 1000)
    stream.changeSocket(newConnection)
  }

  @throws[PSQLException]
  private def verifyPeerName(stream: PGStream, info: Properties, newConnection: SSLSocket): Unit = {
    var hvn: HostnameVerifier = null
    var sslhostnameverifier = PGProperty.SSL_HOSTNAME_VERIFIER.getOrDefault(info)
    if (sslhostnameverifier == null) {
      hvn = PGjdbcHostnameVerifier.INSTANCE
      sslhostnameverifier = "PgjdbcHostnameVerifier"
    } else {
      try {
        hvn = ObjectFactory.instantiate(classOf[HostnameVerifier], sslhostnameverifier, info, false, null)
      } catch {
        case e: Exception =>
          throw new PSQLException(
            GT.tr(
              "The HostnameVerifier class provided {0} could not be instantiated.",
              sslhostnameverifier
            ),
            PSQLState.CONNECTION_FAILURE,
            e
          )
      }
    }

    if (hvn.verify(stream.getHostSpec().getHost(), newConnection.getSession())) {
      return
    }

    throw new PSQLException(
      GT.tr(
        "The hostname {0} could not be verified by hostnameverifier {1}.",
        stream.getHostSpec().getHost(),
        sslhostnameverifier
      ),
      PSQLState.CONNECTION_FAILURE
    )
  }
}
