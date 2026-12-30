/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

// Mirrors java.sql.CallableStatement of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait CallableStatement extends PreparedStatement {
  @throws[SQLException]
  def registerOutParameter(parameterIndex: Int, sqlType: Int): Unit

  @throws[SQLException]
  def registerOutParameter(parameterIndex: Int, sqlType: Int, scale: Int): Unit

  @throws[SQLException]
  def wasNull(): Boolean

  @throws[SQLException]
  def getString(parameterIndex: Int): String

  @throws[SQLException]
  def getBoolean(parameterIndex: Int): Boolean

  @throws[SQLException]
  def getByte(parameterIndex: Int): Byte

  @throws[SQLException]
  def getShort(parameterIndex: Int): Short

  @throws[SQLException]
  def getInt(parameterIndex: Int): Int

  @throws[SQLException]
  def getLong(parameterIndex: Int): Long

  @throws[SQLException]
  def getFloat(parameterIndex: Int): Float

  @throws[SQLException]
  def getDouble(parameterIndex: Int): Double

  @throws[SQLException]
  def getBigDecimal(parameterIndex: Int, scale: Int): java.math.BigDecimal

  @throws[SQLException]
  def getBytes(parameterIndex: Int): scala.Array[Byte]

  @throws[SQLException]
  def getDate(parameterIndex: Int): java.sql.Date

  @throws[SQLException]
  def getTime(parameterIndex: Int): java.sql.Time

  @throws[SQLException]
  def getTimestamp(parameterIndex: Int): java.sql.Timestamp

  @throws[SQLException]
  def getObject(parameterIndex: Int): Object

  @throws[SQLException]
  def getBigDecimal(parameterIndex: Int): java.math.BigDecimal

  @throws[SQLException]
  def getObject(parameterIndex: Int, map: java.util.Map[String, Class[?]]): Object

  @throws[SQLException]
  def getRef(parameterIndex: Int): Ref

  @throws[SQLException]
  def getBlob(parameterIndex: Int): Blob

  @throws[SQLException]
  def getClob(parameterIndex: Int): Clob

  @throws[SQLException]
  def getArray(parameterIndex: Int): java.sql.Array

  @throws[SQLException]
  def getDate(parameterIndex: Int, cal: java.util.Calendar): java.sql.Date

  @throws[SQLException]
  def getTime(parameterIndex: Int, cal: java.util.Calendar): java.sql.Time

  @throws[SQLException]
  def getTimestamp(parameterIndex: Int, cal: java.util.Calendar): java.sql.Timestamp

  @throws[SQLException]
  def registerOutParameter(parameterIndex: Int, sqlType: Int, typeName: String): Unit

  @throws[SQLException]
  def registerOutParameter(parameterName: String, sqlType: Int): Unit

  @throws[SQLException]
  def registerOutParameter(parameterName: String, sqlType: Int, scale: Int): Unit

  @throws[SQLException]
  def registerOutParameter(parameterName: String, sqlType: Int, typeName: String): Unit

  @throws[SQLException]
  def getURL(parameterIndex: Int): java.net.URL

  @throws[SQLException]
  def setURL(parameterName: String, `val`: java.net.URL): Unit

  @throws[SQLException]
  def setNull(parameterName: String, sqlType: Int): Unit

  @throws[SQLException]
  def setBoolean(parameterName: String, x: Boolean): Unit

  @throws[SQLException]
  def setByte(parameterName: String, x: Byte): Unit

  @throws[SQLException]
  def setShort(parameterName: String, x: Short): Unit

  @throws[SQLException]
  def setInt(parameterName: String, x: Int): Unit

  @throws[SQLException]
  def setLong(parameterName: String, x: Long): Unit

  @throws[SQLException]
  def setFloat(parameterName: String, x: Float): Unit

  @throws[SQLException]
  def setDouble(parameterName: String, x: Double): Unit

  @throws[SQLException]
  def setBigDecimal(parameterName: String, x: java.math.BigDecimal): Unit

  @throws[SQLException]
  def setString(parameterName: String, x: String): Unit

  @throws[SQLException]
  def setBytes(parameterName: String, x: scala.Array[Byte]): Unit

  @throws[SQLException]
  def setDate(parameterName: String, x: java.sql.Date): Unit

  @throws[SQLException]
  def setTime(parameterName: String, x: java.sql.Time): Unit

  @throws[SQLException]
  def setTimestamp(parameterName: String, x: java.sql.Timestamp): Unit

  @throws[SQLException]
  def setAsciiStream(parameterName: String, x: java.io.InputStream, length: Int): Unit

  @throws[SQLException]
  def setBinaryStream(parameterName: String, x: java.io.InputStream, length: Int): Unit

  @throws[SQLException]
  def setObject(parameterName: String, x: Object, targetSqlType: Int, scale: Int): Unit

  @throws[SQLException]
  def setObject(parameterName: String, x: Object, targetSqlType: Int): Unit

  @throws[SQLException]
  def setObject(parameterName: String, x: Object): Unit

  @throws[SQLException]
  def setCharacterStream(parameterName: String, reader: java.io.Reader, length: Int): Unit

  @throws[SQLException]
  def setDate(parameterName: String, x: java.sql.Date, cal: java.util.Calendar): Unit

  @throws[SQLException]
  def setTime(parameterName: String, x: java.sql.Time, cal: java.util.Calendar): Unit

  @throws[SQLException]
  def setTimestamp(parameterName: String, x: java.sql.Timestamp, cal: java.util.Calendar): Unit

  @throws[SQLException]
  def setNull(parameterName: String, sqlType: Int, typeName: String): Unit

  @throws[SQLException]
  def getString(parameterName: String): String

  @throws[SQLException]
  def getBoolean(parameterName: String): Boolean

  @throws[SQLException]
  def getByte(parameterName: String): Byte

  @throws[SQLException]
  def getShort(parameterName: String): Short

  @throws[SQLException]
  def getInt(parameterName: String): Int

  @throws[SQLException]
  def getLong(parameterName: String): Long

  @throws[SQLException]
  def getFloat(parameterName: String): Float

  @throws[SQLException]
  def getDouble(parameterName: String): Double

  @throws[SQLException]
  def getBytes(parameterName: String): scala.Array[Byte]

  @throws[SQLException]
  def getDate(parameterName: String): java.sql.Date

  @throws[SQLException]
  def getTime(parameterName: String): java.sql.Time

  @throws[SQLException]
  def getTimestamp(parameterName: String): java.sql.Timestamp

  @throws[SQLException]
  def getObject(parameterName: String): Object

  @throws[SQLException]
  def getBigDecimal(parameterName: String): java.math.BigDecimal

  @throws[SQLException]
  def getObject(parameterName: String, map: java.util.Map[String, Class[?]]): Object

  @throws[SQLException]
  def getRef(parameterName: String): Ref

  @throws[SQLException]
  def getBlob(parameterName: String): Blob

  @throws[SQLException]
  def getClob(parameterName: String): Clob

  @throws[SQLException]
  def getArray(parameterName: String): java.sql.Array

  @throws[SQLException]
  def getDate(parameterName: String, cal: java.util.Calendar): java.sql.Date

  @throws[SQLException]
  def getTime(parameterName: String, cal: java.util.Calendar): java.sql.Time

  @throws[SQLException]
  def getTimestamp(parameterName: String, cal: java.util.Calendar): java.sql.Timestamp

  @throws[SQLException]
  def getURL(parameterName: String): java.net.URL

  @throws[SQLException]
  def getRowId(parameterIndex: Int): RowId

  @throws[SQLException]
  def getRowId(parameterName: String): RowId

  @throws[SQLException]
  def setRowId(parameterName: String, x: RowId): Unit

  @throws[SQLException]
  def setNString(parameterName: String, value: String): Unit

  @throws[SQLException]
  def setNCharacterStream(parameterName: String, value: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def setNClob(parameterName: String, value: NClob): Unit

  @throws[SQLException]
  def setClob(parameterName: String, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def setBlob(parameterName: String, inputStream: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def setNClob(parameterName: String, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def getNClob(parameterIndex: Int): NClob

  @throws[SQLException]
  def getNClob(parameterName: String): NClob

  @throws[SQLException]
  def setSQLXML(parameterName: String, xmlObject: SQLXML): Unit

  @throws[SQLException]
  def getSQLXML(parameterIndex: Int): SQLXML

  @throws[SQLException]
  def getSQLXML(parameterName: String): SQLXML

  @throws[SQLException]
  def getNString(parameterIndex: Int): String

  @throws[SQLException]
  def getNString(parameterName: String): String

  @throws[SQLException]
  def getNCharacterStream(parameterIndex: Int): java.io.Reader

  @throws[SQLException]
  def getNCharacterStream(parameterName: String): java.io.Reader

  @throws[SQLException]
  def getCharacterStream(parameterIndex: Int): java.io.Reader

  @throws[SQLException]
  def getCharacterStream(parameterName: String): java.io.Reader

  @throws[SQLException]
  def setBlob(parameterName: String, x: Blob): Unit

  @throws[SQLException]
  def setClob(parameterName: String, x: Clob): Unit

  @throws[SQLException]
  def setAsciiStream(parameterName: String, x: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def setBinaryStream(parameterName: String, x: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def setCharacterStream(parameterName: String, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def setAsciiStream(parameterName: String, x: java.io.InputStream): Unit

  @throws[SQLException]
  def setBinaryStream(parameterName: String, x: java.io.InputStream): Unit

  @throws[SQLException]
  def setCharacterStream(parameterName: String, reader: java.io.Reader): Unit

  @throws[SQLException]
  def setNCharacterStream(parameterName: String, value: java.io.Reader): Unit

  @throws[SQLException]
  def setClob(parameterName: String, reader: java.io.Reader): Unit

  @throws[SQLException]
  def setBlob(parameterName: String, inputStream: java.io.InputStream): Unit

  @throws[SQLException]
  def setNClob(parameterName: String, reader: java.io.Reader): Unit

  @throws[SQLException]
  def getObject[T](parameterIndex: Int, `type`: Class[T]): T

  @throws[SQLException]
  def getObject[T](parameterName: String, `type`: Class[T]): T

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def setObject(parameterName: String, x: Object, targetSqlType: SQLType, scaleOrLength: Int): Unit =
    throw new SQLFeatureNotSupportedException("setObject not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def setObject(parameterName: String, x: Object, targetSqlType: SQLType): Unit =
    throw new SQLFeatureNotSupportedException("setObject not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def registerOutParameter(parameterIndex: Int, sqlType: SQLType): Unit =
    throw new SQLFeatureNotSupportedException("registerOutParameter not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def registerOutParameter(parameterIndex: Int, sqlType: SQLType, scale: Int): Unit =
    throw new SQLFeatureNotSupportedException("registerOutParameter not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def registerOutParameter(parameterIndex: Int, sqlType: SQLType, typeName: String): Unit =
    throw new SQLFeatureNotSupportedException("registerOutParameter not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def registerOutParameter(parameterName: String, sqlType: SQLType): Unit =
    throw new SQLFeatureNotSupportedException("registerOutParameter not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def registerOutParameter(parameterName: String, sqlType: SQLType, scale: Int): Unit =
    throw new SQLFeatureNotSupportedException("registerOutParameter not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def registerOutParameter(parameterName: String, sqlType: SQLType, typeName: String): Unit =
    throw new SQLFeatureNotSupportedException("registerOutParameter not implemented")
}
