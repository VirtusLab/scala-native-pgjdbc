/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.PGProperty
import org.postgresql.util.{GT, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness

import java.util.Properties

enum ChannelBinding {

  /** Prevents the use of channel binding. */
  case DISABLE

  /** Means that the client will choose channel binding if available. */
  case PREFER

  /** Means that the connection must employ channel binding. */
  case REQUIRE
}

private[v3] object ChannelBinding {
  @throws[PSQLException]
  def of(info: Properties): ChannelBinding = {
    val option =
      Nullness.castNonNull(PGProperty.CHANNEL_BINDING.getOrDefault(info))
    option match {
      case "disable" => DISABLE
      case "prefer"  => PREFER
      case "require" => REQUIRE
      case _         =>
        throw new PSQLException(
          GT.tr("Invalid channelBinding value: {0}", option),
          PSQLState.CONNECTION_UNABLE_TO_CONNECT
        )
    }
  }
}
