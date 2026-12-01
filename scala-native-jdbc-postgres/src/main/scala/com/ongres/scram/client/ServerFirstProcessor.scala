/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.client

import java.nio.charset.StandardCharsets.UTF_8
import java.util.Base64

import com.ongres.scram.common.ClientFirstMessage
import com.ongres.scram.common.ScramMechanism
import com.ongres.scram.common.ServerFirstMessage
import com.ongres.scram.common.StringPreparation
import com.ongres.scram.common.exception.ScramParseException
import com.ongres.scram.common.util.Preconditions.checkNotEmpty
import com.ongres.scram.common.util.Preconditions.checkNotNull

/** Process a received server-first-message. Generate by calling
  * {@link ScramClient#receiveServerFirstMessage(String)}.
  */
private[client] final class ServerFirstProcessor @throws[ScramParseException] (
    scramMechanism: ScramMechanism,
    stringPreparation: StringPreparation,
    receivedServerFirstMessage: String,
    nonce: String,
    clientFirstMessage: ClientFirstMessage
) {

  private val serverFirstMessage: ServerFirstMessage =
    ServerFirstMessage.parseFrom(receivedServerFirstMessage, nonce)

  private[client] def getServerFirstMessage(): ServerFirstMessage = {
    serverFirstMessage
  }

  /** Generates a {@code ClientFinalProcessor}, that allows to generate the
    * client-final-message and also receive and parse the server-first-message.
    * It is based on the user's password.
    *
    * @param password
    *   The user's password
    * @return
    *   The handler
    * @throws IllegalArgumentException
    *   If the message is null or empty
    */
  private[client] def clientFinalProcessor(
      password: Array[Char]
  ): ClientFinalProcessor = {
    new ClientFinalProcessor(
      scramMechanism,
      stringPreparation,
      checkNotEmpty(password, "password"),
      Base64.getDecoder().decode(serverFirstMessage.getSalt().getBytes(UTF_8)),
      clientFirstMessage,
      serverFirstMessage
    )
  }

  /** Generates a {@code ClientFinalProcessor}, that allows to generate the
    * client-final-message and also receive and parse the server-first-message.
    * It is based on the clientKey and serverKey, which, if available, provide
    * an optimized path versus providing the original user's password.
    *
    * @param clientKey
    *   The client key, as per the SCRAM algorithm. It can be generated with:
    *   {@link ScramFunctions#clientKey(ScramMechanism, byte[])}
    * @param serverKey
    *   The server key, as per the SCRAM algorithm. It can be generated with:
    *   {@link ScramFunctions#serverKey(ScramMechanism, byte[])}
    * @return
    *   The handler
    * @throws IllegalArgumentException
    *   If the clientKey/serverKey is null
    */
  private[client] def clientFinalProcessor(
      clientKey: Array[Byte],
      serverKey: Array[Byte]
  ): ClientFinalProcessor = {
    new ClientFinalProcessor(
      scramMechanism,
      checkNotNull(clientKey, "clientKey"),
      checkNotNull(serverKey, "serverKey"),
      clientFirstMessage,
      serverFirstMessage
    )
  }

  /** Generates a {@code ClientFinalProcessor}, that allows to generate the
    * client-final-message and also receive and parse the server-first-message.
    * It is based on the saltedPassword, which, if available, provide an
    * optimized path versus providing the original user's password.
    *
    * @param saltedPassword
    *   The salted password, as per the SCRAM algorithm. It can be generated
    *   with:
    *   {@link ScramFunctions#saltedPassword(ScramMechanism, StringPreparation, char[], byte[], int)}
    * @return
    *   The handler
    * @throws IllegalArgumentException
    *   If the saltedPassword is null
    */
  private[client] def clientFinalProcessor(
      saltedPassword: Array[Byte]
  ): ClientFinalProcessor = {
    new ClientFinalProcessor(
      scramMechanism,
      checkNotNull(saltedPassword, "saltedPassword"),
      clientFirstMessage,
      serverFirstMessage
    )
  }

}
