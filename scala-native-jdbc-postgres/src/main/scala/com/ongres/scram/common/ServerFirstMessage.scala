/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

import com.ongres.scram.common.exception.ScramParseException
import com.ongres.scram.common.util.Preconditions.castNonNull
import com.ongres.scram.common.util.Preconditions.checkNotEmpty
import com.ongres.scram.common.util.Preconditions.checkNotNull
import com.ongres.scram.common.util.Preconditions.gt0

/** Constructs and parses {@code server-first-messages}.
  *
  * <table> <caption>Formal Syntax:</caption> <tr> <td>nonce</td> <td>"r="
  * c-nonce [s-nonce]<br> ;; Second part provided by server.</td> </tr> <tr>
  * <td>salt</td> <td>"s=" base64</td> </tr> <tr> <td>server-first-message</td>
  * <td>[reserved-mext ","] nonce "," salt ",<br> "iteration-count [","
  * extensions]</td> </tr> </table>
  *
  * @implNote
  *   {@code extensions} are not supported.
  * @see
  *   <a href="https://tools.ietf.org/html/rfc5802#section-7">[RFC5802] Section
  *   7</a>
  *
  * @constructor
  *   Constructs a server-first-message from a client-first-message and the
  *   additional required data.
  *
  * <table> <caption>Formal Syntax:</caption> <tr> <td>server-error</td>
  * <td>"e=" server-error-value</td> </tr> <tr> <td>verifier</td> <td>"v="
  * base64<br> ;; base-64 encoded ServerSignature.</td> </tr> <tr>
  * <td>server-final-message</td> <td>(server-error / verifier)<br> [","
  * extensions]</td> </tr> </table>
  *
  * @param clientNonce0
  *   The c-nonce used in client-first-message
  * @param serverNonce0
  *   The s-nonce returned by the server
  * @param salt0
  *   The salt
  * @param iterationCount0
  *   The iteration count (must be positive)
  * @throws IllegalArgumentException
  *   If clientFirstMessage, serverNonce or salt are null or empty, or iteration
  *   &lt; 1
  */
final class ServerFirstMessage(
    clientNonce0: String,
    serverNonce0: String,
    salt0: String,
    iterationCount0: Int
) extends AbstractScramMessage {

  private val clientNonce: String = checkNotEmpty(clientNonce0, "clientNonce")
  private val serverNonce: String = checkNotEmpty(serverNonce0, "serverNonce")
  private val salt: String = checkNotNull(salt0, "salt")
  private val iterationCount: Int = gt0(iterationCount0, "iterationCount")

  /** The client nonce.
    *
    * @return
    *   The client nonce
    */
  def getClientNonce(): String = {
    clientNonce
  }

  /** The server nonce.
    *
    * @return
    *   The server nonce
    */
  def getServerNonce(): String = {
    serverNonce
  }

  /** The concatenation of the client nonce and the server nonce:
    * {@code c-nonce [s-nonce]}.
    *
    * @return
    *   The nonce
    */
  def getNonce(): String = {
    clientNonce + serverNonce
  }

  /** The salt in base64.
    *
    * @return
    *   The salt in base64.
    */
  def getSalt(): String = {
    salt
  }

  /** The number of iterations.
    *
    * @return
    *   The number of iterations.
    */
  def getIterationCount(): Int = {
    iterationCount
  }

  override private[common] def writeTo(
      sb: java.lang.StringBuilder
  ): java.lang.StringBuilder = {
    StringWritableCsv.writeTo(
      sb,
      new ScramAttributeValue(ScramAttributes.NONCE, getNonce()),
      new ScramAttributeValue(ScramAttributes.SALT, salt),
      new ScramAttributeValue(
        ScramAttributes.ITERATION,
        Integer.toString(iterationCount)
      )
    )
  }

}

object ServerFirstMessage {

  /** Parses a server-first-message from a String.
    *
    * @param serverFirstMessage
    *   The string representing the server-first-message
    * @param clientNonce
    *   The clientNonce that is present in the client-first-message
    * @return
    *   The parsed instance
    * @throws ScramParseException
    *   If the argument is not a valid server-first-message
    * @throws IllegalArgumentException
    *   If either argument is empty or serverFirstMessage is not a valid message
    */
  @throws[ScramParseException]
  def parseFrom(
      serverFirstMessage: String,
      clientNonce: String
  ): ServerFirstMessage = {
    checkNotEmpty(serverFirstMessage, "serverFirstMessage")
    checkNotEmpty(clientNonce, "clientNonce")

    val attributeValues = StringWritableCsv.parseFrom(serverFirstMessage, 3, 0)
    if (attributeValues.length != 3) {
      throw new ScramParseException("Invalid server-first-message")
    }

    val nonce = ScramAttributeValue.parse(castNonNull(attributeValues(0)))
    if (ScramAttributes.NONCE.getChar() != nonce.getChar()) {
      throw new ScramParseException(
        "nonce must be the 1st element of the server-first-message"
      )
    }
    if (!nonce.getValue().startsWith(clientNonce)) {
      throw new ScramParseException(
        "parsed nonce does not start with client nonce"
      )
    }

    val salt = ScramAttributeValue.parse(castNonNull(attributeValues(1)))
    if (ScramAttributes.SALT.getChar() != salt.getChar()) {
      throw new ScramParseException(
        "salt must be the 2nd element of the server-first-message"
      )
    }

    val iteration = ScramAttributeValue.parse(castNonNull(attributeValues(2)))
    if (ScramAttributes.ITERATION.getChar() != iteration.getChar()) {
      throw new ScramParseException(
        "iteration must be the 3rd element of the server-first-message"
      )
    }

    val iterationInt =
      try {
        Integer.parseInt(iteration.getValue())
      } catch {
        case ex: NumberFormatException =>
          throw new ScramParseException("invalid iteration", ex)
      }

    new ServerFirstMessage(
      clientNonce,
      nonce.getValue().substring(clientNonce.length()),
      salt.getValue(),
      iterationInt
    )
  }

}
