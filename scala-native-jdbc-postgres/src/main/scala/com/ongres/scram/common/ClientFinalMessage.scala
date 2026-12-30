/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

import java.nio.charset.StandardCharsets

import com.ongres.scram.common.util.Preconditions.checkNotEmpty
import com.ongres.scram.common.util.Preconditions.checkNotNull

/** Constructs and parses client-final-messages.
  *
  * <table> <caption>Formal Syntax:</caption> <tr> <td>cbind-input</td>
  * <td>gs2-header [ cbind-data ]<br> ;; cbind-data MUST be present for<br> ;;
  * gs2-cbind-flag of "p" and MUST be absent<br> ;; for "y" or "n".</td> <tr>
  * <td>channel-binding</td> <td>"c=" base64<br> ;; base64 encoding of
  * cbind-input.</td> </tr> <tr> <td>client-final-message-without-proof</td>
  * <td>channel-binding "," nonce ["," extensions]</td> </tr> <tr>
  * <td>client-final-message</td> <td>client-final-message-without-proof ","
  * proof</td> </tr> </table>
  *
  * @implNote
  *   {@code extensions} are not supported.
  * @see
  *   <a href="https://tools.ietf.org/html/rfc5802#section-7">[RFC5802] Section
  *   7</a>
  *
  * @constructor
  *   Constructus a client-final-message with the provided gs2Header (the same
  *   one used in the client-first-message), optionally the channel binding
  *   data, and the nonce. This method is intended to be used by SCRAM clients,
  *   and not to be constructed directly.
  * @param gs2Header
  *   The GSS-API header
  * @param cbindData
  *   If using channel binding, the channel binding data
  * @param nonce0
  *   The nonce
  * @param proof0
  *   The bytes representing the computed client proof
  */
final class ClientFinalMessage(
    gs2Header: Gs2Header,
    cbindData: Array[Byte],
    nonce0: String,
    proof0: Array[Byte]
) extends AbstractScramMessage {

  /** channel-binding = "c=" base64 encoding of cbind-input.
    */
  private val cbindInput: String =
    ClientFinalMessage.generateCBindInput(gs2Header, cbindData)

  /** nonce = "r=" c-nonce [s-nonce]. Second part provided by server.
    */
  private val nonce: String = checkNotEmpty(nonce0, "nonce")

  /** proof = "p=" base64.
    */
  private val proof: Array[Byte] = checkNotNull(proof0, "proof").clone()

  /** Return the channel-binding "c=" base64 encoding of cbind-input.
    *
    * @return
    *   the {@code channel-binding}
    */
  def getCbindInput(): String = {
    cbindInput
  }

  /** Return the nonce.
    *
    * @return
    *   the {@code nonce}
    */
  def getNonce(): String = {
    nonce
  }

  /** Return the proof.
    *
    * @return
    *   the {@code proof}
    */
  def getProof(): Array[Byte] = {
    proof.clone()
  }

  private def writeToWithoutProof(
      sb: java.lang.StringBuilder
  ): java.lang.StringBuilder = {
    StringWritableCsv.writeTo(
      sb,
      new ScramAttributeValue(ScramAttributes.CHANNEL_BINDING, cbindInput),
      new ScramAttributeValue(ScramAttributes.NONCE, nonce)
    )
  }

  override private[common] def writeTo(
      sb: java.lang.StringBuilder
  ): java.lang.StringBuilder = {
    writeToWithoutProof(sb)

    StringWritableCsv.writeTo(
      sb,
      null, // This marks the position of writeToWithoutProof, required for the ","
      new ScramAttributeValue(
        ScramAttributes.CLIENT_PROOF,
        ScramStringFormatting.base64Encode(proof)
      )
    )
  }

}

object ClientFinalMessage {

  private def checkChannelBinding(
      gs2Header: Gs2Header,
      cbindData: Array[Byte]
  ): Unit = {
    val channelBindingFlag = gs2Header.getChannelBindingFlag()
    if (
      channelBindingFlag == Gs2CbindFlag.CHANNEL_BINDING_REQUIRED && null == cbindData
    ) {
      throw new IllegalArgumentException("Channel binding data is required")
    }
    if (
      channelBindingFlag != Gs2CbindFlag.CHANNEL_BINDING_REQUIRED && null != cbindData
    ) {
      throw new IllegalArgumentException(
        "Channel binding data should not be present"
      )
    }
  }

  private def generateCBindInput(
      gs2Header: Gs2Header,
      cbindData: Array[Byte]
  ): String = {
    checkNotNull(gs2Header, "gs2Header")
    checkChannelBinding(gs2Header, cbindData)

    var cbindInput: Array[Byte] = gs2Header
      .writeTo(new java.lang.StringBuilder(32))
      .append(',')
      .toString()
      .getBytes(StandardCharsets.UTF_8)

    if (null != cbindData && cbindData.length != 0) {
      val cbindInputNew = new Array[Byte](cbindInput.length + cbindData.length)
      System.arraycopy(cbindInput, 0, cbindInputNew, 0, cbindInput.length)
      System.arraycopy(
        cbindData,
        0,
        cbindInputNew,
        cbindInput.length,
        cbindData.length
      )
      cbindInput = cbindInputNew
    }

    ScramStringFormatting.base64Encode(cbindInput)
  }

  private[common] def withoutProof(
      sb: java.lang.StringBuilder,
      gs2Header: Gs2Header,
      cbindData: Array[Byte],
      nonce: String
  ): java.lang.StringBuilder = {
    StringWritableCsv.writeTo(
      sb,
      new ScramAttributeValue(
        ScramAttributes.CHANNEL_BINDING,
        generateCBindInput(gs2Header, cbindData)
      ),
      new ScramAttributeValue(ScramAttributes.NONCE, nonce)
    )
  }

}
