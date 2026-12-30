/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication

enum ReplicationType(name: String, ordinal: Int)
    extends java.lang.Enum[ReplicationType] {
  case LOGICAL extends ReplicationType("LOGICAL", 0)
  case PHYSICAL extends ReplicationType("PHYSICAL", 1)
}
