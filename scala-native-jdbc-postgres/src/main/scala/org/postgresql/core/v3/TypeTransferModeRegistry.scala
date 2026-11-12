/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3

trait TypeTransferModeRegistry {
  def useBinaryForSend(oid: Int): Boolean
  def useBinaryForReceive(oid: Int): Boolean
}
