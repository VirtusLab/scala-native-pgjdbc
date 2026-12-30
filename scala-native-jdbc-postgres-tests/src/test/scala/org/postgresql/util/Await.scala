/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.time.Duration

/** Ported from pgjdbc's test helper org.postgresql.util.Await. */
object Await:

  @throws[InterruptedException]
  def until(message: String, timeout: Duration, condition: Await.Condition): Unit =
    val deadline = System.currentTimeMillis() + timeout.toMillis()
    while !condition.get() do
      if System.currentTimeMillis() > deadline then
        throw new AssertionError("Condition not met within " + timeout + ": " + message)
      Thread.sleep(100)

  trait Condition:
    def get(): Boolean
