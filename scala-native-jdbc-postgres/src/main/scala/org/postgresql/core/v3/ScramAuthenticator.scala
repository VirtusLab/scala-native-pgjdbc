/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.core.{PGStream, PgMessageType}
import org.postgresql.util.{GT, PSQLException, PSQLState}

import com.ongres.scram.client.ScramClient
import com.ongres.scram.common.{
  ClientFinalMessage,
  ClientFirstMessage,
  StringPreparation
}
import com.ongres.scram.common.exception.ScramException
import com.ongres.scram.common.util.TlsServerEndpoint

import java.io.IOException
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.cert.{
  Certificate,
  CertificateEncodingException,
  X509Certificate
}
import java.util.{ArrayList, List}
import java.util.function.Supplier
import java.util.logging.{Level, Logger}

import javax.net.ssl.{SSLPeerUnverifiedException, SSLSession, SSLSocket}

import scala.util.boundary
import scala.util.boundary.break

private[v3] final class ScramAuthenticator @throws[PSQLException] private[v3] (
    password: Array[Char],
    private val pgStream: PGStream,
    channelBinding: ChannelBinding
) {
  private val scramClient: ScramClient =
    ScramAuthenticator.initializeScramClient(password, pgStream, channelBinding)

  @throws[IOException]
  private[v3] def handleAuthenticationSASL(): Unit = {
    val clientFirstMessage: ClientFirstMessage =
      scramClient.clientFirstMessage()
    ScramAuthenticator.LOGGER.log(
      Level.FINEST,
      " FE=> SASLInitialResponse( {0} )",
      clientFirstMessage
    )
    val scramMechanismName = scramClient.getScramMechanism().getName()
    val scramMechanismNameBytes =
      scramMechanismName.getBytes(StandardCharsets.UTF_8)
    val clientFirstMessageBytes =
      clientFirstMessage.toString().getBytes(StandardCharsets.UTF_8)
    sendAuthenticationMessage(
      (scramMechanismNameBytes.length + 1) + 4 + clientFirstMessageBytes.length,
      pgStream => {
        pgStream.send(scramMechanismNameBytes)
        pgStream.sendChar(0) // List terminated in '\0'
        pgStream.sendInteger4(clientFirstMessageBytes.length)
        pgStream.send(clientFirstMessageBytes)
      }
    )
  }

  @throws[IOException]
  @throws[PSQLException]
  private[v3] def handleAuthenticationSASLContinue(length: Int): Unit = {
    val receivedServerFirstMessage = pgStream.receiveString(length)
    ScramAuthenticator.LOGGER.log(
      Level.FINEST,
      " <=BE AuthenticationSASLContinue( {0} )",
      receivedServerFirstMessage
    )
    try {
      scramClient.serverFirstMessage(receivedServerFirstMessage)
    } catch {
      case e @ (_: ScramException | _: IllegalStateException |
          _: IllegalArgumentException) =>
        throw new PSQLException(
          GT.tr("SCRAM authentication failed: {0}", e.getMessage()),
          PSQLState.CONNECTION_REJECTED,
          e
        )
    }

    val clientFinalMessage: ClientFinalMessage =
      scramClient.clientFinalMessage()
    ScramAuthenticator.LOGGER.log(
      Level.FINEST,
      " FE=> SASLResponse( {0} )",
      clientFinalMessage
    )
    val clientFinalMessageBytes =
      clientFinalMessage.toString().getBytes(StandardCharsets.UTF_8)
    sendAuthenticationMessage(
      clientFinalMessageBytes.length,
      pgStream => pgStream.send(clientFinalMessageBytes)
    )
  }

  @throws[IOException]
  @throws[PSQLException]
  private[v3] def handleAuthenticationSASLFinal(length: Int): Unit = {
    val serverFinalMessage = pgStream.receiveString(length)
    ScramAuthenticator.LOGGER.log(
      Level.FINEST,
      " <=BE AuthenticationSASLFinal( {0} )",
      serverFinalMessage
    )
    try {
      scramClient.serverFinalMessage(serverFinalMessage)
    } catch {
      case e @ (_: ScramException | _: IllegalStateException |
          _: IllegalArgumentException) =>
        throw new PSQLException(
          GT.tr("SCRAM authentication failed: {0}", e.getMessage()),
          PSQLState.CONNECTION_REJECTED,
          e
        )
    }
  }

  @throws[IOException]
  private def sendAuthenticationMessage(
      bodyLength: Int,
      bodySender: ScramAuthenticator.BodySender
  ): Unit = {
    pgStream.sendChar(PgMessageType.SASL_INITIAL_RESPONSE)
    pgStream.sendInteger4(Integer.BYTES + bodyLength)
    bodySender.sendBody(pgStream)
    pgStream.flush()
  }
}

private[v3] object ScramAuthenticator {
  private val LOGGER = Logger.getLogger(classOf[ScramAuthenticator].getName)

  @throws[PSQLException]
  private def initializeScramClient(
      password: Array[Char],
      stream: PGStream,
      channelBinding: ChannelBinding
  ): ScramClient = {
    try {
      LOGGER.log(Level.FINEST, "channelBinding( {0} )", channelBinding)
      val cbindData = getChannelBindingData(stream, channelBinding)
      val advertisedMechanisms = this.advertisedMechanisms(stream, channelBinding)
      val client = ScramClient
        .builder()
        .advertisedMechanisms(advertisedMechanisms)
        .username("*") // username is ignored by server, startup message is used instead
        .password(password)
        .channelBinding(TlsServerEndpoint.TLS_SERVER_END_POINT, cbindData)
        .stringPreparation(StringPreparation.POSTGRESQL_PREPARATION)
        .build()

      LOGGER.log(
        Level.FINEST,
        new Supplier[String] {
          override def get(): String =
            " Using SCRAM mechanism: " + client.getScramMechanism().getName()
        }
      )
      client
    } catch {
      case e @ (_: IllegalArgumentException | _: IOException) =>
        throw new PSQLException(
          GT.tr("Invalid SCRAM client initialization", e),
          PSQLState.CONNECTION_REJECTED
        )
    }
  }

  @throws[PSQLException]
  @throws[IOException]
  private def advertisedMechanisms(
      stream: PGStream,
      channelBinding: ChannelBinding
  ): List[String] = {
    val mechanisms: List[String] = new ArrayList[String]()
    mechanisms.add(stream.receiveString())
    while (stream.peekChar() != 0) {
      mechanisms.add(stream.receiveString())
    }
    val c = stream.receiveChar()
    // Java assert (disabled by default, no -ea), not executed: c == 0
    if (mechanisms.isEmpty()) {
      throw new PSQLException(
        GT.tr("Received AuthenticationSASL message with 0 mechanisms!"),
        PSQLState.CONNECTION_REJECTED
      )
    }
    LOGGER.log(Level.FINEST, " <=BE AuthenticationSASL( {0} )", mechanisms)
    if (
      channelBinding == ChannelBinding.REQUIRE
      && !mechanisms.stream().anyMatch(m => m.endsWith("-PLUS"))
    ) {
      throw new PSQLException(
        GT.tr(
          "Channel Binding is required, but server did not offer an "
            + "authentication method that supports channel binding"
        ),
        PSQLState.CONNECTION_REJECTED
      )
    }
    mechanisms
  }

  @throws[PSQLException]
  private def getChannelBindingData(
      stream: PGStream,
      channelBinding: ChannelBinding
  ): Array[Byte] = boundary {
    if (channelBinding == ChannelBinding.DISABLE) {
      break(new Array[Byte](0))
    }

    val socket: Socket = stream.getSocket()
    if (socket.isInstanceOf[SSLSocket]) {
      val session: SSLSession = socket.asInstanceOf[SSLSocket].getSession()
      // Scala Native: the return inside try sets `bindingData`, tested after it. A break inside `try` throws
      // boundary.Break, and on Native a throw runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
      var bindingData: Array[Byte] | Null = null
      try {
        val certificates: Array[Certificate] | Null =
          session.getPeerCertificates()
        if (certificates != null && certificates.nn.length > 0) {
          val peerCert =
            certificates.nn(0) // First certificate is the peer's certificate
          peerCert match {
            case cert: X509Certificate =>
              bindingData = TlsServerEndpoint.getChannelBindingData(cert)
            case _ =>
          }
        }
      } catch {
        case e @ (_: CertificateEncodingException |
            _: SSLPeerUnverifiedException) =>
          LOGGER.log(Level.FINEST, "Error extracting channel binding data", e)
          if (channelBinding == ChannelBinding.REQUIRE) {
            throw new PSQLException(
              GT.tr(
                "Channel Binding is required, but could not extract "
                  + "channel binding data from SSL session"
              ),
              PSQLState.CONNECTION_REJECTED
            )
          }
      }
      if (bindingData != null) {
        break(bindingData.nn)
      }
    } else if (channelBinding == ChannelBinding.REQUIRE) {
      throw new PSQLException(
        GT.tr("Channel Binding is required, but SSL is not in use"),
        PSQLState.CONNECTION_REJECTED
      )
    }
    new Array[Byte](0)
  }

  private trait BodySender {
    @throws[IOException]
    def sendBody(pgStream: PGStream): Unit
  }
}
