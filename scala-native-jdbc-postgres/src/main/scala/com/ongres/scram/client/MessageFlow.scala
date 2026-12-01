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
import com.ongres.scram.common.ServerFinalMessage
import com.ongres.scram.common.ServerFirstMessage
import com.ongres.scram.common.exception.ScramException

private[client] trait MessageFlow {

  def clientFirstMessage(): ClientFirstMessage

  @throws[ScramException]
  def serverFirstMessage(serverFirstMessage: String): ServerFirstMessage

  def clientFinalMessage(): ClientFinalMessage

  @throws[ScramException]
  def serverFinalMessage(serverFinalMessage: String): ServerFinalMessage

}

private[client] object MessageFlow {

  enum Stage extends java.lang.Enum[Stage] {
    case NONE
    case CLIENT_FIRST
    case SERVER_FIRST
    case CLIENT_FINAL
    case SERVER_FINAL
  }

}
