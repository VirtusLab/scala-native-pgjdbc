/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

// Mirrors javax.sql.RowSetMetaData of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait RowSetMetaData extends java.sql.ResultSetMetaData {
  @throws[java.sql.SQLException]
  def setColumnCount(columnCount: Int): Unit

  @throws[java.sql.SQLException]
  def setAutoIncrement(columnIndex: Int, property: Boolean): Unit

  @throws[java.sql.SQLException]
  def setCaseSensitive(columnIndex: Int, property: Boolean): Unit

  @throws[java.sql.SQLException]
  def setSearchable(columnIndex: Int, property: Boolean): Unit

  @throws[java.sql.SQLException]
  def setCurrency(columnIndex: Int, property: Boolean): Unit

  @throws[java.sql.SQLException]
  def setNullable(columnIndex: Int, property: Int): Unit

  @throws[java.sql.SQLException]
  def setSigned(columnIndex: Int, property: Boolean): Unit

  @throws[java.sql.SQLException]
  def setColumnDisplaySize(columnIndex: Int, size: Int): Unit

  @throws[java.sql.SQLException]
  def setColumnLabel(columnIndex: Int, label: String): Unit

  @throws[java.sql.SQLException]
  def setColumnName(columnIndex: Int, columnName: String): Unit

  @throws[java.sql.SQLException]
  def setSchemaName(columnIndex: Int, schemaName: String): Unit

  @throws[java.sql.SQLException]
  def setPrecision(columnIndex: Int, precision: Int): Unit

  @throws[java.sql.SQLException]
  def setScale(columnIndex: Int, scale: Int): Unit

  @throws[java.sql.SQLException]
  def setTableName(columnIndex: Int, tableName: String): Unit

  @throws[java.sql.SQLException]
  def setCatalogName(columnIndex: Int, catalogName: String): Unit

  @throws[java.sql.SQLException]
  def setColumnType(columnIndex: Int, SQLType: Int): Unit

  @throws[java.sql.SQLException]
  def setColumnTypeName(columnIndex: Int, typeName: String): Unit
}
