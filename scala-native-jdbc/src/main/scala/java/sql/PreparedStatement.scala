package java.sql

// Mirrors java.sql.PreparedStatement of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait PreparedStatement extends Statement {
  @throws[SQLException]
  def executeQuery(): ResultSet

  @throws[SQLException]
  def executeUpdate(): Int

  @throws[SQLException]
  def setNull(parameterIndex: Int, sqlType: Int): Unit

  @throws[SQLException]
  def setBoolean(parameterIndex: Int, x: Boolean): Unit

  @throws[SQLException]
  def setByte(parameterIndex: Int, x: Byte): Unit

  @throws[SQLException]
  def setShort(parameterIndex: Int, x: Short): Unit

  @throws[SQLException]
  def setInt(parameterIndex: Int, x: Int): Unit

  @throws[SQLException]
  def setLong(parameterIndex: Int, x: Long): Unit

  @throws[SQLException]
  def setFloat(parameterIndex: Int, x: Float): Unit

  @throws[SQLException]
  def setDouble(parameterIndex: Int, x: Double): Unit

  @throws[SQLException]
  def setBigDecimal(parameterIndex: Int, x: java.math.BigDecimal): Unit

  @throws[SQLException]
  def setString(parameterIndex: Int, x: String): Unit

  @throws[SQLException]
  def setBytes(parameterIndex: Int, x: scala.Array[Byte]): Unit

  @throws[SQLException]
  def setDate(parameterIndex: Int, x: java.sql.Date): Unit

  @throws[SQLException]
  def setTime(parameterIndex: Int, x: java.sql.Time): Unit

  @throws[SQLException]
  def setTimestamp(parameterIndex: Int, x: java.sql.Timestamp): Unit

  @throws[SQLException]
  def setAsciiStream(parameterIndex: Int, x: java.io.InputStream, length: Int): Unit

  @throws[SQLException]
  def setUnicodeStream(parameterIndex: Int, x: java.io.InputStream, length: Int): Unit

  @throws[SQLException]
  def setBinaryStream(parameterIndex: Int, x: java.io.InputStream, length: Int): Unit

  @throws[SQLException]
  def clearParameters(): Unit

  @throws[SQLException]
  def setObject(parameterIndex: Int, x: Object, targetSqlType: Int): Unit

  @throws[SQLException]
  def setObject(parameterIndex: Int, x: Object): Unit

  @throws[SQLException]
  def execute(): Boolean

  @throws[SQLException]
  def addBatch(): Unit

  @throws[SQLException]
  def setCharacterStream(parameterIndex: Int, reader: java.io.Reader, length: Int): Unit

  @throws[SQLException]
  def setRef(parameterIndex: Int, x: Ref): Unit

  @throws[SQLException]
  def setBlob(parameterIndex: Int, x: Blob): Unit

  @throws[SQLException]
  def setClob(parameterIndex: Int, x: Clob): Unit

  @throws[SQLException]
  def setArray(parameterIndex: Int, x: java.sql.Array): Unit

  @throws[SQLException]
  def getMetaData(): ResultSetMetaData

  @throws[SQLException]
  def setDate(parameterIndex: Int, x: java.sql.Date, cal: java.util.Calendar): Unit

  @throws[SQLException]
  def setTime(parameterIndex: Int, x: java.sql.Time, cal: java.util.Calendar): Unit

  @throws[SQLException]
  def setTimestamp(parameterIndex: Int, x: java.sql.Timestamp, cal: java.util.Calendar): Unit

  @throws[SQLException]
  def setNull(parameterIndex: Int, sqlType: Int, typeName: String): Unit

  @throws[SQLException]
  def setURL(parameterIndex: Int, x: java.net.URL): Unit

  @throws[SQLException]
  def getParameterMetaData(): ParameterMetaData

  @throws[SQLException]
  def setRowId(parameterIndex: Int, x: RowId): Unit

  @throws[SQLException]
  def setNString(parameterIndex: Int, value: String): Unit

  @throws[SQLException]
  def setNCharacterStream(parameterIndex: Int, value: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def setNClob(parameterIndex: Int, value: NClob): Unit

  @throws[SQLException]
  def setClob(parameterIndex: Int, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def setBlob(parameterIndex: Int, inputStream: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def setNClob(parameterIndex: Int, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def setSQLXML(parameterIndex: Int, xmlObject: SQLXML): Unit

  @throws[SQLException]
  def setObject(parameterIndex: Int, x: Object, targetSqlType: Int, scaleOrLength: Int): Unit

  @throws[SQLException]
  def setAsciiStream(parameterIndex: Int, x: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def setBinaryStream(parameterIndex: Int, x: java.io.InputStream, length: Long): Unit

  @throws[SQLException]
  def setCharacterStream(parameterIndex: Int, reader: java.io.Reader, length: Long): Unit

  @throws[SQLException]
  def setAsciiStream(parameterIndex: Int, x: java.io.InputStream): Unit

  @throws[SQLException]
  def setBinaryStream(parameterIndex: Int, x: java.io.InputStream): Unit

  @throws[SQLException]
  def setCharacterStream(parameterIndex: Int, reader: java.io.Reader): Unit

  @throws[SQLException]
  def setNCharacterStream(parameterIndex: Int, value: java.io.Reader): Unit

  @throws[SQLException]
  def setClob(parameterIndex: Int, reader: java.io.Reader): Unit

  @throws[SQLException]
  def setBlob(parameterIndex: Int, inputStream: java.io.InputStream): Unit

  @throws[SQLException]
  def setNClob(parameterIndex: Int, reader: java.io.Reader): Unit

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def setObject(parameterIndex: Int, x: Object, targetSqlType: SQLType, scaleOrLength: Int): Unit =
    throw new SQLFeatureNotSupportedException("setObject not implemented")

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def setObject(parameterIndex: Int, x: Object, targetSqlType: SQLType): Unit =
    throw new SQLFeatureNotSupportedException("setObject not implemented")

  /** The default throws `UnsupportedOperationException`. */
  @throws[SQLException]
  def executeLargeUpdate(): Long =
    throw new UnsupportedOperationException("executeLargeUpdate not implemented")
}
