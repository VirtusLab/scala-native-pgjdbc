/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc2

import java.util.concurrent.ConcurrentHashMap

/** Array assistants register here.
  */
object ArrayAssistantRegistry {
  private val ARRAY_ASSISTANT_MAP =
    new ConcurrentHashMap[Integer, ArrayAssistant]()

  def getAssistant(oid: Int): ArrayAssistant | Null =
    ARRAY_ASSISTANT_MAP.get(oid)

  def register(oid: Int, assistant: ArrayAssistant): Unit =
    ARRAY_ASSISTANT_MAP.put(oid, assistant)
}
