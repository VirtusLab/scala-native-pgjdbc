/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

import com.ongres.scram.common.util.Preconditions
import com.ongres.scram.common.util.Preconditions.castNonNull
import com.ongres.scram.common.util.Preconditions.checkNotEmpty
import com.ongres.scram.common.util.Preconditions.checkNotNull

/** GS2 header for SCRAM.
  *
  * <table> <caption>Formal Syntax:</caption> <tr> <td>gs2-cbind-flag</td>
  * <td>("p=" cb-name) / "n" / "y"<br> ;; "n" -> client doesn't support channel
  * binding.<br> ;; "y" -> client does support channel binding<br> ;; but thinks
  * the server does not.<br> ;; "p" -> client requires channel binding.<br> ;;
  * The selected channel binding follows "p=".</td> <tr> <td>gs2-header</td>
  * <td>gs2-cbind-flag "," [ authzid ] ","<br> ;; GS2 header for SCRAM<br> ;;
  * (the actual GS2 header includes an optional<br> ;; flag to indicate that the
  * GSS mechanism is not<br> ;; "standard", but since SCRAM is "standard",
  * we<br> ;; don't include that flag).</td> </tr> <tr> <td>authzid</td>
  * <td>"a=" saslname</td> </tr> </table>
  *
  * @see
  *   <a href="https://tools.ietf.org/html/rfc5802#section-7">[RFC5802] Formal
  *   Syntax</a>
  *
  * @constructor
  *   Construct and validates a Gs2Header. Only provide the channel binding name
  *   if the channel binding flag is set to required.
  * @param cbindFlag
  *   The channel binding flag
  * @param cbName
  *   The channel-binding name. Should be not null if channel binding is
  *   required
  * @param authzid0
  *   The optional SASL authorization identity
  * @throws IllegalArgumentException
  *   If the channel binding flag and argument are invalid
  */
final class Gs2Header(cbindFlag: Gs2CbindFlag, cbName: String, authzid0: String)
    extends StringWritable {

  Gs2Header.checkChannelBinding(cbindFlag, cbName)

  private val gs2CbindFlag: Gs2AttributeValue =
    new Gs2AttributeValue(Gs2Attributes.byGs2CbindFlag(cbindFlag), cbName)
  private val authzid: Gs2AttributeValue =
    if (authzid0 == null) {
      null
    } else {
      new Gs2AttributeValue(
        Gs2Attributes.AUTHZID,
        ScramStringFormatting.toSaslName(authzid0)
      )
    }

  /** Construct and validates a Gs2Header with no authzid. Only provide the
    * channel binding name if the channel binding flag is set to required.
    *
    * @param cbindFlag
    *   The channel binding flag
    * @param cbName
    *   The channel-binding name. Should be not null iif channel binding is
    *   required
    * @throws IllegalArgumentException
    *   If the channel binding flag and argument are invalid
    */
  def this(cbindFlag: Gs2CbindFlag, cbName: String) = {
    this(cbindFlag, cbName, null)
  }

  /** Construct and validates a Gs2Header with no authzid nor channel binding.
    *
    * @param cbindFlag
    *   The channel binding flag
    * @throws IllegalArgumentException
    *   If the channel binding is supported (no cbname can be provided here)
    */
  def this(cbindFlag: Gs2CbindFlag) = {
    this(cbindFlag, null, null)
  }

  /** Return the channel binding flag.
    *
    * @return
    *   the {@code gs2-cbind-flag}
    */
  def getChannelBindingFlag(): Gs2CbindFlag = {
    Gs2CbindFlag.byChar(gs2CbindFlag.getChar())
  }

  /** Return the channel binding type.
    *
    * @return
    *   the {@code cb-name}
    */
  def getChannelBindingName(): String = {
    gs2CbindFlag.getValue()
  }

  /** Return the authzid.
    *
    * @return
    *   the {@code "a=" saslname}
    */
  def getAuthzid(): String = {
    if (authzid != null) castNonNull(authzid).getValue() else null
  }

  override private[common] def writeTo(
      sb: java.lang.StringBuilder
  ): java.lang.StringBuilder = {
    StringWritableCsv.writeTo(sb, gs2CbindFlag, authzid)
  }

}

object Gs2Header {

  /** Read a Gs2Header from a String. String may contain trailing fields that
    * will be ignored.
    *
    * @param message
    *   The String containing the Gs2Header
    * @return
    *   The parsed Gs2Header object
    * @throws IllegalArgumentException
    *   If the format/values of the String do not conform to a Gs2Header
    */
  def parseFrom(message: String): Gs2Header = {
    checkNotNull(message, "Null message")

    val gs2HeaderSplit: Array[String] = StringWritableCsv.parseFrom(message, 2)
    if (gs2HeaderSplit.length == 0) {
      throw new IllegalArgumentException(
        "Invalid number of fields for the GS2 Header"
      )
    }

    val gs2cbind = Gs2AttributeValue.parse(castNonNull(gs2HeaderSplit(0)))
    val authzId =
      if (Preconditions.isNullOrEmpty(gs2HeaderSplit(1))) {
        null
      } else {
        castNonNull(Gs2AttributeValue.parse(gs2HeaderSplit(1))).getValue()
      }

    new Gs2Header(
      Gs2CbindFlag.byChar(gs2cbind.getChar()),
      gs2cbind.getValue(),
      authzId
    )
  }

  private def checkChannelBinding(
      cbindFlag: Gs2CbindFlag,
      cbName: String
  ): Unit = {
    checkNotNull(cbindFlag, "cbindFlag")
    if (
      (cbindFlag == Gs2CbindFlag.CHANNEL_BINDING_REQUIRED) ^ (cbName != null)
    ) {
      throw new IllegalArgumentException(
        "Specify required channel binding flag and type together, or none"
      )
    }
    if (cbindFlag == Gs2CbindFlag.CHANNEL_BINDING_REQUIRED) {
      validateChannelBindingType(castNonNull(cbName))
    }
  }

  /** Checks that the channel binding name is valid.
    *
    * {{{
    * cb-name = 1*(ALPHA / DIGIT / "." / "-")
    *           ;; See RFC 5056, Section 7.
    * }}}
    *
    * @see
    *   <a
    *   href="https://www.iana.org/assignments/channel-binding-types/channel-binding-types.xhtml">IANA
    *   Channel-Binding Types</a>
    * @param cbname
    *   Channel Binding Name
    * @throws IllegalArgumentException
    *   If the name is not a valid channel binding type.
    */
  private def validateChannelBindingType(cbname: String): Unit = {
    checkNotEmpty(cbname, "cbname")
    cbname match {
      // IANA Registered Types
      case "tls-server-end-point" | "tls-unique" | "tls-exporter" =>
      case _                                                      =>
        // https://datatracker.ietf.org/doc/html/rfc5056#section-7
        var i = 0
        while (i < cbname.length()) {
          val ch = cbname.charAt(i)
          if (
            !(ch >= 'A' && ch <= 'Z') && !(ch >= 'a' && ch <= 'z')
            && !(ch >= '0' && ch <= '9') && !(ch >= '-' && ch <= '.')
          ) {
            throw new IllegalArgumentException(
              "Invalid Channel Binding Type name '" + cbname + "'"
            )
          }
          i += 1
        }
    }
  }

}
