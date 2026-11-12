/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.util.HashMap

import scala.annotation.targetName

class GettableHashMap[K <: AnyRef, V <: AnyRef]
    extends HashMap[K, V]
    with Gettable[K, V] {
  @targetName("gettableGet")
  override def get(key: K): V | Null =
    super[HashMap].get(key.asInstanceOf[Object])
}
