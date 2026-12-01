/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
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
