/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

/** Ported from pgjdbc's org.postgresql.jdbc.ResourceLockTest. */
class ResourceLockTests extends munit.FunSuite:

  test("obtainClose") {
    val lock = new ResourceLock()

    assert(!lock.isLocked(),
      "lock.isLocked(). The newly created resource lock should be unlocked")
    assert(!lock.isHeldByCurrentThread(),
      "lock.isHeldByCurrentThread(). The newly created resource lock should not be held by the current thread")

    val ignore = lock.obtain()
    try
      assert(lock.isLocked(),
        "lock.isLocked(). Obtained lock should be locked")
      assert(lock.isHeldByCurrentThread(),
        "lock.isHeldByCurrentThread(). Obtained lock should be held by the current thread")
    finally ignore.close()

    assert(!lock.isLocked(), "lock.isLocked(). Closed resource lock should be unlocked")
    assert(!lock.isHeldByCurrentThread(),
      "lock.isHeldByCurrentThread(). Closed resource lock should not be held by the current thread")
  }
