/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

/** Represents [[PgStatement.cancel]] state. */
private[jdbc] enum StatementCancelState {
  case IDLE, IN_QUERY, CANCELING, CANCELLED
}
