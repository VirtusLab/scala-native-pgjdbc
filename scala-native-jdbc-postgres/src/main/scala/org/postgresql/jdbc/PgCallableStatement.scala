/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.util.internal.Nullness.castNonNull

import org.postgresql.Driver
import org.postgresql.core.ParameterList
import org.postgresql.core.Query
import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.io.InputStream
import java.io.Reader
import java.math.BigDecimal
import java.net.URL
import java.sql.{Array => SqlArray}
import java.sql.Blob
import java.sql.CallableStatement
import java.sql.Clob
import java.sql.Date
import java.sql.NClob
import java.sql.Ref
import java.sql.ResultSet
import java.sql.RowId
import java.sql.SQLException
import java.sql.SQLType
import java.sql.SQLXML
import java.sql.Time
import java.sql.Timestamp
import java.sql.Types
import java.util.Calendar
import java.util.{Map => JMap}

// Java: the class and its constructor are package-private.
class PgCallableStatement private[jdbc] (
    connection: PgConnection,
    sql: String,
    rsType: Int,
    rsConcurrency: Int,
    rsHoldability: Int
) extends PgPreparedStatement(
      connection,
      connection.borrowCallableQuery(sql),
      rsType,
      rsConcurrency,
      rsHoldability
    )
    with CallableStatement {
  // Used by the callablestatement style methods
  private val isFunction: Boolean = preparedQuery.isFunction
  // functionReturnType contains the user supplied value to check
  // testReturn contains a modified version to make it easier to
  // check the getXXX methods..
  private var functionReturnType: Array[Int] | Null = null
  private var testReturn: Array[Int] | Null = null
  // returnTypeSet is true when a proper call to registerOutParameter has been made
  private var returnTypeSet: Boolean = false
  protected[jdbc] var callResult: Array[Object | Null] | Null = null
  private var lastIndex: Int = 0

  // Constructor body
  locally {
    if (this.isFunction) {
      val inParamCount = this.preparedParameters.getInParameterCount() + 1
      this.testReturn = new Array[Int](inParamCount)
      this.functionReturnType = new Array[Int](inParamCount)
    }
  }

  @throws[SQLException]
  override def executeUpdate(): Int = {
    if (isFunction) {
      executeWithFlags(0)
      return 0
    }
    super.executeUpdate()
  }

  @throws[SQLException]
  override def getObject(i: Int, map: JMap[String, Class[?]] | Null): Object | Null =
    getObjectImpl(i, map)

  @throws[SQLException]
  override def getObject(s: String, map: JMap[String, Class[?]] | Null): Object | Null =
    getObjectImpl(s, map)

  @throws[SQLException]
  override def executeWithFlags(flags: Int): Boolean = {
    val ignore = lock.obtain()
    try {
      val hasResultSet = super.executeWithFlags(flags)
      val functionReturnType = this.functionReturnType
      if (!isFunction || !returnTypeSet || functionReturnType == null) {
        return hasResultSet
      }

      // If we are executing and there are out parameters
      // callable statement function set the return data
      if (!hasResultSet) {
        throw new PSQLException(
          GT.tr("A CallableStatement was executed with nothing returned."),
          PSQLState.NO_DATA
        )
      }

      val rs: ResultSet = castNonNull(getResultSet())
      if (!rs.next()) {
        throw new PSQLException(
          GT.tr("A CallableStatement was executed with nothing returned."),
          PSQLState.NO_DATA
        )
      }

      // figure out how many columns
      val cols = rs.getMetaData().getColumnCount()

      val outParameterCount = preparedParameters.getOutParameterCount()

      if (cols != outParameterCount) {
        throw new PSQLException(
          GT.tr("A CallableStatement was executed with an invalid number of parameters"),
          PSQLState.SYNTAX_ERROR
        )
      }

      // reset last result fetched (for wasNull)
      lastIndex = 0

      // allocate enough space for all possible parameters without regard to in/out
      val callResult = new Array[Object | Null](preparedParameters.getParameterCount() + 1)
      this.callResult = callResult

      // move them into the result set
      var i = 0
      var j = 0
      while (i < cols) {
        // find the next out parameter, the assumption is that the functionReturnType
        // array will be initialized with 0 and only out parameters will have values
        // other than 0. 0 is the value for java.sql.Types.NULL, which should not
        // conflict
        while (j < functionReturnType.length && functionReturnType(j) == 0) {
          j += 1
        }

        callResult(j) = rs.getObject(i + 1)
        val columnType = rs.getMetaData().getColumnType(i + 1)

        if (columnType != functionReturnType(j)) {
          // this is here for the sole purpose of passing the cts
          if (columnType == Types.DOUBLE && functionReturnType(j) == Types.REAL) {
            // return it as a float
            val result = callResult(j)
            if (result != null) {
              callResult(j) = java.lang.Float.valueOf(result.asInstanceOf[java.lang.Double].floatValue())
            }
          } else if (columnType == Types.REF_CURSOR && functionReturnType(j) == Types.OTHER) {
            // For backwards compatibility reasons we support that ref cursors can be
            // registered with both Types.OTHER and Types.REF_CURSOR so we allow
            // this specific mismatch
          } else {
            throw new PSQLException(
              GT.tr(
                "A CallableStatement function was executed and the out parameter {0} was of type {1} however type {2} was registered.",
                Integer.valueOf(i + 1),
                "java.sql.Types=" + columnType,
                "java.sql.Types=" + functionReturnType(j)
              ),
              PSQLState.DATA_TYPE_MISMATCH
            )
          }
        }

        i += 1
        j += 1
      }
      rs.close()
      result = null
    } finally ignore.close()
    false
  }

  /** {@inheritDoc}
    *
    * <p>Before executing a stored procedure call you must explicitly call registerOutParameter to
    * register the java.sql.Type of each out parameter.</p>
    *
    * <p>Note: When reading the value of an out parameter, you must use the getXXX method whose Java
    * type XXX corresponds to the parameter's registered SQL type.</p>
    *
    * <p>ONLY 1 RETURN PARAMETER if {?= call ..} syntax is used</p>
    *
    * @param parameterIndex the first parameter is 1, the second is 2,...
    * @param sqlType SQL type code defined by java.sql.Types; for parameters of type Numeric or
    *        Decimal use the version of registerOutParameter that accepts a scale value
    * @throws SQLException if a database-access error occurs.
    */
  @throws[SQLException]
  override def registerOutParameter(parameterIndex: Int, sqlType0: Int): Unit = {
    var sqlType = sqlType0
    checkClosed()
    sqlType match {
      case Types.TINYINT =>
        // we don't have a TINYINT type use SMALLINT
        sqlType = Types.SMALLINT
      case Types.LONGVARCHAR =>
        sqlType = Types.VARCHAR
      case Types.DECIMAL =>
        sqlType = Types.NUMERIC
      case Types.FLOAT =>
        // float is the same as double
        sqlType = Types.DOUBLE
      case Types.VARBINARY | Types.LONGVARBINARY =>
        sqlType = Types.BINARY
      case Types.BOOLEAN =>
        sqlType = Types.BIT
      case _ =>
    }
    val functionReturnType = this.functionReturnType
    val testReturn = this.testReturn
    if (!isFunction || functionReturnType == null || testReturn == null) {
      throw new PSQLException(
        GT.tr(
          "This statement does not declare an OUT parameter.  Use '{' ?= call ... '}' to declare one."
        ),
        PSQLState.STATEMENT_NOT_ALLOWED_IN_FUNCTION_CALL
      )
    }

    preparedParameters.registerOutParameter(parameterIndex, sqlType)
    // functionReturnType contains the user supplied value to check
    // testReturn contains a modified version to make it easier to
    // check the getXXX methods..
    functionReturnType(parameterIndex - 1) = sqlType
    testReturn(parameterIndex - 1) = sqlType

    if (
      functionReturnType(parameterIndex - 1) == Types.CHAR
      || functionReturnType(parameterIndex - 1) == Types.LONGVARCHAR
    ) {
      testReturn(parameterIndex - 1) = Types.VARCHAR
    } else if (functionReturnType(parameterIndex - 1) == Types.FLOAT) {
      testReturn(parameterIndex - 1) = Types.REAL // changes to streamline later error checking
    }
    returnTypeSet = true
  }

  @throws[SQLException]
  override def wasNull(): Boolean = {
    if (lastIndex == 0 || callResult == null) {
      throw new PSQLException(
        GT.tr("wasNull cannot be call before fetching a result."),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }

    // check to see if the last access threw an exception
    callResult.nn(lastIndex - 1) == null
  }

  @throws[SQLException]
  override def getString(parameterIndex: Int): String | Null = {
    val result = checkIndex(parameterIndex, Types.VARCHAR, "String")
    result.asInstanceOf[String | Null]
  }

  @throws[SQLException]
  override def getBoolean(parameterIndex: Int): Boolean = {
    val result = checkIndex(parameterIndex, Types.BIT, "Boolean")
    if (result == null) {
      return false
    }
    BooleanTypeUtil.castToBoolean(result)
  }

  @throws[SQLException]
  override def getByte(parameterIndex: Int): Byte = {
    // fake tiny int with smallint
    val result = checkIndex(parameterIndex, Types.SMALLINT, "Byte")

    if (result == null) {
      return 0
    }

    result.asInstanceOf[Integer].byteValue()
  }

  @throws[SQLException]
  override def getShort(parameterIndex: Int): Short = {
    val result = checkIndex(parameterIndex, Types.SMALLINT, "Short")
    if (result == null) {
      return 0
    }
    result.asInstanceOf[Integer].shortValue()
  }

  @throws[SQLException]
  override def getInt(parameterIndex: Int): Int = {
    val result = checkIndex(parameterIndex, Types.INTEGER, "Int")
    if (result == null) {
      return 0
    }

    result.asInstanceOf[Integer].intValue()
  }

  @throws[SQLException]
  override def getLong(parameterIndex: Int): Long = {
    val result = checkIndex(parameterIndex, Types.BIGINT, "Long")
    if (result == null) {
      return 0
    }

    result.asInstanceOf[java.lang.Long].longValue()
  }

  @throws[SQLException]
  override def getFloat(parameterIndex: Int): Float = {
    val result = checkIndex(parameterIndex, Types.REAL, "Float")
    if (result == null) {
      return 0
    }

    result.asInstanceOf[java.lang.Float].floatValue()
  }

  @throws[SQLException]
  override def getDouble(parameterIndex: Int): Double = {
    val result = checkIndex(parameterIndex, Types.DOUBLE, "Double")
    if (result == null) {
      return 0
    }

    result.asInstanceOf[java.lang.Double].doubleValue()
  }

  @throws[SQLException]
  override def getBigDecimal(parameterIndex: Int, scale: Int): BigDecimal | Null = {
    val result = checkIndex(parameterIndex, Types.NUMERIC, "BigDecimal")
    result.asInstanceOf[BigDecimal | Null]
  }

  @throws[SQLException]
  override def getBytes(parameterIndex: Int): Array[Byte] | Null = {
    val result = checkIndex(parameterIndex, Types.VARBINARY, Types.BINARY, "Bytes")
    result.asInstanceOf[Array[Byte] | Null]
  }

  @throws[SQLException]
  override def getDate(parameterIndex: Int): Date | Null = {
    val result = checkIndex(parameterIndex, Types.DATE, "Date")
    result.asInstanceOf[Date | Null]
  }

  @throws[SQLException]
  override def getTime(parameterIndex: Int): Time | Null = {
    val result = checkIndex(parameterIndex, Types.TIME, "Time")
    result.asInstanceOf[Time | Null]
  }

  @throws[SQLException]
  override def getTimestamp(parameterIndex: Int): Timestamp | Null = {
    val result = checkIndex(parameterIndex, Types.TIMESTAMP, "Timestamp")
    result.asInstanceOf[Timestamp | Null]
  }

  @throws[SQLException]
  override def getObject(parameterIndex: Int): Object | Null =
    getCallResult(parameterIndex)

  /** helperfunction for the getXXX calls to check isFunction and index == 1 Compare BOTH type fields
    * against the return type.
    *
    * @param parameterIndex parameter index (1-based)
    * @param type1 type 1
    * @param type2 type 2
    * @param getName getter name
    * @throws SQLException if something goes wrong
    */
  @throws[SQLException]
  protected def checkIndex(parameterIndex: Int, type1: Int, type2: Int, getName: String): Object | Null = {
    val result = getCallResult(parameterIndex)
    val testReturn = if (this.testReturn != null) this.testReturn.nn(parameterIndex - 1) else -1
    if (type1 != testReturn && type2 != testReturn) {
      throw new PSQLException(
        GT.tr(
          "Parameter of type {0} was registered, but call to get{1} (sqltype={2}) was made.",
          "java.sql.Types=" + testReturn,
          getName,
          "java.sql.Types=" + type1
        ),
        PSQLState.MOST_SPECIFIC_TYPE_DOES_NOT_MATCH
      )
    }
    result
  }

  /** Helper function for the getXXX calls to check isFunction and index == 1.
    *
    * @param parameterIndex parameter index (1-based)
    * @param type type
    * @param getName getter name
    * @throws SQLException if given index is not valid
    */
  @throws[SQLException]
  protected def checkIndex(parameterIndex: Int, `type`: Int, getName: String): Object | Null = {
    val result = getCallResult(parameterIndex)
    val testReturn = if (this.testReturn != null) this.testReturn.nn(parameterIndex - 1) else -1
    if (`type` != testReturn) {
      throw new PSQLException(
        GT.tr(
          "Parameter of type {0} was registered, but call to get{1} (sqltype={2}) was made.",
          "java.sql.Types=" + testReturn,
          getName,
          "java.sql.Types=" + `type`
        ),
        PSQLState.MOST_SPECIFIC_TYPE_DOES_NOT_MATCH
      )
    }
    result
  }

  @throws[SQLException]
  private def getCallResult(parameterIndex: Int): Object | Null = {
    checkClosed()

    if (!isFunction) {
      throw new PSQLException(
        GT.tr(
          "A CallableStatement was declared, but no call to registerOutParameter(1, <some type>) was made."
        ),
        PSQLState.STATEMENT_NOT_ALLOWED_IN_FUNCTION_CALL
      )
    }

    if (!returnTypeSet) {
      throw new PSQLException(
        GT.tr("No function outputs were registered."),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }

    val callResult = this.callResult
    if (callResult == null) {
      throw new PSQLException(
        GT.tr("Results cannot be retrieved from a CallableStatement before it is executed."),
        PSQLState.NO_DATA
      )
    }

    lastIndex = parameterIndex
    callResult(parameterIndex - 1)
  }

  override protected[jdbc] def createBatchHandler(
      queries: Array[Query],
      parameterLists: Array[ParameterList | Null]
  ): BatchResultHandler =
    new CallableBatchResultHandler(this, queries, parameterLists)

  @throws[SQLException]
  override def getArray(i: Int): SqlArray | Null = {
    val result = checkIndex(i, Types.ARRAY, "Array")
    result.asInstanceOf[SqlArray | Null]
  }

  @throws[SQLException]
  override def getBigDecimal(parameterIndex: Int): BigDecimal | Null = {
    val result = checkIndex(parameterIndex, Types.NUMERIC, "BigDecimal")
    result.asInstanceOf[BigDecimal | Null]
  }

  @throws[SQLException]
  override def getBlob(i: Int): Blob | Null =
    throw Driver.notImplemented(this.getClass(), "getBlob(int)")

  @throws[SQLException]
  override def getClob(i: Int): Clob | Null =
    throw Driver.notImplemented(this.getClass(), "getClob(int)")

  @throws[SQLException]
  def getObjectImpl(i: Int, map: JMap[String, Class[?]] | Null): Object | Null = {
    if (map == null || map.nn.isEmpty()) {
      return getObject(i)
    }
    throw Driver.notImplemented(this.getClass(), "getObjectImpl(int,Map)")
  }

  @throws[SQLException]
  override def getRef(i: Int): Ref | Null =
    throw Driver.notImplemented(this.getClass(), "getRef(int)")

  @throws[SQLException]
  override def getDate(i: Int, cal: Calendar | Null): Date | Null = {
    val result = checkIndex(i, Types.DATE, "Date")

    if (result == null) {
      return null
    }

    getTimestampUtils().toDate(cal, result.toString())
  }

  @throws[SQLException]
  override def getTime(i: Int, cal: Calendar | Null): Time | Null = {
    val result = checkIndex(i, Types.TIME, "Time")

    if (result == null) {
      return null
    }

    getTimestampUtils().toTime(cal, result.toString())
  }

  @throws[SQLException]
  override def getTimestamp(i: Int, cal: Calendar | Null): Timestamp | Null = {
    val result = checkIndex(i, Types.TIMESTAMP, "Timestamp")

    if (result == null) {
      return null
    }

    getTimestampUtils().toTimestamp(cal, result.toString())
  }

  @throws[SQLException]
  override def registerOutParameter(parameterIndex: Int, sqlType: Int, typeName: String): Unit =
    throw Driver.notImplemented(this.getClass(), "registerOutParameter(int,int,String)")

  @throws[SQLException]
  override def setObject(parameterName: String, x: Object | Null, targetSqlType: SQLType, scaleOrLength: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "setObject")

  @throws[SQLException]
  override def setObject(parameterName: String, x: Object | Null, targetSqlType: SQLType): Unit =
    throw Driver.notImplemented(this.getClass(), "setObject")

  @throws[SQLException]
  override def registerOutParameter(parameterIndex: Int, sqlType: SQLType): Unit =
    throw Driver.notImplemented(this.getClass(), "registerOutParameter")

  @throws[SQLException]
  override def registerOutParameter(parameterIndex: Int, sqlType: SQLType, scale: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "registerOutParameter")

  @throws[SQLException]
  override def registerOutParameter(parameterIndex: Int, sqlType: SQLType, typeName: String): Unit =
    throw Driver.notImplemented(this.getClass(), "registerOutParameter")

  @throws[SQLException]
  override def registerOutParameter(parameterName: String, sqlType: SQLType): Unit =
    throw Driver.notImplemented(this.getClass(), "registerOutParameter")

  @throws[SQLException]
  override def registerOutParameter(parameterName: String, sqlType: SQLType, scale: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "registerOutParameter")

  @throws[SQLException]
  override def registerOutParameter(parameterName: String, sqlType: SQLType, typeName: String): Unit =
    throw Driver.notImplemented(this.getClass(), "registerOutParameter")

  @throws[SQLException]
  override def getRowId(parameterIndex: Int): RowId | Null =
    throw Driver.notImplemented(this.getClass(), "getRowId(int)")

  @throws[SQLException]
  override def getRowId(parameterName: String): RowId | Null =
    throw Driver.notImplemented(this.getClass(), "getRowId(String)")

  @throws[SQLException]
  override def setRowId(parameterName: String, x: RowId | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setRowId(String, RowId)")

  @throws[SQLException]
  override def setNString(parameterName: String, value: String | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setNString(String, String)")

  @throws[SQLException]
  override def setNCharacterStream(parameterName: String, value: Reader | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setNCharacterStream(String, Reader, long)")

  @throws[SQLException]
  override def setNCharacterStream(parameterName: String, value: Reader | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setNCharacterStream(String, Reader)")

  @throws[SQLException]
  override def setCharacterStream(parameterName: String, value: Reader | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setCharacterStream(String, Reader, long)")

  @throws[SQLException]
  override def setCharacterStream(parameterName: String, value: Reader | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setCharacterStream(String, Reader)")

  @throws[SQLException]
  override def setBinaryStream(parameterName: String, value: InputStream | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setBinaryStream(String, InputStream, long)")

  @throws[SQLException]
  override def setBinaryStream(parameterName: String, value: InputStream | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setBinaryStream(String, InputStream)")

  @throws[SQLException]
  override def setAsciiStream(parameterName: String, value: InputStream | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setAsciiStream(String, InputStream, long)")

  @throws[SQLException]
  override def setAsciiStream(parameterName: String, value: InputStream | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setAsciiStream(String, InputStream)")

  @throws[SQLException]
  override def setNClob(parameterName: String, value: NClob | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setNClob(String, NClob)")

  @throws[SQLException]
  override def setClob(parameterName: String, reader: Reader | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setClob(String, Reader, long)")

  @throws[SQLException]
  override def setClob(parameterName: String, reader: Reader | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setClob(String, Reader)")

  @throws[SQLException]
  override def setBlob(parameterName: String, inputStream: InputStream | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setBlob(String, InputStream, long)")

  @throws[SQLException]
  override def setBlob(parameterName: String, inputStream: InputStream | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setBlob(String, InputStream)")

  @throws[SQLException]
  override def setBlob(parameterName: String, x: Blob | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setBlob(String, Blob)")

  @throws[SQLException]
  override def setClob(parameterName: String, x: Clob | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setClob(String, Clob)")

  @throws[SQLException]
  override def setNClob(parameterName: String, reader: Reader | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setNClob(String, Reader, long)")

  @throws[SQLException]
  override def setNClob(parameterName: String, reader: Reader | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setNClob(String, Reader)")

  @throws[SQLException]
  override def getNClob(parameterIndex: Int): NClob | Null =
    throw Driver.notImplemented(this.getClass(), "getNClob(int)")

  @throws[SQLException]
  override def getNClob(parameterName: String): NClob | Null =
    throw Driver.notImplemented(this.getClass(), "getNClob(String)")

  @throws[SQLException]
  override def setSQLXML(parameterName: String, xmlObject: SQLXML | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setSQLXML(String, SQLXML)")

  @throws[SQLException]
  override def getSQLXML(parameterIndex: Int): SQLXML | Null = {
    val result = checkIndex(parameterIndex, Types.SQLXML, "SQLXML")
    result.asInstanceOf[SQLXML | Null]
  }

  @throws[SQLException]
  override def getSQLXML(parameterIndex: String): SQLXML | Null =
    throw Driver.notImplemented(this.getClass(), "getSQLXML(String)")

  @throws[SQLException]
  override def getNString(parameterIndex: Int): String =
    throw Driver.notImplemented(this.getClass(), "getNString(int)")

  @throws[SQLException]
  override def getNString(parameterName: String): String | Null =
    throw Driver.notImplemented(this.getClass(), "getNString(String)")

  @throws[SQLException]
  override def getNCharacterStream(parameterIndex: Int): Reader | Null =
    throw Driver.notImplemented(this.getClass(), "getNCharacterStream(int)")

  @throws[SQLException]
  override def getNCharacterStream(parameterName: String): Reader | Null =
    throw Driver.notImplemented(this.getClass(), "getNCharacterStream(String)")

  @throws[SQLException]
  override def getCharacterStream(parameterIndex: Int): Reader | Null =
    throw Driver.notImplemented(this.getClass(), "getCharacterStream(int)")

  @throws[SQLException]
  override def getCharacterStream(parameterName: String): Reader | Null =
    throw Driver.notImplemented(this.getClass(), "getCharacterStream(String)")

  @throws[SQLException]
  override def getObject[T](parameterIndex: Int, `type`: Class[T]): T = {
    if (`type` == classOf[ResultSet]) {
      return `type`.cast(getObject(parameterIndex))
    }
    throw new PSQLException(
      GT.tr("Unsupported type conversion to {1}.", `type`),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }

  @throws[SQLException]
  override def getObject[T](parameterName: String, `type`: Class[T]): T =
    throw Driver.notImplemented(this.getClass(), "getObject(String, Class<T>)")

  @throws[SQLException]
  override def registerOutParameter(parameterName: String, sqlType: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "registerOutParameter(String,int)")

  @throws[SQLException]
  override def registerOutParameter(parameterName: String, sqlType: Int, scale: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "registerOutParameter(String,int,int)")

  @throws[SQLException]
  override def registerOutParameter(parameterName: String, sqlType: Int, typeName: String): Unit =
    throw Driver.notImplemented(this.getClass(), "registerOutParameter(String,int,String)")

  @throws[SQLException]
  override def getURL(parameterIndex: Int): URL | Null =
    throw Driver.notImplemented(this.getClass(), "getURL(String)")

  @throws[SQLException]
  override def setURL(parameterName: String, `val`: URL | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setURL(String,URL)")

  @throws[SQLException]
  override def setNull(parameterName: String, sqlType: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "setNull(String,int)")

  @throws[SQLException]
  override def setBoolean(parameterName: String, x: Boolean): Unit =
    throw Driver.notImplemented(this.getClass(), "setBoolean(String,boolean)")

  @throws[SQLException]
  override def setByte(parameterName: String, x: Byte): Unit =
    throw Driver.notImplemented(this.getClass(), "setByte(String,byte)")

  @throws[SQLException]
  override def setShort(parameterName: String, x: Short): Unit =
    throw Driver.notImplemented(this.getClass(), "setShort(String,short)")

  @throws[SQLException]
  override def setInt(parameterName: String, x: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "setInt(String,int)")

  @throws[SQLException]
  override def setLong(parameterName: String, x: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setLong(String,long)")

  @throws[SQLException]
  override def setFloat(parameterName: String, x: Float): Unit =
    throw Driver.notImplemented(this.getClass(), "setFloat(String,float)")

  @throws[SQLException]
  override def setDouble(parameterName: String, x: Double): Unit =
    throw Driver.notImplemented(this.getClass(), "setDouble(String,double)")

  @throws[SQLException]
  override def setBigDecimal(parameterName: String, x: BigDecimal | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setBigDecimal(String,BigDecimal)")

  @throws[SQLException]
  override def setString(parameterName: String, x: String | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setString(String,String)")

  @throws[SQLException]
  override def setBytes(parameterName: String, x: Array[Byte] | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setBytes(String,byte)")

  @throws[SQLException]
  override def setDate(parameterName: String, x: Date | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setDate(String,Date)")

  @throws[SQLException]
  override def setTime(parameterName: String, x: Time | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setTime(String,Time)")

  @throws[SQLException]
  override def setTimestamp(parameterName: String, x: Timestamp | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setTimestamp(String,Timestamp)")

  @throws[SQLException]
  override def setAsciiStream(parameterName: String, x: InputStream | Null, length: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "setAsciiStream(String,InputStream,int)")

  @throws[SQLException]
  override def setBinaryStream(parameterName: String, x: InputStream | Null, length: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "setBinaryStream(String,InputStream,int)")

  @throws[SQLException]
  override def setObject(parameterName: String, x: Object | Null, targetSqlType: Int, scale: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "setObject(String,Object,int,int)")

  @throws[SQLException]
  override def setObject(parameterName: String, x: Object | Null, targetSqlType: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "setObject(String,Object,int)")

  @throws[SQLException]
  override def setObject(parameterName: String, x: Object | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setObject(String,Object)")

  @throws[SQLException]
  override def setCharacterStream(parameterName: String, reader: Reader | Null, length: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "setCharacterStream(String,Reader,int)")

  @throws[SQLException]
  override def setDate(parameterName: String, x: Date | Null, cal: Calendar | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setDate(String,Date,Calendar)")

  @throws[SQLException]
  override def setTime(parameterName: String, x: Time | Null, cal: Calendar | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setTime(String,Time,Calendar)")

  @throws[SQLException]
  override def setTimestamp(parameterName: String, x: Timestamp | Null, cal: Calendar | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setTimestamp(String,Timestamp,Calendar)")

  @throws[SQLException]
  override def setNull(parameterName: String, sqlType: Int, typeName: String): Unit =
    throw Driver.notImplemented(this.getClass(), "setNull(String,int,String)")

  @throws[SQLException]
  override def getString(parameterName: String): String | Null =
    throw Driver.notImplemented(this.getClass(), "getString(String)")

  @throws[SQLException]
  override def getBoolean(parameterName: String): Boolean =
    throw Driver.notImplemented(this.getClass(), "getBoolean(String)")

  @throws[SQLException]
  override def getByte(parameterName: String): Byte =
    throw Driver.notImplemented(this.getClass(), "getByte(String)")

  @throws[SQLException]
  override def getShort(parameterName: String): Short =
    throw Driver.notImplemented(this.getClass(), "getShort(String)")

  @throws[SQLException]
  override def getInt(parameterName: String): Int =
    throw Driver.notImplemented(this.getClass(), "getInt(String)")

  @throws[SQLException]
  override def getLong(parameterName: String): Long =
    throw Driver.notImplemented(this.getClass(), "getLong(String)")

  @throws[SQLException]
  override def getFloat(parameterName: String): Float =
    throw Driver.notImplemented(this.getClass(), "getFloat(String)")

  @throws[SQLException]
  override def getDouble(parameterName: String): Double =
    throw Driver.notImplemented(this.getClass(), "getDouble(String)")

  @throws[SQLException]
  override def getBytes(parameterName: String): Array[Byte] | Null =
    throw Driver.notImplemented(this.getClass(), "getBytes(String)")

  @throws[SQLException]
  override def getDate(parameterName: String): Date | Null =
    throw Driver.notImplemented(this.getClass(), "getDate(String)")

  @throws[SQLException]
  override def getTime(parameterName: String): Time =
    throw Driver.notImplemented(this.getClass(), "getTime(String)")

  @throws[SQLException]
  override def getTimestamp(parameterName: String): Timestamp | Null =
    throw Driver.notImplemented(this.getClass(), "getTimestamp(String)")

  @throws[SQLException]
  override def getObject(parameterName: String): Object | Null =
    throw Driver.notImplemented(this.getClass(), "getObject(String)")

  @throws[SQLException]
  override def getBigDecimal(parameterName: String): BigDecimal | Null =
    throw Driver.notImplemented(this.getClass(), "getBigDecimal(String)")

  @throws[SQLException]
  def getObjectImpl(parameterName: String, map: JMap[String, Class[?]] | Null): Object | Null =
    throw Driver.notImplemented(this.getClass(), "getObject(String,Map)")

  @throws[SQLException]
  override def getRef(parameterName: String): Ref | Null =
    throw Driver.notImplemented(this.getClass(), "getRef(String)")

  @throws[SQLException]
  override def getBlob(parameterName: String): Blob | Null =
    throw Driver.notImplemented(this.getClass(), "getBlob(String)")

  @throws[SQLException]
  override def getClob(parameterName: String): Clob | Null =
    throw Driver.notImplemented(this.getClass(), "getClob(String)")

  @throws[SQLException]
  override def getArray(parameterName: String): SqlArray | Null =
    throw Driver.notImplemented(this.getClass(), "getArray(String)")

  @throws[SQLException]
  override def getDate(parameterName: String, cal: Calendar | Null): Date | Null =
    throw Driver.notImplemented(this.getClass(), "getDate(String,Calendar)")

  @throws[SQLException]
  override def getTime(parameterName: String, cal: Calendar | Null): Time | Null =
    throw Driver.notImplemented(this.getClass(), "getTime(String,Calendar)")

  @throws[SQLException]
  override def getTimestamp(parameterName: String, cal: Calendar | Null): Timestamp | Null =
    throw Driver.notImplemented(this.getClass(), "getTimestamp(String,Calendar)")

  @throws[SQLException]
  override def getURL(parameterName: String): URL | Null =
    throw Driver.notImplemented(this.getClass(), "getURL(String)")

  @throws[SQLException]
  override def registerOutParameter(parameterIndex: Int, sqlType: Int, scale: Int): Unit = {
    // ignore scale for now
    registerOutParameter(parameterIndex, sqlType)
  }
}
