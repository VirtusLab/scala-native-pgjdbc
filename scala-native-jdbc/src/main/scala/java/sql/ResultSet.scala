/*
 * Copyright 2025 Lorenzo Gabriele
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * Modified by VirtusLab in 2026. The changes are Copyright (c) 2026 VirtusLab,
 * SPDX-License-Identifier: Apache-2.0.
 */

package java.sql

// Mirrors java.sql.ResultSet of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
// Constants live in the companion object, since a Scala trait cannot declare static fields; code
// compiled against the JDK inlines them.
trait ResultSet extends Wrapper with AutoCloseable {
  @throws[SQLException]
  def next(): Boolean

  @throws[SQLException]
  def close(): Unit

  @throws[SQLException]
  def wasNull(): Boolean

  @throws[SQLException]
  def getString(columnIndex: Int): String

  @throws[SQLException]
  def getBoolean(columnIndex: Int): Boolean

  @throws[SQLException]
  def getByte(columnIndex: Int): Byte

  @throws[SQLException]
  def getShort(columnIndex: Int): Short

  @throws[SQLException]
  def getInt(columnIndex: Int): Int

  @throws[SQLException]
  def getLong(columnIndex: Int): Long

  @throws[SQLException]
  def getFloat(columnIndex: Int): Float

  @throws[SQLException]
  def getDouble(columnIndex: Int): Double

  @throws[SQLException]
  def getBigDecimal(columnIndex: Int, scale: Int): java.math.BigDecimal

  @throws[SQLException]
  def getBytes(columnIndex: Int): scala.Array[Byte]

  @throws[SQLException]
  def getDate(columnIndex: Int): java.sql.Date

  @throws[SQLException]
  def getTime(columnIndex: Int): java.sql.Time

  @throws[SQLException]
  def getTimestamp(columnIndex: Int): java.sql.Timestamp

  @throws[SQLException]
  def getAsciiStream(columnIndex: Int): java.io.InputStream

  @throws[SQLException]
  def getUnicodeStream(columnIndex: Int): java.io.InputStream

  @throws[SQLException]
  def getBinaryStream(columnIndex: Int): java.io.InputStream

  @throws[SQLException]
  def getString(columnLabel: String): String

  @throws[SQLException]
  def getBoolean(columnLabel: String): Boolean

  @throws[SQLException]
  def getByte(columnLabel: String): Byte

  @throws[SQLException]
  def getShort(columnLabel: String): Short

  @throws[SQLException]
  def getInt(columnLabel: String): Int

  @throws[SQLException]
  def getLong(columnLabel: String): Long

  @throws[SQLException]
  def getFloat(columnLabel: String): Float

  @throws[SQLException]
  def getDouble(columnLabel: String): Double

  @throws[SQLException]
  def getBigDecimal(columnLabel: String, scale: Int): java.math.BigDecimal

  @throws[SQLException]
  def getBytes(columnLabel: String): scala.Array[Byte]

  @throws[SQLException]
  def getDate(columnLabel: String): java.sql.Date

  @throws[SQLException]
  def getTime(columnLabel: String): java.sql.Time

  @throws[SQLException]
  def getTimestamp(columnLabel: String): java.sql.Timestamp

  @throws[SQLException]
  def getAsciiStream(columnLabel: String): java.io.InputStream

  @throws[SQLException]
  def getUnicodeStream(columnLabel: String): java.io.InputStream

  @throws[SQLException]
  def getBinaryStream(columnLabel: String): java.io.InputStream

  @throws[SQLException]
  def getWarnings(): SQLWarning

  @throws[SQLException]
  def clearWarnings(): Unit

  @throws[SQLException]
  def getCursorName(): String

  @throws[SQLException]
  def getMetaData(): ResultSetMetaData

  @throws[SQLException]
  def getObject(columnIndex: Int): Object

  @throws[SQLException]
  def getObject(columnLabel: String): Object

  @throws[SQLException]
  def findColumn(columnLabel: String): Int

  @throws[SQLException]
  def getCharacterStream(columnIndex: Int): java.io.Reader

  @throws[SQLException]
  def getCharacterStream(columnLabel: String): java.io.Reader

  @throws[SQLException]
  def getBigDecimal(columnIndex: Int): java.math.BigDecimal

  @throws[SQLException]
  def getBigDecimal(columnLabel: String): java.math.BigDecimal

  @throws[SQLException]
  def isBeforeFirst(): Boolean

  @throws[SQLException]
  def isAfterLast(): Boolean

  @throws[SQLException]
  def isFirst(): Boolean

  @throws[SQLException]
  def isLast(): Boolean

  @throws[SQLException]
  def beforeFirst(): Unit

  @throws[SQLException]
  def afterLast(): Unit

  @throws[SQLException]
  def first(): Boolean

  @throws[SQLException]
  def last(): Boolean

  @throws[SQLException]
  def getRow(): Int

  @throws[SQLException]
  def absolute(row: Int): Boolean

  @throws[SQLException]
  def relative(rows: Int): Boolean

  @throws[SQLException]
  def previous(): Boolean

  @throws[SQLException]
  def setFetchDirection(direction: Int): Unit

  @throws[SQLException]
  def getFetchDirection(): Int

  @throws[SQLException]
  def setFetchSize(rows: Int): Unit

  @throws[SQLException]
  def getFetchSize(): Int

  @throws[SQLException]
  def getType(): Int

  @throws[SQLException]
  def getConcurrency(): Int

  @throws[SQLException]
  def rowUpdated(): Boolean

  @throws[SQLException]
  def rowInserted(): Boolean

  @throws[SQLException]
  def rowDeleted(): Boolean

  @throws[SQLException]
  def updateNull(columnIndex: Int): Unit

  @throws[SQLException]
  def updateBoolean(columnIndex: Int, x: Boolean): Unit

  @throws[SQLException]
  def updateByte(columnIndex: Int, x: Byte): Unit

  @throws[SQLException]
  def updateShort(columnIndex: Int, x: Short): Unit

  @throws[SQLException]
  def updateInt(columnIndex: Int, x: Int): Unit

  @throws[SQLException]
  def updateLong(columnIndex: Int, x: Long): Unit

  @throws[SQLException]
  def updateFloat(columnIndex: Int, x: Float): Unit

  @throws[SQLException]
  def updateDouble(columnIndex: Int, x: Double): Unit

  @throws[SQLException]
  def updateBigDecimal(columnIndex: Int, x: java.math.BigDecimal): Unit

  @throws[SQLException]
  def updateString(columnIndex: Int, x: String): Unit

  @throws[SQLException]
  def updateBytes(columnIndex: Int, x: scala.Array[Byte]): Unit

  @throws[SQLException]
  def updateDate(columnIndex: Int, x: java.sql.Date): Unit

  @throws[SQLException]
  def updateTime(columnIndex: Int, x: java.sql.Time): Unit

  @throws[SQLException]
  def updateTimestamp(columnIndex: Int, x: java.sql.Timestamp): Unit

  @throws[SQLException]
  def updateAsciiStream(columnIndex: Int, x: java.io.InputStream, length: Int): Unit

  @throws[SQLException]
  def updateBinaryStream(columnIndex: Int, x: java.io.InputStream, length: Int): Unit

  @throws[SQLException]
  def updateCharacterStream(columnIndex: Int, x: java.io.Reader, length: Int): Unit

  @throws[SQLException]
  def updateObject(columnIndex: Int, x: Object, scaleOrLength: Int): Unit

  @throws[SQLException]
  def updateObject(columnIndex: Int, x: Object): Unit

  @throws[SQLException]
  def updateNull(columnLabel: String): Unit

  @throws[SQLException]
  def updateBoolean(columnLabel: String, x: Boolean): Unit

  @throws[SQLException]
  def updateByte(columnLabel: String, x: Byte): Unit

  @throws[SQLException]
  def updateShort(columnLabel: String, x: Short): Unit

  @throws[SQLException]
  def updateInt(columnLabel: String, x: Int): Unit

  @throws[SQLException]
  def updateLong(columnLabel: String, x: Long): Unit

  @throws[SQLException]
  def updateFloat(columnLabel: String, x: Float): Unit

  @throws[SQLException]
  def updateDouble(columnLabel: String, x: Double): Unit

  @throws[SQLException]
  def updateBigDecimal(columnLabel: String, x: java.math.BigDecimal): Unit

  @throws[SQLException]
  def updateString(columnLabel: String, x: String): Unit

  @throws[SQLException]
  def updateBytes(columnLabel: String, x: scala.Array[Byte]): Unit

  @throws[SQLException]
  def updateDate(columnLabel: String, x: java.sql.Date): Unit

  @throws[SQLException]
  def updateTime(columnLabel: String, x: java.sql.Time): Unit

  @throws[SQLException]
  def updateTimestamp(columnLabel: String, x: java.sql.Timestamp): Unit

  @throws[SQLException]
  def updateAsciiStream(columnLabel: String, x: java.io.InputStream, length: Int): Unit

  @throws[SQLException]
  def updateBinaryStream(columnLabel: String, x: java.io.InputStream, length: Int): Unit

  @throws[SQLException]
  def updateCharacterStream(columnLabel: String, reader: java.io.Reader, length: Int): Unit

  @throws[SQLException]
  def updateObject(columnLabel: String, x: Object, scaleOrLength: Int): Unit

  @throws[SQLException]
  def updateObject(columnLabel: String, x: Object): Unit

  @throws[SQLException]
  def insertRow(): Unit

  @throws[SQLException]
  def updateRow(): Unit

  @throws[SQLException]
  def deleteRow(): Unit

  @throws[SQLException]
  def refreshRow(): Unit

  @throws[SQLException]
  def cancelRowUpdates(): Unit

  @throws[SQLException]
  def moveToInsertRow(): Unit

  @throws[SQLException]
  def moveToCurrentRow(): Unit

  @throws[SQLException]
  def getStatement(): Statement

  @throws[SQLException]
  def getObject(columnIndex: Int, map: java.util.Map[String, Class[?]]): Object

  @throws[SQLException]
  def getRef(columnIndex: Int): Ref

  @throws[SQLException]
  def getBlob(columnIndex: Int): Blob

  @throws[SQLException]
  def getClob(columnIndex: Int): Clob

  @throws[SQLException]
  def getArray(columnIndex: Int): java.sql.Array

  @throws[SQLException]
  def getObject(columnLabel: String, map: java.util.Map[String, Class[?]]): Object

  @throws[SQLException]
  def getRef(columnLabel: String): Ref

  @throws[SQLException]
  def getBlob(columnLabel: String): Blob

  @throws[SQLException]
  def getClob(columnLabel: String): Clob

  @throws[SQLException]
  def getArray(columnLabel: String): java.sql.Array

  @throws[SQLException]
  def getDate(columnIndex: Int, cal: java.util.Calendar): java.sql.Date

  @throws[SQLException]
  def getDate(columnLabel: String, cal: java.util.Calendar): java.sql.Date

  @throws[SQLException]
  def getTime(columnIndex: Int, cal: java.util.Calendar): java.sql.Time

  @throws[SQLException]
  def getTime(columnLabel: String, cal: java.util.Calendar): java.sql.Time

  @throws[SQLException]
  def getTimestamp(columnIndex: Int, cal: java.util.Calendar): java.sql.Timestamp

  @throws[SQLException]
  def getTimestamp(columnLabel: String, cal: java.util.Calendar): java.sql.Timestamp

  @throws[SQLException]
  def getURL(columnIndex: Int): java.net.URL

  @throws[SQLException]
  def getURL(columnLabel: String): java.net.URL

  @throws[SQLException]
  def updateRef(columnIndex: Int, x: java.sql.Ref): Unit

  @throws[SQLException]
  def updateRef(columnLabel: String, x: java.sql.Ref): Unit

  @throws[SQLException]
  def updateBlob(columnIndex: Int, x: java.sql.Blob): Unit

  @throws[SQLException]
  def updateBlob(columnLabel: String, x: java.sql.Blob): Unit

  @throws[SQLException]
  def updateClob(columnIndex: Int, x: java.sql.Clob): Unit

  @throws[SQLException]
  def updateClob(columnLabel: String, x: java.sql.Clob): Unit

  @throws[SQLException]
  def updateArray(columnIndex: Int, x: java.sql.Array): Unit

  @throws[SQLException]
  def updateArray(columnLabel: String, x: java.sql.Array): Unit

  @throws[SQLException]
  def getRowId(columnIndex: Int): RowId

  @throws[SQLException]
  def getRowId(columnLabel: String): RowId

  @throws[SQLException]
  def updateRowId(columnIndex: Int, x: RowId): Unit

  @throws[SQLException]
  def updateRowId(columnLabel: String, x: RowId): Unit

  @throws[SQLException]
  def getHoldability(): Int

  @throws[SQLException]
  def isClosed(): Boolean

  @throws[SQLException]
  def updateNString(columnIndex: Int, nString: String): Unit

  @throws[SQLException]
  def updateNString(columnLabel: String, nString: String): Unit

  @throws[SQLException]
  def updateNClob(columnIndex: Int, nClob: NClob): Unit

  @throws[SQLException]
  def updateNClob(columnLabel: String, nClob: NClob): Unit

  @throws[SQLException]
  def getNClob(columnIndex: Int): NClob

  @throws[SQLException]
  def getNClob(columnLabel: String): NClob

  @throws[SQLException]
  def getSQLXML(columnIndex: Int): SQLXML

  @throws[SQLException]
  def getSQLXML(columnLabel: String): SQLXML

  @throws[SQLException]
  def updateSQLXML(columnIndex: Int, xmlObject: SQLXML): Unit

  @throws[SQLException]
  def updateSQLXML(columnLabel: String, xmlObject: SQLXML): Unit

  @throws[SQLException]
  def getNString(columnIndex: Int): String

  @throws[SQLException]
  def getNString(columnLabel: String): String

  @throws[SQLException]
  def getNCharacterStream(columnIndex: Int): java.io.Reader

  @throws[SQLException]
  def getNCharacterStream(columnLabel: String): java.io.Reader

  @throws[SQLException]
  def updateNCharacterStream(columnIndex: Int, x: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def updateNCharacterStream(columnLabel: String, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def updateAsciiStream(columnIndex: Int, x: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def updateBinaryStream(columnIndex: Int, x: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def updateCharacterStream(columnIndex: Int, x: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def updateAsciiStream(columnLabel: String, x: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def updateBinaryStream(columnLabel: String, x: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def updateCharacterStream(columnLabel: String, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def updateBlob(columnIndex: Int, inputStream: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def updateBlob(columnLabel: String, inputStream: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def updateClob(columnIndex: Int, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def updateClob(columnLabel: String, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def updateNClob(columnIndex: Int, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def updateNClob(columnLabel: String, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def updateNCharacterStream(columnIndex: Int, x: java.io.Reader): Unit

  @throws[SQLException]
  def updateNCharacterStream(columnLabel: String, reader: java.io.Reader): Unit

  @throws[SQLException]
  def updateAsciiStream(columnIndex: Int, x: java.io.InputStream): Unit

  @throws[SQLException]
  def updateBinaryStream(columnIndex: Int, x: java.io.InputStream): Unit

  @throws[SQLException]
  def updateCharacterStream(columnIndex: Int, x: java.io.Reader): Unit

  @throws[SQLException]
  def updateAsciiStream(columnLabel: String, x: java.io.InputStream): Unit

  @throws[SQLException]
  def updateBinaryStream(columnLabel: String, x: java.io.InputStream): Unit

  @throws[SQLException]
  def updateCharacterStream(columnLabel: String, reader: java.io.Reader): Unit

  @throws[SQLException]
  def updateBlob(columnIndex: Int, inputStream: java.io.InputStream): Unit

  @throws[SQLException]
  def updateBlob(columnLabel: String, inputStream: java.io.InputStream): Unit

  @throws[SQLException]
  def updateClob(columnIndex: Int, reader: java.io.Reader): Unit

  @throws[SQLException]
  def updateClob(columnLabel: String, reader: java.io.Reader): Unit

  @throws[SQLException]
  def updateNClob(columnIndex: Int, reader: java.io.Reader): Unit

  @throws[SQLException]
  def updateNClob(columnLabel: String, reader: java.io.Reader): Unit

  @throws[SQLException]
  def getObject[T](columnIndex: Int, `type`: Class[T]): T

  @throws[SQLException]
  def getObject[T](columnLabel: String, `type`: Class[T]): T

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def updateObject(columnIndex: Int, x: Object, targetSqlType: SQLType, scaleOrLength: Int): Unit =
    throw new SQLFeatureNotSupportedException("updateObject not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def updateObject(columnLabel: String, x: Object, targetSqlType: SQLType, scaleOrLength: Int): Unit =
    throw new SQLFeatureNotSupportedException("updateObject not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def updateObject(columnIndex: Int, x: Object, targetSqlType: SQLType): Unit =
    throw new SQLFeatureNotSupportedException("updateObject not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def updateObject(columnLabel: String, x: Object, targetSqlType: SQLType): Unit =
    throw new SQLFeatureNotSupportedException("updateObject not implemented")
}

object ResultSet {
  final val FETCH_FORWARD = 1000
  final val FETCH_REVERSE = 1001
  final val FETCH_UNKNOWN = 1002
  final val TYPE_FORWARD_ONLY = 1003
  final val TYPE_SCROLL_INSENSITIVE = 1004
  final val TYPE_SCROLL_SENSITIVE = 1005
  final val CONCUR_READ_ONLY = 1007
  final val CONCUR_UPDATABLE = 1008
  final val HOLD_CURSORS_OVER_COMMIT = 1
  final val CLOSE_CURSORS_AT_COMMIT = 2
}
