/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common.exception

/** This class represents an error when verifying the a base64-encoded
  * ServerSignature in a {@code server-final-message}.
  *
  * <p>Is used by the client to verify that the server has access to the user's
  * authentication information.
  *
  * @constructor
  *   Constructs a new instance of ScramInvalidServerSignatureException with a
  *   detailed message.
  * @param detail
  *   A String containing details about the exception
  */
@SerialVersionUID(1L)
class ScramInvalidServerSignatureException(detail: String)
    extends ScramException(detail) {

  /** Constructs a new instance of ScramInvalidServerSignatureException with a
    * detailed message and a root cause.
    *
    * (Scala has a single superclass constructor call per class, so the
    * two-argument Java `super(detail, ex)` is expressed as `super(detail)`
    * followed by `initCause(ex)`, which sets the same cause.)
    *
    * @param detail
    *   A String containing details about the exception
    * @param ex
    *   The root exception
    */
  def this(detail: String, ex: Throwable) = {
    this(detail)
    initCause(ex)
  }

}
