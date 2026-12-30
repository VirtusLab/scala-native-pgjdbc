/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.{Provider, QueryExecutor}
import org.postgresql.util.GT

import java.util.TimeZone

private[jdbc] class QueryExecutorTimeZoneProvider(queryExecutor: QueryExecutor)
    extends Provider[TimeZone] {
  override def get(): TimeZone = {
    val timeZone = queryExecutor.getTimeZone()
    if (timeZone == null) {
      throw new IllegalStateException(
        GT.tr(
          "Backend timezone is not known. Backend should have returned TimeZone when " +
            "establishing a connection"
        )
      )
    }
    timeZone
  }
}
