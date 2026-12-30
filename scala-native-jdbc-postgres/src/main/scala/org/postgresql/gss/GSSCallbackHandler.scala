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
  * Scala Native: GSSAPI is not supported (it needs Kerberos library bindings and org.ietf.jgss), so this class
  * only keeps pgjdbc's API.
  */
private[postgresql] class GSSCallbackHandler(
    user: String,
    password: Array[Char] | Null
)
