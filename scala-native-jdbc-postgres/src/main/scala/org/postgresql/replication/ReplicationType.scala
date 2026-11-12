/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.replication

enum ReplicationType(name: String, ordinal: Int)
    extends java.lang.Enum[ReplicationType] {
  case LOGICAL extends ReplicationType("LOGICAL", 0)
  case PHYSICAL extends ReplicationType("PHYSICAL", 1)
}
