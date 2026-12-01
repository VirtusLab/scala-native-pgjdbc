/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common.exception

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentMap

/** This attribute specifies an error that occurred during authentication
  * exchange. It is sent by the server in its final message and can help
  * diagnose the reason for the authentication exchange failure.
  */
object ServerErrorValue {

  private val ERROR_MESSAGE: ConcurrentMap[String, String] =
    initServerErrorValue()

  private def initServerErrorValue(): ConcurrentMap[String, String] = {
    val map: ConcurrentMap[String, String] =
      new ConcurrentHashMap[String, String]()
    map.put("invalid-encoding", "The message format or encoding is incorrect")
    map.put(
      "extensions-not-supported",
      "Requested extensions are not recognized by the server"
    )
    map.put("invalid-proof", "The client-provided proof is invalid")
    map.put(
      "channel-bindings-dont-match",
      "Channel bindings sent by the client don't match those expected by the server."
    )
    map.put(
      "server-does-support-channel-binding",
      "Server doesn't support channel binding at all."
    )
    map.put(
      "channel-binding-not-supported",
      "Channel binding is not supported for this user"
    )
    map.put(
      "unsupported-channel-binding-type",
      "The requested channel binding type is not supported."
    )
    map.put("unknown-user", "The specified username is not recognized")
    map.put(
      "invalid-username-encoding",
      "The username encoding is invalid (either invalid UTF-8 or SASLprep failure)"
    )
    map.put("no-resources", "The server lacks resources to process the request")
    map.put(
      "other-error",
      "A generic error occurred that doesn't fit into other categories"
    )
    map
  }

  /** This get the error message used in a {@link ScramServerErrorException}.
    *
    * @param errorValue
    *   the {@code server-error-value} send by the server
    * @return
    *   String with a user friendly message about the error
    */
  def getErrorMessage(errorValue: String): String = {
    ERROR_MESSAGE.get(errorValue)
  }

}
