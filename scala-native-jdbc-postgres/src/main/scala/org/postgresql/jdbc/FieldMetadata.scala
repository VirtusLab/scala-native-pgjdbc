/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.util.CanEstimateSize

import java.sql.ResultSetMetaData

/** This is an internal class to hold field metadata info like table name,
  * column name, etc. This class is not meant to be used outside of pgjdbc.
  */
class FieldMetadata private[jdbc] (
    private[jdbc] val columnName: String,
    private[jdbc] val tableName: String,
    private[jdbc] val schemaName: String,
    private[jdbc] val nullable: Int,
    private[jdbc] val autoIncrement: Boolean
) extends CanEstimateSize {

  def this(columnName: String) =
    this(columnName, "", "", ResultSetMetaData.columnNullableUnknown, false)

  override def getSize(): Long =
    columnName.length() * 2 +
      tableName.length() * 2 +
      schemaName.length() * 2 +
      4L +
      1L

  override def toString(): String =
    "FieldMetadata{" +
      "columnName='" + columnName + '\'' +
      ", tableName='" + tableName + '\'' +
      ", schemaName='" + schemaName + '\'' +
      ", nullable=" + nullable +
      ", autoIncrement=" + autoIncrement +
      '}'
}

object FieldMetadata {
  class Key private[jdbc] (
      private[jdbc] val tableOid: Int,
      private[jdbc] val positionInTable: Int
  ) {

    override def equals(o: Any): Boolean = {
      if (this eq o.asInstanceOf[AnyRef]) {
        true
      } else if (o == null || getClass() != o.getClass()) {
        false
      } else {
        val key = o.asInstanceOf[Key]

        if (tableOid != key.tableOid) {
          false
        } else {
          positionInTable == key.positionInTable
        }
      }
    }

    override def hashCode(): Int = {
      var result = tableOid
      result = 31 * result + positionInTable
      result
    }

    override def toString(): String =
      "Key{" +
        "tableOid=" + tableOid +
        ", positionInTable=" + positionInTable +
        '}'
  }
}
