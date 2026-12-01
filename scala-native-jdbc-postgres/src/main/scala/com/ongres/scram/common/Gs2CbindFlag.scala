/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

/** Possible values of a GS2 Cbind Flag (channel binding; part of GS2 header).
  * These values are sent by the client, and so are interpreted from this
  * perspective.
  *
  * @see
  *   <a href="https://tools.ietf.org/html/rfc5802#section-7">[RFC5802] Formal
  *   Syntax</a>
  */
enum Gs2CbindFlag(private val flag: Char)
    extends java.lang.Enum[Gs2CbindFlag]
    with CharSupplier {

  /** Client doesn't support channel binding.
    */
  case CLIENT_NOT extends Gs2CbindFlag('n')

  /** Client does support channel binding but thinks the server does not.
    */
  case CLIENT_YES_SERVER_NOT extends Gs2CbindFlag('y')

  /** Client requires channel binding. The selected channel binding follows
    * "p=".
    */
  case CHANNEL_BINDING_REQUIRED extends Gs2CbindFlag('p')

  override def getChar(): Char = {
    flag
  }

}

object Gs2CbindFlag {

  private[common] def byChar(c: Char): Gs2CbindFlag = {
    c match {
      case 'n' => CLIENT_NOT
      case 'y' => CLIENT_YES_SERVER_NOT
      case 'p' => CHANNEL_BINDING_REQUIRED
      case _   =>
        throw new IllegalArgumentException(
          "Invalid Gs2CbindFlag character '" + c + "'"
        )
    }
  }

}
