/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.client

import com.ongres.scram.common.ClientFinalMessage
import com.ongres.scram.common.ClientFirstMessage
import com.ongres.scram.common.ScramFunctions
import com.ongres.scram.common.ScramMechanism
import com.ongres.scram.common.ServerFinalMessage
import com.ongres.scram.common.ServerFirstMessage
import com.ongres.scram.common.StringPreparation
import com.ongres.scram.common.exception.ScramInvalidServerSignatureException
import com.ongres.scram.common.exception.ScramParseException
import com.ongres.scram.common.exception.ScramServerErrorException
import com.ongres.scram.common.util.Preconditions.checkNotEmpty
import com.ongres.scram.common.util.Preconditions.checkNotNull

/** Processor that allows to generate the client-final-message, as well as
  * process the server-final-message and verify server's signature. Generate the
  * processor by calling either
  * {@code ServerFirstProcessor#clientFinalProcessor(char[])} or
  * {@code ServerFirstProcessor#clientFinalProcessor(byte[], byte[])}.
  */
private[client] final class ClientFinalProcessor private (
    scramMechanism0: ScramMechanism,
    clientKey0: Array[Byte],
    storedKey0: Array[Byte],
    serverKey0: Array[Byte],
    clientFirstMessage0: ClientFirstMessage,
    serverFirstMessage0: ServerFirstMessage
) {

  private val scramMechanism: ScramMechanism = scramMechanism0
  private val clientKey: Array[Byte] = checkNotNull(clientKey0, "clientKey")
  private val storedKey: Array[Byte] = checkNotNull(storedKey0, "storedKey")
  private val serverKey: Array[Byte] = checkNotNull(serverKey0, "serverKey")

  private val clientFirstMessage: ClientFirstMessage = clientFirstMessage0

  private val serverFirstMessage: ServerFirstMessage = serverFirstMessage0
  private var authMessage: String = null

  private[client] def this(
      scramMechanism: ScramMechanism,
      clientKey: Array[Byte],
      serverKey: Array[Byte],
      clientFirstMessage: ClientFirstMessage,
      serverFirstMessage: ServerFirstMessage
  ) = {
    this(
      scramMechanism,
      clientKey,
      ScramFunctions.storedKey(scramMechanism, clientKey),
      serverKey,
      clientFirstMessage,
      serverFirstMessage
    )
  }

  private[client] def this(
      scramMechanism: ScramMechanism,
      saltedPassword: Array[Byte],
      clientFirstMessage: ClientFirstMessage,
      serverFirstMessage: ServerFirstMessage
  ) = {
    this(
      scramMechanism,
      ScramFunctions.clientKey(scramMechanism, saltedPassword),
      ScramFunctions.serverKey(scramMechanism, saltedPassword),
      clientFirstMessage,
      serverFirstMessage
    )
  }

  private[client] def this(
      scramMechanism: ScramMechanism,
      stringPreparation: StringPreparation,
      password: Array[Char],
      salt: Array[Byte],
      clientFirstMessage: ClientFirstMessage,
      serverFirstMessage: ServerFirstMessage
  ) = {
    this(
      scramMechanism,
      ScramFunctions.saltedPassword(
        scramMechanism,
        stringPreparation,
        password,
        salt,
        serverFirstMessage.getIterationCount()
      ),
      clientFirstMessage,
      serverFirstMessage
    )
  }

  private def generateAndCacheAuthMessage(cbindData: Array[Byte]): Unit = {
    if (null == this.authMessage) {
      this.authMessage = ScramFunctions.authMessage(
        clientFirstMessage,
        serverFirstMessage,
        cbindData
      )
    }
  }

  /** Generates the SCRAM representation of the client-final-message, including
    * the given channel-binding data.
    *
    * @param cbindData
    *   The bytes of the channel-binding data
    * @return
    *   The message
    */
  private[client] def clientFinalMessage(
      cbindData: Array[Byte]
  ): ClientFinalMessage = {
    generateAndCacheAuthMessage(cbindData)

    new ClientFinalMessage(
      clientFirstMessage.getGs2Header(),
      cbindData,
      serverFirstMessage.getNonce(),
      ScramFunctions.clientProof(
        clientKey,
        ScramFunctions.clientSignature(scramMechanism, storedKey, authMessage)
      )
    )
  }

  /** Receive and process the server-final-message. Server SCRAM signatures is
    * verified.
    *
    * @param serverFinalMessage
    *   The received server-final-message
    * @throws ScramParseException
    *   If the message is not a valid server-final-message
    * @throws ScramServerErrorException
    *   If the server-final-message contained an error
    * @throws ScramInvalidServerSignatureException
    *   If the server signature is invalid
    * @throws IllegalArgumentException
    *   If the message is null or empty
    */
  @throws[ScramParseException]
  @throws[ScramServerErrorException]
  @throws[ScramInvalidServerSignatureException]
  private[client] def receiveServerFinalMessage(
      serverFinalMessage: String
  ): ServerFinalMessage = {
    checkNotEmpty(serverFinalMessage, "serverFinalMessage")

    val message = ServerFinalMessage.parseFrom(serverFinalMessage)
    if (message.isError()) {
      throw new ScramServerErrorException(message.getServerError())
    }
    if (
      !ScramFunctions.verifyServerSignature(
        scramMechanism,
        serverKey,
        authMessage,
        message.getVerifier()
      )
    ) {
      throw new ScramInvalidServerSignatureException(
        "Invalid SCRAM server signature"
      )
    }
    message
  }

}
