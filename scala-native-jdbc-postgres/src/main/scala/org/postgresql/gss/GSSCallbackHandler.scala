/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.gss

/** Provide a more or less redundant callback handler for GSS authentication.
  *
  * In the Scala Native reimplementation, libpq handles GSS/SSPI authentication
  * natively, so this class is a stub that preserves the original API surface.
  */
private[postgresql] class GSSCallbackHandler(
    user: String,
    password: Array[Char] | Null
) {
  // libpq handles GSS authentication natively; this callback handler is not used.
}
