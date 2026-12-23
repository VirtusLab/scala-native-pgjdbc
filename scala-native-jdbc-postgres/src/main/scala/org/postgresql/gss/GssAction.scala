/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.gss

import org.postgresql.core.PGStream

import java.util.concurrent.Callable
import java.util.logging.Logger

/** GSS authentication action.
  *
  * Scala Native: GSSAPI is not supported (it needs Kerberos library bindings and org.ietf.jgss), so this class
  * only keeps pgjdbc's API.
  */
private[postgresql] class GssAction(
    pgStream: PGStream,
    subject: Any | Null, // javax.security.auth.Subject in original
    host: String,
    user: String,
    kerberosServerName: String,
    useSpnego: Boolean,
    gssUseDefaultCreds: Boolean,
    logServerErrorDetail: Boolean
) extends Callable[Exception | Null] {

  private val LOGGER: Logger = Logger.getLogger(classOf[GssAction].getName)

  def run(): Exception | Null = {
    throw new UnsupportedOperationException(
      "GSSAPI authentication is not supported on Scala Native"
    )
  }

  override def call(): Exception | Null = run()
}
