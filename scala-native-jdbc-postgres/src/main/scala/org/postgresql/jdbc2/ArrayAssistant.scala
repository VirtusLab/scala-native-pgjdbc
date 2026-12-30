/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc2

/** Implement this interface and register its instance to
  * ArrayAssistantRegistry, to let Postgres driver support more array types.
  */
trait ArrayAssistant {

  /** Get array base type. */
  def baseType(): Class[?]

  /** Build an array element from its binary bytes. */
  def buildElement(bytes: Array[Byte], pos: Int, len: Int): AnyRef

  /** Build an array element from its literal string. */
  def buildElement(literal: String): AnyRef
}
