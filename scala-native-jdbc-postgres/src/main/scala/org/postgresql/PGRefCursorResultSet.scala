/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql

/** A ref cursor based result set. Note: as of 8.0, this interface is only
  * present for backwards- compatibility purposes. New code should call
  * [[java.sql.ResultSet#getString]] to obtain the underlying cursor name.
  */
trait PGRefCursorResultSet {

  /** @return
    *   the name of the cursor.
    * @deprecated
    *   As of 8.0, replaced with calling getString() on the ResultSet that this
    *   ResultSet was obtained from.
    */
  @deprecated(
    "As of 8.0, replaced with calling getString() on the ResultSet that this ResultSet was obtained from.",
    "8.0"
  )
  def getRefCursor(): String | Null
}
