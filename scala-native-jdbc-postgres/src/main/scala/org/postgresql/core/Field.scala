/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.jdbc.FieldMetadata

import java.util.Locale

/** Construct a field based on the information fed to it.
  * @param columnLabel
  *   the column label of the field
  * @param oid
  *   the OID of the field
  * @param length
  *   the length of the field
  * @param mod
  *   modifier
  * @param tableOid
  *   the OID of the columns' table
  * @param positionInTable
  *   the position of column in the table (first column is 1, second column is
  *   2, etc...)
  */
class Field(
    private var columnLabel: String, // Column label
    private val oid: Int, // OID of the type
    private val length: Int, // Internal Length of this field
    private val mod: Int, // type modifier of this field
    private val tableOid: Int, // OID of table ( zero if no table )
    private val positionInTable: Int
) {
  import Field._

  // In the V3 protocol each field has a format
  // 0 = text, 1 = binary
  // In the V2 protocol all fields in a
  // binary cursor are binary and all
  // others are text
  private var format: Int = TEXT_FORMAT

  // Cache fields filled in by AbstractJdbc2ResultSetMetaData.fetchFieldMetaData.
  // Don't use unless that has been called.
  private var metadata: FieldMetadata | Null =
    if (tableOid == 0) new FieldMetadata(columnLabel) else null

  private var sqlType: Int = 0
  private var pgType: String = NOT_YET_LOADED

  /** Construct a field based on the information fed to it.
    *
    * @param name
    *   the name (column name and label) of the field
    * @param oid
    *   the OID of the field
    * @param length
    *   the length of the field
    * @param mod
    *   modifier
    */
  def this(name: String, oid: Int, length: Int, mod: Int) =
    this(name, oid, length, mod, 0, 0)

  /** Constructor without mod parameter.
    *
    * @param name
    *   the name (column name and label) of the field
    * @param oid
    *   the OID of the field
    */
  def this(name: String, oid: Int) =
    this(name, oid, 0, -1)

  /** Returns the oid of this Field's data type.
    * @return
    *   the oid of this Field's data type
    */
  def getOID(): Int = oid

  /** Returns the mod of this Field's data type
    * @return
    *   the mod of this Field's data type
    */
  def getMod(): Int = mod

  /** Returns the column label of this Field's data type.
    * @return
    *   the column label of this Field's data type
    */
  def getColumnLabel(): String = columnLabel

  /** Returns the length of this Field's data type.
    * @return
    *   the length of this Field's data type
    */
  def getLength(): Int = length

  /** Returns the format of this Field's data (text=0, binary=1).
    * @return
    *   the format of this Field's data (text=0, binary=1)
    */
  def getFormat(): Int = format

  /** Sets the format of this Field's data (text=0, binary=1).
    * @param format
    *   the format of this Field's data (text=0, binary=1)
    */
  def setFormat(format: Int): Unit = {
    this.format = format
  }

  /** Returns the columns' table oid, zero if no oid available.
    * @return
    *   the columns' table oid, zero if no oid available
    */
  def getTableOid(): Int = tableOid

  def getPositionInTable(): Int = positionInTable

  def getMetadata(): FieldMetadata | Null = metadata

  def setMetadata(metadata: FieldMetadata): Unit = {
    this.metadata = metadata
  }

  override def toString(): String =
    "Field(" + (if (columnLabel != null) columnLabel else "")
      + "," + Oid.toString(oid)
      + "," + length
      + "," + (if (format == TEXT_FORMAT) 'T' else 'B')
      + ")"

  def setSQLType(sqlType: Int): Unit = {
    this.sqlType = sqlType
  }

  def getSQLType(): Int = sqlType

  def setPGType(pgType: String): Unit = {
    this.pgType = pgType
  }

  def getPGType(): String = pgType

  def isTypeInitialized(): Boolean = {
    // Reference-identity sentinel check: NOT_YET_LOADED is a deliberately distinct
    // String instance so that a real pgType value equal to "pgType is not yet loaded"
    // wouldn't be mistaken as uninitialized. Scala's `!=` is value equality, so use `ne`.
    pgType ne NOT_YET_LOADED
  }

  def upperCaseLabel(): Unit = {
    columnLabel = columnLabel.toUpperCase(Locale.ROOT)
  }
}

object Field {
  // The V3 protocol defines two constants for the format of data
  val TEXT_FORMAT: Int = 0
  val BINARY_FORMAT: Int = 1

  // New string to avoid clashes with other strings
  private val NOT_YET_LOADED: String = new String("pgType is not yet loaded")
}
