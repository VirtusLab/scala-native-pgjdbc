/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

// Mirrors java.sql.ResultSetMetaData of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
// Constants live in the companion object, since a Scala trait cannot declare static fields; code
// compiled against the JDK inlines them.
trait ResultSetMetaData extends Wrapper {
  @throws[SQLException]
  def getColumnCount(): Int

  @throws[SQLException]
  def isAutoIncrement(column: Int): Boolean

  @throws[SQLException]
  def isCaseSensitive(column: Int): Boolean

  @throws[SQLException]
  def isSearchable(column: Int): Boolean

  @throws[SQLException]
  def isCurrency(column: Int): Boolean

  @throws[SQLException]
  def isNullable(column: Int): Int

  @throws[SQLException]
  def isSigned(column: Int): Boolean

  @throws[SQLException]
  def getColumnDisplaySize(column: Int): Int

  @throws[SQLException]
  def getColumnLabel(column: Int): String

  @throws[SQLException]
  def getColumnName(column: Int): String

  @throws[SQLException]
  def getSchemaName(column: Int): String

  @throws[SQLException]
  def getPrecision(column: Int): Int

  @throws[SQLException]
  def getScale(column: Int): Int

  @throws[SQLException]
  def getTableName(column: Int): String

  @throws[SQLException]
  def getCatalogName(column: Int): String

  @throws[SQLException]
  def getColumnType(column: Int): Int

  @throws[SQLException]
  def getColumnTypeName(column: Int): String

  @throws[SQLException]
  def isReadOnly(column: Int): Boolean

  @throws[SQLException]
  def isWritable(column: Int): Boolean

  @throws[SQLException]
  def isDefinitelyWritable(column: Int): Boolean

  @throws[SQLException]
  def getColumnClassName(column: Int): String
}

object ResultSetMetaData {
  final val columnNoNulls = 0
  final val columnNullable = 1
  final val columnNullableUnknown = 2
}
