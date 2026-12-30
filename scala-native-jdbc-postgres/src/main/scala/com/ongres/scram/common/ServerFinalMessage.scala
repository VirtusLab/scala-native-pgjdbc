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
import com.ongres.scram.common.exception.ServerErrorValue
import com.ongres.scram.common.util.Preconditions.castNonNull
import com.ongres.scram.common.util.Preconditions.checkNotEmpty
import com.ongres.scram.common.util.Preconditions.checkNotNull

/** Constructs and parses {@code server-final-messages}.
  *
  * <table class="formal-syntax"> <caption>Formal Syntax:</caption> <tr>
  * <td>server-error</td> <td>"e=" server-error-value</td> </tr> <tr>
  * <td>server-error-value</td> <td>"invalid-encoding" /<br>
  * "extensions-not-supported" / ; unrecognized 'm' value<br> "invalid-proof"
  * /<br> "channel-bindings-dont-match" /<br>
  * "server-does-support-channel-binding" /<br> &nbsp;&nbsp;&nbsp;&nbsp;; server
  * does not support channel binding<br> "channel-binding-not-supported" /<br>
  * "unsupported-channel-binding-type" /<br> "unknown-user" /<br>
  * "invalid-username-encoding" /<br> &nbsp;&nbsp;&nbsp;&nbsp;; invalid username
  * encoding (invalid UTF-8 or<br> &nbsp;&nbsp;&nbsp;&nbsp;; SASLprep
  * failed)<br> "no-resources" /<br> "other-error"<br><br> ; Unrecognized errors
  * should be treated as "other-error".<br> ; In order to prevent information
  * disclosure, the server<br> ; may substitute the real reason with
  * "other-error".</td> </tr> <tr> <td>verifier</td> <td>"v=" base64<br> ;;
  * base-64 encoded ServerSignature.</td> </tr> <tr>
  * <td>server-final-message</td> <td>(server-error / verifier)<br> [","
  * extensions]</td> </tr> </table>
  *
  * @implNote
  *   {@code extensions} are not supported.
  * @see
  *   <a href="https://tools.ietf.org/html/rfc5802#section-7">[RFC5802] Section
  *   7</a>
  */
final class ServerFinalMessage private (
    private val verifier: Array[Byte],
    private val serverError: String
) extends AbstractScramMessage {

  /** Constructs a server-final-message with no errors, and the provided server
    * verifier.
    *
    * @param verifier
    *   The bytes of the computed signature
    * @throws IllegalArgumentException
    *   If the verifier is null
    */
  def this(verifier: Array[Byte]) = {
    this(checkNotNull(verifier, "verifier"), null: String)
  }

  /** Constructs a server-final-message which represents a SCRAM error.
    *
    * @param serverError
    *   The error message
    * @throws IllegalArgumentException
    *   If the error is null
    */
  def this(serverError: String) = {
    this(
      null: Array[Byte],
      ServerFinalMessage.validateServerErrorType(serverError)
    )
  }

  /** Whether this server-final-message contains an error.
    *
    * @return
    *   True if it contains an error, false if it contains a verifier
    */
  def isError(): Boolean = {
    null != serverError
  }

  /** Get the verifier value from the "v=" server-final-message.
    *
    * @return
    *   the {@code verifier}
    */
  def getVerifier(): Array[Byte] = {
    if (verifier != null) checkNotNull(verifier, "verifier").clone() else null
  }

  /** Get the server-error-value from the "e=" server-final-message.
    *
    * @return
    *   the {@code server-error-value}
    */
  def getServerError(): String = {
    serverError
  }

  override private[common] def writeTo(
      sb: java.lang.StringBuilder
  ): java.lang.StringBuilder = {
    StringWritableCsv.writeTo(
      sb,
      if (isError()) {
        new ScramAttributeValue(ScramAttributes.ERROR, castNonNull(serverError))
      } else {
        new ScramAttributeValue(
          ScramAttributes.SERVER_SIGNATURE,
          ScramStringFormatting.base64Encode(castNonNull(verifier))
        )
      }
    )
  }

}

object ServerFinalMessage {

  /** Parses a server-final-message from a String.
    *
    * @param serverFinalMessage
    *   The message
    * @return
    *   A constructed server-final-message instance
    * @throws ScramParseException
    *   If the argument is not a valid server-final-message
    * @throws IllegalArgumentException
    *   If the message is null or empty
    */
  @throws[ScramParseException]
  def parseFrom(serverFinalMessage: String): ServerFinalMessage = {
    checkNotEmpty(serverFinalMessage, "serverFinalMessage")

    val attributeValues: Array[String] =
      StringWritableCsv.parseFrom(serverFinalMessage, 1, 0)
    if (attributeValues.length != 1) {
      throw new ScramParseException("Invalid server-final-message")
    }

    val attributeValue = ScramAttributeValue.parse(attributeValues(0))
    if (
      ScramAttributes.SERVER_SIGNATURE.getChar() == attributeValue.getChar()
    ) {
      val verifier =
        ScramStringFormatting.base64Decode(attributeValue.getValue())
      new ServerFinalMessage(verifier)
    } else if (ScramAttributes.ERROR.getChar() == attributeValue.getChar()) {
      new ServerFinalMessage(attributeValue.getValue())
    } else {
      throw new ScramParseException(
        "Invalid server-final-message: it must contain either a verifier or an error attribute"
      )
    }
  }

  private def validateServerErrorType(serverError: String): String = {
    checkNotNull(serverError, "serverError")
    if (ServerErrorValue.getErrorMessage(serverError) == null) {
      throw new IllegalArgumentException(
        "Invalid server-error-value '" + serverError + "'"
      )
    }
    serverError
  }

}
