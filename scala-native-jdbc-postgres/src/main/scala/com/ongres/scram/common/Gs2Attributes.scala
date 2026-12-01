/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

/** Possible values of a GS2 Attribute.
  *
  * @see
  *   <a href="https://tools.ietf.org/html/rfc5802#section-7">[RFC5802] Formal
  *   Syntax</a>
  */
private[common] enum Gs2Attributes(
    private val flag: Char,
    private val requiredValue: Boolean
) extends java.lang.Enum[Gs2Attributes]
    with CharSupplier {

  /** Channel binding attribute. Client doesn't support channel binding.
    */
  case CLIENT_NOT
      extends Gs2Attributes(Gs2CbindFlag.CLIENT_NOT.getChar(), false)

  /** Channel binding attribute. Client does support channel binding but thinks
    * the server does not.
    */
  case CLIENT_YES_SERVER_NOT
      extends Gs2Attributes(Gs2CbindFlag.CLIENT_YES_SERVER_NOT.getChar(), false)

  /** Channel binding attribute. Client requires channel binding. The selected
    * channel binding follows "p=".
    */
  case CHANNEL_BINDING_REQUIRED
      extends Gs2Attributes(
        Gs2CbindFlag.CHANNEL_BINDING_REQUIRED.getChar(),
        true
      )

  /** SCRAM attribute. This attribute specifies an authorization identity.
    */
  case AUTHZID extends Gs2Attributes(ScramAttributes.AUTHZID.getChar(), true)

  override def getChar(): Char = {
    flag
  }

  private[common] def isRequiredValue(): Boolean = {
    requiredValue
  }

}

private[common] object Gs2Attributes {

  def byChar(c: Char): Gs2Attributes = {
    c match {
      case 'n' => CLIENT_NOT
      case 'y' => CLIENT_YES_SERVER_NOT
      case 'p' => CHANNEL_BINDING_REQUIRED
      case 'a' => AUTHZID
      case _   =>
        throw new IllegalArgumentException(
          "Invalid GS2Attribute character '" + c + "'"
        )
    }
  }

  def byGs2CbindFlag(cbindFlag: Gs2CbindFlag): Gs2Attributes = {
    byChar(cbindFlag.getChar())
  }

}
