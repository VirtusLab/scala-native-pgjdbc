/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.sql.{Connection, ResultSet, SQLException, Statement}

object JdbcBlackHole {
  def close(con: Connection | Null): Unit =
    try
      if (con != null) {
        con.close()
      }
    catch {
      case _: SQLException => /* ignore for now */
    }

  def close(s: Statement | Null): Unit =
    try
      if (s != null) {
        s.close()
      }
    catch {
      case _: SQLException => /* ignore for now */
    }

  def close(rs: ResultSet | Null): Unit =
    try
      if (rs != null) {
        rs.close()
      }
    catch {
      case _: SQLException => /* ignore for now */
    }
}
