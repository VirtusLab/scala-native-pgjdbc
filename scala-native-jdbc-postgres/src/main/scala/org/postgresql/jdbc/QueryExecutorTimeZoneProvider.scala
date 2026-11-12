/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.core.{Provider, QueryExecutor}
import org.postgresql.util.GT

import java.util.TimeZone

class QueryExecutorTimeZoneProvider(queryExecutor: QueryExecutor)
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
