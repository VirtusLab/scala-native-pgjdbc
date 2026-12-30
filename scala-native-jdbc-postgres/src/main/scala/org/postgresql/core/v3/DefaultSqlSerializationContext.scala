/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

private[v3] enum DefaultSqlSerializationContext(
    val standardConformingStrings: Boolean,
    val idempotent: Boolean
) extends SqlSerializationContext {
  case STDSTR_IDEMPOTENT extends DefaultSqlSerializationContext(true, true)
  case STDSTR_NONIDEMPOTENT extends DefaultSqlSerializationContext(true, false)
  case NONSTDSTR_IDEMPOTENT extends DefaultSqlSerializationContext(false, true)
  case NONSTDSTR_NONIDEMPOTENT
      extends DefaultSqlSerializationContext(false, false)

  override def getStandardConformingStrings(): Boolean =
    standardConformingStrings
  override def getIdempotent(): Boolean = idempotent
}
