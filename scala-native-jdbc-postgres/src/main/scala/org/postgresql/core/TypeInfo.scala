/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.PGobject

import java.sql.SQLException
import java.util.Iterator as JIterator

trait TypeInfo {
  def addCoreType(
      pgTypeName: String,
      oid: Integer,
      sqlType: Integer,
      javaClass: String,
      arrayOid: Integer
  ): Unit

  @throws[SQLException]
  def addDataType(`type`: String, klass: Class[_ <: PGobject]): Unit

  @throws[SQLException]
  def getSQLType(oid: Int): Int

  @throws[SQLException]
  def getSQLType(pgTypeName: String): Int

  @throws[SQLException]
  def getJavaArrayType(className: String): Int

  @throws[SQLException]
  def getPGType(pgTypeName: String): Int

  @throws[SQLException]
  def getPGType(oid: Int): String | Null

  @throws[SQLException]
  def getPGArrayElement(oid: Int): Int

  @throws[SQLException]
  def getPGArrayType(elementTypeName: String): Int

  @throws[SQLException]
  def getArrayDelimiter(oid: Int): Char

  def getPGTypeNamesWithSQLTypes(): JIterator[String]

  def getPGTypeOidsWithSQLTypes(): JIterator[Integer]

  def getPGobject(`type`: String): Class[_ <: PGobject] | Null

  @throws[SQLException]
  def getJavaClass(oid: Int): String

  def getTypeForAlias(alias: String): String | Null

  def getPrecision(oid: Int, typmod: Int): Int

  def getScale(oid: Int, typmod: Int): Int

  def isCaseSensitive(oid: Int): Boolean

  def isSigned(oid: Int): Boolean

  def getDisplaySize(oid: Int, typmod: Int): Int

  def getMaximumPrecision(oid: Int): Int

  @throws[SQLException]
  def requiresQuoting(oid: Int): Boolean

  @throws[SQLException]
  def requiresQuotingSqlType(sqlType: Int): Boolean

  @throws[SQLException]
  def longOidToInt(oid: Long): Int

  def intOidToLong(oid: Int): Long
}
