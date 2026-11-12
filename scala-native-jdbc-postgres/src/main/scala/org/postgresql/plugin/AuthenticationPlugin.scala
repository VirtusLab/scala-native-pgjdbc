/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.plugin

import org.postgresql.util.PSQLException

trait AuthenticationPlugin {
  @throws[PSQLException]
  def getPassword(`type`: AuthenticationRequestType): Array[Char] | Null
}
