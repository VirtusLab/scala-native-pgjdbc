/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import scala.annotation.targetName

trait Gettable[K <: AnyRef, V <: AnyRef] {
  @targetName("gettableGet")
  def get(key: K): V | Null
}
