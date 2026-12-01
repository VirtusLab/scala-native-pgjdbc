/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.postgresql.jdbc

import java.util.TimeZone

/** Test-only access to the `defaultTimeZone` cache (private[jdbc]) of PgPreparedStatement and
  * PgResultSet on Scala Native, where tests cannot use reflection. See tests.PlatformTestAccess.
  */
object NativeTestAccess:

  /** Same field pgjdbc's test reads with getClass.getDeclaredField("defaultTimeZone"); like that
    * test, any other object yields null.
    */
  def defaultTimeZone(obj: Any): TimeZone | Null = obj match
    case ps: PgPreparedStatement => ps.defaultTimeZone
    case rs: PgResultSet => rs.defaultTimeZone
    case _ => null

  /** PgResultSet.columnNameIndexMap, the field pgjdbc's ResultSetTest reads with
    * getClass().getDeclaredField("columnNameIndexMap"); like that test, any other object yields null.
    */
  def columnNameIndexMap(rs: Any): java.util.Map[String, Integer] | Null = rs match
    case r: PgResultSet => r.columnNameIndexMap
    case _ => null
