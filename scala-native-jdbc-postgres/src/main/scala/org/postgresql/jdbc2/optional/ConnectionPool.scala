/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc2.optional

import org.postgresql.ds.PGConnectionPoolDataSource

/** @deprecated
  *   Please use [[org.postgresql.ds.PGConnectionPoolDataSource]]
  */
@deprecated("Use org.postgresql.ds.PGConnectionPoolDataSource", "")
class ConnectionPool extends PGConnectionPoolDataSource
