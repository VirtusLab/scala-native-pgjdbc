/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
