package java.sql

trait CallableStatement extends PreparedStatement {
  def registerOutParameter(parameterIndex: Int, sqlType: Int): Unit
  def registerOutParameter(parameterIndex: Int, sqlType: Int, scale: Int): Unit
  def registerOutParameter(
      parameterIndex: Int,
      sqlType: Int,
      typeName: String
  ): Unit
  def registerOutParameter(parameterName: String, sqlType: Int): Unit
  def registerOutParameter(
      parameterName: String,
      sqlType: Int,
      scale: Int
  ): Unit
  def registerOutParameter(
      parameterName: String,
      sqlType: Int,
      typeName: String
  ): Unit
  def wasNull(): Boolean
  def getString(parameterIndex: Int): String
  def getBoolean(parameterIndex: Int): Boolean
  def getByte(parameterIndex: Int): Byte
  def getShort(parameterIndex: Int): Short
  def getInt(parameterIndex: Int): Int
  def getLong(parameterIndex: Int): Long
  def getFloat(parameterIndex: Int): Float
  def getDouble(parameterIndex: Int): Double
  def getBytes(parameterIndex: Int): scala.Array[Byte]
  def getDate(parameterIndex: Int): Date
  def getTime(parameterIndex: Int): Time
  def getTimestamp(parameterIndex: Int): Timestamp
  def getObject(parameterIndex: Int): AnyRef
  def getBigDecimal(parameterIndex: Int): java.math.BigDecimal
  def getRef(parameterIndex: Int): Ref
  def getBlob(parameterIndex: Int): Blob
  def getClob(parameterIndex: Int): Clob
  def getArray(parameterIndex: Int): Array
  def getString(parameterName: String): String
  def getBoolean(parameterName: String): Boolean
  def getByte(parameterName: String): Byte
  def getShort(parameterName: String): Short
  def getInt(parameterName: String): Int
  def getLong(parameterName: String): Long
  def getFloat(parameterName: String): Float
  def getDouble(parameterName: String): Double
  def getBytes(parameterName: String): scala.Array[Byte]
  def getDate(parameterName: String): Date
  def getTime(parameterName: String): Time
  def getTimestamp(parameterName: String): Timestamp
  def getObject(parameterName: String): AnyRef
  def getBigDecimal(parameterName: String): java.math.BigDecimal
  def setString(parameterName: String, x: String): Unit
  def setInt(parameterName: String, x: Int): Unit
  def setLong(parameterName: String, x: Long): Unit
  def setFloat(parameterName: String, x: Float): Unit
  def setDouble(parameterName: String, x: Double): Unit
  def setBoolean(parameterName: String, x: Boolean): Unit
  def setByte(parameterName: String, x: Byte): Unit
  def setShort(parameterName: String, x: Short): Unit
  def setBytes(parameterName: String, x: scala.Array[Byte]): Unit
  def setNull(parameterName: String, sqlType: Int): Unit
  def setObject(
      parameterName: String,
      x: AnyRef,
      targetSqlType: Int,
      scale: Int
  ): Unit
  def setObject(parameterName: String, x: AnyRef, targetSqlType: Int): Unit
  def setObject(parameterName: String, x: AnyRef): Unit
}
