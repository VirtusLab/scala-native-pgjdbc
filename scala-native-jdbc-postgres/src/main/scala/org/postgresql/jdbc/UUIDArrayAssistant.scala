/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.jdbc2.ArrayAssistant
import org.postgresql.util.ByteConverter

import java.util.UUID

class UUIDArrayAssistant extends ArrayAssistant {
  override def baseType(): Class[?] = classOf[UUID]

  override def buildElement(bytes: Array[Byte], pos: Int, len: Int): AnyRef =
    new UUID(ByteConverter.int8(bytes, pos), ByteConverter.int8(bytes, pos + 8))

  override def buildElement(literal: String): AnyRef =
    UUID.fromString(literal)
}
