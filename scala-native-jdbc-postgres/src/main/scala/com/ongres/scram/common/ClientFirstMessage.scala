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
import com.ongres.scram.common.util.Preconditions.checkNotEmpty
import com.ongres.scram.common.util.Preconditions.checkNotNull

/** Constructs and parses client-first-messages. Message contains a
  * {@code gs2-header}, a username and a nonce.
  *
  * <table> <caption>Formal Syntax:</caption> <tr>
  * <td>client-first-message-bare</td> <td>[reserved-mext ","] username ","
  * nonce ["," extensions]</td> </tr> <tr> <td>client-first-message</td>
  * <td>gs2-header client-first-message-bare</td> </tr> </table>
  *
  * @implNote
  *   {@code extensions} are not supported.
  * @see
  *   <a href="https://tools.ietf.org/html/rfc5802#section-7">[RFC5802] Section
  *   7</a>
  *
  * @constructor
  *   Constructs a client-first-message for the given user, nonce and gs2Header.
  *   This constructor is intended to be instantiated by a scram client, and not
  *   directly. The client should be providing the header, and nonce (and
  *   probably the user too).
  * @param gs2Header0
  *   The GSS-API header
  * @param username0
  *   The SCRAM username
  * @param clientNonce0
  *   The nonce for this session
  * @throws IllegalArgumentException
  *   If any of the arguments is null or empty
  */
final class ClientFirstMessage(
    gs2Header0: Gs2Header,
    username0: String,
    clientNonce0: String
) extends AbstractScramMessage {

  /** gs2-header = gs2-cbind-flag "," [ authzid ] ",".
    */
  private val gs2Header: Gs2Header = checkNotNull(gs2Header0, "gs2Header")

  /** username = "n=" saslname.
    */
  private val username: String =
    ScramStringFormatting.toSaslName(checkNotEmpty(username0, "username"))

  /** nonce= "r=" c-nonce [s-nonce].
    */
  private val clientNonce: String = checkNotEmpty(clientNonce0, "clientNonce")

  /** Constructs a client-first-message for the given parameters. Under normal
    * operation, this constructor is intended to be instantiated by a scram
    * client, and not directly. However, this constructor is more user- or
    * test-friendly, as the arguments are easier to provide without building
    * other indirect object parameters.
    *
    * @param gs2CbindFlag
    *   The channel-binding flag
    * @param authzid
    *   The optional authzid
    * @param cbindName
    *   The optional channel binding name
    * @param username
    *   The SCRAM user
    * @param clientNonce
    *   The nonce for this session
    * @throws IllegalArgumentException
    *   If the flag, user or nonce are null or empty
    */
  def this(
      gs2CbindFlag: Gs2CbindFlag,
      cbindName: String,
      authzid: String,
      username: String,
      clientNonce: String
  ) = {
    this(new Gs2Header(gs2CbindFlag, cbindName, authzid), username, clientNonce)
  }

  /** Constructs a client-first-message for the given parameters, with no
    * channel binding nor authzid. Under normal operation, this constructor is
    * intended to be instantiated by a scram client, and not directly. However,
    * this constructor is more user- or test-friendly, as the arguments are
    * easier to provide without building other indirect object parameters.
    *
    * @param username
    *   The SCRAM user
    * @param clientNonce
    *   The nonce for this session
    * @throws IllegalArgumentException
    *   If the user or nonce are null or empty
    */
  def this(username: String, clientNonce: String) = {
    this(new Gs2Header(Gs2CbindFlag.CLIENT_NOT), username, clientNonce)
  }

  /** Check to probe if gs2-cbind-flag is set to "p=".
    *
    * @return
    *   true if the message requires channel binding
    */
  def isChannelBindingRequired(): Boolean = {
    gs2Header.getChannelBindingFlag() == Gs2CbindFlag.CHANNEL_BINDING_REQUIRED
  }

  /** Return the Gs2Header.
    *
    * @return
    *   the {@code gs2-header}
    */
  def getGs2Header(): Gs2Header = {
    gs2Header
  }

  /** Return the username.
    *
    * @return
    *   the {@code "n=" saslname}
    */
  def getUsername(): String = {
    username
  }

  /** Return the client nonce.
    *
    * @return
    *   the {@code c-nonce}
    */
  def getClientNonce(): String = {
    clientNonce
  }

  /** Limited version of the StringWritableCsv method, that doesn't write the
    * GS2 header. This method is useful to construct the auth message used as
    * part of the SCRAM algorithm.
    *
    * @param sb
    *   A StringBuffer where to write the data to.
    * @return
    *   The same StringBuffer
    */
  private[common] def clientFirstMessageBare(
      sb: java.lang.StringBuilder
  ): java.lang.StringBuilder = {
    StringWritableCsv.writeTo(
      sb,
      new ScramAttributeValue(ScramAttributes.USERNAME, username),
      new ScramAttributeValue(ScramAttributes.NONCE, clientNonce)
    )
  }

  override private[common] def writeTo(
      sb: java.lang.StringBuilder
  ): java.lang.StringBuilder = {
    StringWritableCsv.writeTo(
      sb,
      gs2Header,
      null // This marks the position of the rest of the elements, required for the ","
    )

    clientFirstMessageBare(sb)
  }

}

object ClientFirstMessage {

  /** Construct a {@link ClientFirstMessage} instance from a message (String).
    *
    * @param clientFirstMessage
    *   The String representing the client-first-message
    * @return
    *   The instance
    * @throws ScramParseException
    *   If the message is not a valid client-first-message
    * @throws IllegalArgumentException
    *   If the message is null or empty
    */
  @throws[ScramParseException]
  def parseFrom(clientFirstMessage: String): ClientFirstMessage = {
    checkNotEmpty(clientFirstMessage, "clientFirstMessage")

    val userNonceString: Array[String] =
      try {
        StringWritableCsv.parseFrom(clientFirstMessage, 2, 2)
      } catch {
        case e: IllegalArgumentException =>
          throw new ScramParseException(
            "Illegal series of attributes in client-first-message",
            e
          )
      }

    val user = ScramAttributeValue.parse(userNonceString(0))
    if (ScramAttributes.USERNAME.getChar() != user.getChar()) {
      throw new ScramParseException(
        "user must be the 3rd element of the client-first-message"
      )
    }

    val nonce = ScramAttributeValue.parse(userNonceString(1))
    if (ScramAttributes.NONCE.getChar() != nonce.getChar()) {
      throw new ScramParseException(
        "nonce must be the 4th element of the client-first-message"
      )
    }

    val gs2Header =
      Gs2Header.parseFrom(clientFirstMessage) // Takes first two fields
    new ClientFirstMessage(gs2Header, user.getValue(), nonce.getValue())
  }

}
