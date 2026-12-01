/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common.exception

/** This class specifies an error that occurred during authentication exchange
  * in a {@code server-final-message}.
  *
  * <p>It is sent by the server in its {@code server-final-message} and can help
  * diagnose the reason for the authentication exchange failure.
  *
  * @constructor
  *   Constructs a new instance of ScramServerErrorException with a detailed
  *   message.
  * @param serverError
  *   The SCRAM error in the message
  */
@SerialVersionUID(1L)
class ScramServerErrorException(serverError: String)
    extends ScramException(ServerErrorValue.getErrorMessage(serverError)) {

  /** Constructs a new instance of ScramServerErrorException with a detailed
    * message and a root cause.
    *
    * (Expressed as the one-argument constructor followed by `initCause(ex)`,
    * see [[ScramException]].)
    *
    * @param serverError
    *   The SCRAM error in the message
    * @param ex
    *   The root exception
    */
  def this(serverError: String, ex: Throwable) = {
    this(serverError)
    initCause(ex)
  }

  /** Return the "e=" server-error-value from the server-final-message.
    *
    * @return
    *   the error type returned in the server-final-message
    */
  def getServerError(): String = {
    serverError
  }

}
