/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

// Mirrors javax.sql.RowSet of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait RowSet extends java.sql.ResultSet {
  @throws[java.sql.SQLException]
  def getUrl(): String

  @throws[java.sql.SQLException]
  def setUrl(url: String): Unit

  def getDataSourceName(): String

  @throws[java.sql.SQLException]
  def setDataSourceName(name: String): Unit

  def getUsername(): String

  @throws[java.sql.SQLException]
  def setUsername(name: String): Unit

  def getPassword(): String

  @throws[java.sql.SQLException]
  def setPassword(password: String): Unit

  def getTransactionIsolation(): Int

  @throws[java.sql.SQLException]
  def setTransactionIsolation(level: Int): Unit

  @throws[java.sql.SQLException]
  def getTypeMap(): java.util.Map[String, Class[?]]

  @throws[java.sql.SQLException]
  def setTypeMap(map: java.util.Map[String, Class[?]]): Unit

  def getCommand(): String

  @throws[java.sql.SQLException]
  def setCommand(cmd: String): Unit

  def isReadOnly(): Boolean

  @throws[java.sql.SQLException]
  def setReadOnly(value: Boolean): Unit

  @throws[java.sql.SQLException]
  def getMaxFieldSize(): Int

  @throws[java.sql.SQLException]
  def setMaxFieldSize(max: Int): Unit

  @throws[java.sql.SQLException]
  def getMaxRows(): Int

  @throws[java.sql.SQLException]
  def setMaxRows(max: Int): Unit

  @throws[java.sql.SQLException]
  def getEscapeProcessing(): Boolean

  @throws[java.sql.SQLException]
  def setEscapeProcessing(enable: Boolean): Unit

  @throws[java.sql.SQLException]
  def getQueryTimeout(): Int

  @throws[java.sql.SQLException]
  def setQueryTimeout(seconds: Int): Unit

  @throws[java.sql.SQLException]
  def setType(`type`: Int): Unit

  @throws[java.sql.SQLException]
  def setConcurrency(concurrency: Int): Unit

  @throws[java.sql.SQLException]
  def setNull(parameterIndex: Int, sqlType: Int): Unit

  @throws[java.sql.SQLException]
  def setNull(parameterName: String, sqlType: Int): Unit

  @throws[java.sql.SQLException]
  def setNull(paramIndex: Int, sqlType: Int, typeName: String): Unit

  @throws[java.sql.SQLException]
  def setNull(parameterName: String, sqlType: Int, typeName: String): Unit

  @throws[java.sql.SQLException]
  def setBoolean(parameterIndex: Int, x: Boolean): Unit

  @throws[java.sql.SQLException]
  def setBoolean(parameterName: String, x: Boolean): Unit

  @throws[java.sql.SQLException]
  def setByte(parameterIndex: Int, x: Byte): Unit

  @throws[java.sql.SQLException]
  def setByte(parameterName: String, x: Byte): Unit

  @throws[java.sql.SQLException]
  def setShort(parameterIndex: Int, x: Short): Unit

  @throws[java.sql.SQLException]
  def setShort(parameterName: String, x: Short): Unit

  @throws[java.sql.SQLException]
  def setInt(parameterIndex: Int, x: Int): Unit

  @throws[java.sql.SQLException]
  def setInt(parameterName: String, x: Int): Unit

  @throws[java.sql.SQLException]
  def setLong(parameterIndex: Int, x: Long): Unit

  @throws[java.sql.SQLException]
  def setLong(parameterName: String, x: Long): Unit

  @throws[java.sql.SQLException]
  def setFloat(parameterIndex: Int, x: Float): Unit

  @throws[java.sql.SQLException]
  def setFloat(parameterName: String, x: Float): Unit

  @throws[java.sql.SQLException]
  def setDouble(parameterIndex: Int, x: Double): Unit

  @throws[java.sql.SQLException]
  def setDouble(parameterName: String, x: Double): Unit

  @throws[java.sql.SQLException]
  def setBigDecimal(parameterIndex: Int, x: java.math.BigDecimal): Unit

  @throws[java.sql.SQLException]
  def setBigDecimal(parameterName: String, x: java.math.BigDecimal): Unit

  @throws[java.sql.SQLException]
  def setString(parameterIndex: Int, x: String): Unit

  @throws[java.sql.SQLException]
  def setString(parameterName: String, x: String): Unit

  @throws[java.sql.SQLException]
  def setBytes(parameterIndex: Int, x: scala.Array[Byte]): Unit

  @throws[java.sql.SQLException]
  def setBytes(parameterName: String, x: scala.Array[Byte]): Unit

  @throws[java.sql.SQLException]
  def setDate(parameterIndex: Int, x: java.sql.Date): Unit

  @throws[java.sql.SQLException]
  def setTime(parameterIndex: Int, x: java.sql.Time): Unit

  @throws[java.sql.SQLException]
  def setTimestamp(parameterIndex: Int, x: java.sql.Timestamp): Unit

  @throws[java.sql.SQLException]
  def setTimestamp(parameterName: String, x: java.sql.Timestamp): Unit

  @throws[java.sql.SQLException]
  def setAsciiStream(parameterIndex: Int, x: java.io.InputStream, length: Int): Unit

  @throws[java.sql.SQLException]
  def setAsciiStream(parameterName: String, x: java.io.InputStream, length: Int): Unit

  @throws[java.sql.SQLException]
  def setBinaryStream(parameterIndex: Int, x: java.io.InputStream, length: Int): Unit

  @throws[java.sql.SQLException]
  def setBinaryStream(parameterName: String, x: java.io.InputStream, length: Int): Unit

  @throws[java.sql.SQLException]
  def setCharacterStream(parameterIndex: Int, reader: java.io.Reader, length: Int): Unit

  @throws[java.sql.SQLException]
  def setCharacterStream(parameterName: String, reader: java.io.Reader, length: Int): Unit

  @throws[java.sql.SQLException]
  def setAsciiStream(parameterIndex: Int, x: java.io.InputStream): Unit

  @throws[java.sql.SQLException]
  def setAsciiStream(parameterName: String, x: java.io.InputStream): Unit

  @throws[java.sql.SQLException]
  def setBinaryStream(parameterIndex: Int, x: java.io.InputStream): Unit

  @throws[java.sql.SQLException]
  def setBinaryStream(parameterName: String, x: java.io.InputStream): Unit

  @throws[java.sql.SQLException]
  def setCharacterStream(parameterIndex: Int, reader: java.io.Reader): Unit

  @throws[java.sql.SQLException]
  def setCharacterStream(parameterName: String, reader: java.io.Reader): Unit

  @throws[java.sql.SQLException]
  def setNCharacterStream(parameterIndex: Int, value: java.io.Reader): Unit

  @throws[java.sql.SQLException]
  def setObject(parameterIndex: Int, x: Object, targetSqlType: Int, scaleOrLength: Int): Unit

  @throws[java.sql.SQLException]
  def setObject(parameterName: String, x: Object, targetSqlType: Int, scale: Int): Unit

  @throws[java.sql.SQLException]
  def setObject(parameterIndex: Int, x: Object, targetSqlType: Int): Unit

  @throws[java.sql.SQLException]
  def setObject(parameterName: String, x: Object, targetSqlType: Int): Unit

  @throws[java.sql.SQLException]
  def setObject(parameterName: String, x: Object): Unit

  @throws[java.sql.SQLException]
  def setObject(parameterIndex: Int, x: Object): Unit

  @throws[java.sql.SQLException]
  def setRef(i: Int, x: java.sql.Ref): Unit

  @throws[java.sql.SQLException]
  def setBlob(i: Int, x: java.sql.Blob): Unit

  @throws[java.sql.SQLException]
  def setBlob(parameterIndex: Int, inputStream: java.io.InputStream, length: Long): Unit

  @throws[java.sql.SQLException]
  def setBlob(parameterIndex: Int, inputStream: java.io.InputStream): Unit

  @throws[java.sql.SQLException]
  def setBlob(parameterName: String, inputStream: java.io.InputStream, length: Long): Unit

  @throws[java.sql.SQLException]
  def setBlob(parameterName: String, x: java.sql.Blob): Unit

  @throws[java.sql.SQLException]
  def setBlob(parameterName: String, inputStream: java.io.InputStream): Unit

  @throws[java.sql.SQLException]
  def setClob(i: Int, x: java.sql.Clob): Unit

  @throws[java.sql.SQLException]
  def setClob(parameterIndex: Int, reader: java.io.Reader, length: Long): Unit

  @throws[java.sql.SQLException]
  def setClob(parameterIndex: Int, reader: java.io.Reader): Unit

  @throws[java.sql.SQLException]
  def setClob(parameterName: String, reader: java.io.Reader, length: Long): Unit

  @throws[java.sql.SQLException]
  def setClob(parameterName: String, x: java.sql.Clob): Unit

  @throws[java.sql.SQLException]
  def setClob(parameterName: String, reader: java.io.Reader): Unit

  @throws[java.sql.SQLException]
  def setArray(i: Int, x: java.sql.Array): Unit

  @throws[java.sql.SQLException]
  def setDate(parameterIndex: Int, x: java.sql.Date, cal: java.util.Calendar): Unit

  @throws[java.sql.SQLException]
  def setDate(parameterName: String, x: java.sql.Date): Unit

  @throws[java.sql.SQLException]
  def setDate(parameterName: String, x: java.sql.Date, cal: java.util.Calendar): Unit

  @throws[java.sql.SQLException]
  def setTime(parameterIndex: Int, x: java.sql.Time, cal: java.util.Calendar): Unit

  @throws[java.sql.SQLException]
  def setTime(parameterName: String, x: java.sql.Time): Unit

  @throws[java.sql.SQLException]
  def setTime(parameterName: String, x: java.sql.Time, cal: java.util.Calendar): Unit

  @throws[java.sql.SQLException]
  def setTimestamp(parameterIndex: Int, x: java.sql.Timestamp, cal: java.util.Calendar): Unit

  @throws[java.sql.SQLException]
  def setTimestamp(parameterName: String, x: java.sql.Timestamp, cal: java.util.Calendar): Unit

  @throws[java.sql.SQLException]
  def clearParameters(): Unit

  @throws[java.sql.SQLException]
  def execute(): Unit

  def addRowSetListener(listener: RowSetListener): Unit

  def removeRowSetListener(listener: RowSetListener): Unit

  @throws[java.sql.SQLException]
  def setSQLXML(parameterIndex: Int, xmlObject: java.sql.SQLXML): Unit

  @throws[java.sql.SQLException]
  def setSQLXML(parameterName: String, xmlObject: java.sql.SQLXML): Unit

  @throws[java.sql.SQLException]
  def setRowId(parameterIndex: Int, x: java.sql.RowId): Unit

  @throws[java.sql.SQLException]
  def setRowId(parameterName: String, x: java.sql.RowId): Unit

  @throws[java.sql.SQLException]
  def setNString(parameterIndex: Int, value: String): Unit

  @throws[java.sql.SQLException]
  def setNString(parameterName: String, value: String): Unit

  @throws[java.sql.SQLException]
  def setNCharacterStream(parameterIndex: Int, value: java.io.Reader, length: Long): Unit

  @throws[java.sql.SQLException]
  def setNCharacterStream(parameterName: String, value: java.io.Reader, length: Long): Unit

  @throws[java.sql.SQLException]
  def setNCharacterStream(parameterName: String, value: java.io.Reader): Unit

  @throws[java.sql.SQLException]
  def setNClob(parameterName: String, value: java.sql.NClob): Unit

  @throws[java.sql.SQLException]
  def setNClob(parameterName: String, reader: java.io.Reader, length: Long): Unit

  @throws[java.sql.SQLException]
  def setNClob(parameterName: String, reader: java.io.Reader): Unit

  @throws[java.sql.SQLException]
  def setNClob(parameterIndex: Int, reader: java.io.Reader, length: Long): Unit

  @throws[java.sql.SQLException]
  def setNClob(parameterIndex: Int, value: java.sql.NClob): Unit

  @throws[java.sql.SQLException]
  def setNClob(parameterIndex: Int, reader: java.io.Reader): Unit

  @throws[java.sql.SQLException]
  def setURL(parameterIndex: Int, x: java.net.URL): Unit
}
