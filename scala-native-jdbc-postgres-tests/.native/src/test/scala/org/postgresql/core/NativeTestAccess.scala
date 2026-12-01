/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.postgresql.core

/** Test-only access to `QueryExecutorBase.pgStream` (protected[core]) on Scala Native, where tests
  * cannot use reflection. See tests.PlatformTestAccess.
  */
object NativeTestAccess:

  /** Same field pgjdbc's test reads with getSuperclass().getDeclaredField("pgStream"). */
  def pgStream(queryExecutor: QueryExecutor): PGStream =
    queryExecutor.asInstanceOf[QueryExecutorBase].pgStream
