/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.postgresql.core.v3

/** Test-only access to package-private members of `org.postgresql.core.v3` classes, for tests
  * outside that package.
  *
  * pgjdbc's tests reach them by reflection (`getDeclaredMethod(...)` + `setAccessible(true)` +
  * `invoke`). Scala Native has no `Method.invoke`, so this object, placed in the same package in
  * the test tree, calls them directly: on Native they are `private[v3]` in the driver, on the JVM
  * they are Java package-private in pgjdbc, and Scala code in the same package can call both.
  */
object SimpleQueryTestAccess:

  /** pgjdbc's `SimpleQuery.getEncodedStatementName()` (package-private). */
  def getEncodedStatementName(query: SimpleQuery): Array[Byte] | Null =
    query.getEncodedStatementName()
