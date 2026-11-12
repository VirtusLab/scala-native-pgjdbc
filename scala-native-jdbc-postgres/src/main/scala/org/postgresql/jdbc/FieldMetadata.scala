/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.util.CanEstimateSize
import java.sql.ResultSetMetaData

class FieldMetadata(
    val columnName: String,
    val tableName: String,
    val schemaName: String,
    val nullable: Int,
    val autoIncrement: Boolean
) extends CanEstimateSize {

  def this(columnName: String) =
    this(columnName, "", "", ResultSetMetaData.columnNullableUnknown, false)

  override def getSize(): Long =
    columnName.length * 2L +
      tableName.length * 2L +
      schemaName.length * 2L +
      4L +
      1L

  override def toString(): String =
    s"FieldMetadata{columnName='$columnName', tableName='$tableName', schemaName='$schemaName', nullable=$nullable, autoIncrement=$autoIncrement}"
}

object FieldMetadata {
  class Key(val tableOid: Int, val positionInTable: Int) {
    override def equals(o: Any): Boolean = o match {
      case that: Key =>
        tableOid == that.tableOid && positionInTable == that.positionInTable
      case _ => false
    }

    override def hashCode(): Int = 31 * tableOid + positionInTable

    override def toString(): String =
      s"Key{tableOid=$tableOid, positionInTable=$positionInTable}"
  }
}
