/*
 * Copyright (c) 2011, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.sql.SQLException

/** PGBinaryObject is a interface that classes extending [[PGobject]] can use to
  * take advantage of more optimal binary encoding of the data type.
  */
trait PGBinaryObject {

  /** This method is called to set the value of this object.
    *
    * @param value
    *   data containing the binary representation of the value of the object
    * @param offset
    *   the offset in the byte array where object data starts
    * @throws SQLException
    *   thrown if value is invalid for this type
    */
  @throws[SQLException]
  def setByteValue(value: Array[Byte], offset: Int): Unit

  /** This method is called to return the number of bytes needed to store this
    * object in the binary form required by org.postgresql.
    *
    * @return
    *   the number of bytes needed to store this object
    */
  def lengthInBytes(): Int

  /** This method is called the to store the value of the object, in the binary
    * form required by org.postgresql.
    *
    * @param bytes
    *   the array to store the value, it is guaranteed to be at lest
    *   [[lengthInBytes]] in size.
    * @param offset
    *   the offset in the byte array where object must be stored
    */
  def toBytes(bytes: Array[Byte], offset: Int): Unit
}
