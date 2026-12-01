/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.core.v3.SqlSerializationContext
import org.postgresql.util.ByteStreamWriter

import java.io.InputStream
import java.sql.SQLException

/** Abstraction of a list of parameters to be substituted into a Query.
  * Parameter indexes are 1-based to match JDBC's PreparedStatement.
  */
trait ParameterList {
  @throws[SQLException]
  def registerOutParameter(index: Int, sqlType: Int): Unit

  def getParameterCount(): Int

  def getInParameterCount(): Int

  def getOutParameterCount(): Int

  def getTypeOIDs(): Array[Int]

  @throws[SQLException]
  def setIntParameter(index: Int, value: Int): Unit

  @throws[SQLException]
  def setLiteralParameter(index: Int, value: String, oid: Int): Unit

  @throws[SQLException]
  def setStringParameter(index: Int, value: String, oid: Int): Unit

  @throws[SQLException]
  def setBytea(index: Int, data: Array[Byte], offset: Int, length: Int): Unit

  @throws[SQLException]
  def setBytea(index: Int, stream: InputStream, length: Int): Unit

  @throws[SQLException]
  def setBytea(index: Int, stream: InputStream): Unit

  @throws[SQLException]
  def setBytea(index: Int, writer: ByteStreamWriter): Unit

  @throws[SQLException]
  def setText(index: Int, stream: InputStream): Unit

  @throws[SQLException]
  def setBinaryParameter(index: Int, value: Array[Byte], oid: Int): Unit

  @throws[SQLException]
  def setNull(index: Int, oid: Int): Unit

  def copy(): ParameterList

  def clear(): Unit

  def toString(index: Int, standardConformingStrings: Boolean): String

  def toString(index: Int, context: SqlSerializationContext): String

  @throws[SQLException]
  def appendAll(list: ParameterList): Unit

  def getValues(): Array[AnyRef | Null] | Null
}
