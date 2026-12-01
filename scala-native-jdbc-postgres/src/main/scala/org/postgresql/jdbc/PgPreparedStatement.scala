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
import org.postgresql.core.BaseConnection
import org.postgresql.core.CachedQuery
import org.postgresql.core.Oid
import org.postgresql.core.ParameterList
import org.postgresql.core.Query
import org.postgresql.core.QueryExecutor
import org.postgresql.core.ServerVersion
import org.postgresql.core.TypeInfo
import org.postgresql.core.v3.BatchedQuery
import org.postgresql.largeobject.LargeObject
import org.postgresql.largeobject.LargeObjectManager
import org.postgresql.util.ByteConverter
import org.postgresql.util.ByteStreamWriter
import org.postgresql.util.GT
import org.postgresql.util.HStoreConverter
import org.postgresql.util.PGBinaryObject
import org.postgresql.util.PGTime
import org.postgresql.util.PGTimestamp
import org.postgresql.util.PGobject
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState
import org.postgresql.util.ReaderInputStream

import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.Reader
import java.io.UnsupportedEncodingException
import java.io.Writer
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.net.URL
import java.nio.charset.Charset
import java.sql.{Array => SqlArray}
import java.sql.Blob
import java.sql.Clob
import java.sql.Date
import java.sql.NClob
import java.sql.ParameterMetaData
import java.sql.PreparedStatement
import java.sql.Ref
import java.sql.ResultSet
import java.sql.ResultSetMetaData
import java.sql.RowId
import java.sql.SQLException
import java.sql.SQLFeatureNotSupportedException
import java.sql.SQLType
import java.sql.SQLXML
import java.sql.Time
import java.sql.Timestamp
import java.sql.Types
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.OffsetTime
import java.util.ArrayList
import java.util.Calendar
import java.util.{List => JList}
import java.util.{Map => JMap}
import java.util.StringJoiner
import java.util.TimeZone
import java.util.UUID

// Java: the class and its constructors are package-private.
class PgPreparedStatement private[jdbc] (
    connection: PgConnection,
    query: CachedQuery,
    rsType: Int,
    rsConcurrency: Int,
    rsHoldability: Int
) extends PgStatement(connection, rsType, rsConcurrency, rsHoldability)
    with PreparedStatement {
  import PgPreparedStatement._

  protected[jdbc] val preparedQuery: CachedQuery = query // Query fragments for prepared statement.
  protected[jdbc] val preparedParameters: ParameterList =
    this.preparedQuery.query.createParameterList() // Parameter values for prepared statement.

  // Scala Native: pgjdbc's field is private; private[jdbc] lets TimezoneCachingTests read the cache
  // without reflection (Scala Native has no Class.getDeclaredField). Runtime behaviour is unchanged.
  private[jdbc] var defaultTimeZone: TimeZone | Null = null

  @throws[SQLException]
  private[jdbc] def this(
      connection: PgConnection,
      sql: String,
      rsType: Int,
      rsConcurrency: Int,
      rsHoldability: Int
  ) =
    this(connection, connection.borrowQuery(sql), rsType, rsConcurrency, rsHoldability)

  // Constructor body
  locally {
    val parameterCount = preparedParameters.getParameterCount()
    val maxSupportedParameters = maximumNumberOfParameters()
    if (parameterCount > maxSupportedParameters) {
      throw new PSQLException(
        GT.tr(
          "PreparedStatement can have at most {0} parameters. Please consider using arrays, or splitting the query in several ones, or using COPY. Given query has {1} parameters",
          Integer.valueOf(maxSupportedParameters),
          Integer.valueOf(parameterCount)
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    // TODO: this.wantsGeneratedKeysAlways = true;

    setPoolable(true) // As per JDBC spec: prepared and callable statements are poolable by
  }

  private[jdbc] final def maximumNumberOfParameters(): Int =
    if (connection.getPreferQueryMode() == PreferQueryMode.SIMPLE) Integer.MAX_VALUE else 65535

  @throws[SQLException]
  override def executeQuery(sql: String): ResultSet =
    throw new PSQLException(
      GT.tr("Can''t use query methods that take a query string on a PreparedStatement."),
      PSQLState.WRONG_OBJECT_TYPE
    )

  /** A Prepared SQL query is executed and its ResultSet is returned
    *
    * @return a ResultSet that contains the data produced by the * query - never null
    *
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def executeQuery(): ResultSet = {
    val ignore = lock.obtain()
    try {
      if (!executeWithFlags(0)) {
        throw new PSQLException(GT.tr("No results were returned by the query."), PSQLState.NO_DATA)
      }

      getSingleResultSet()
    } finally ignore.close()
  }

  @throws[SQLException]
  override def executeUpdate(sql: String): Int =
    throw new PSQLException(
      GT.tr("Can''t use query methods that take a query string on a PreparedStatement."),
      PSQLState.WRONG_OBJECT_TYPE
    )

  @throws[SQLException]
  override def executeUpdate(): Int = {
    val ignore = lock.obtain()
    try {
      executeWithFlags(QueryExecutor.QUERY_NO_RESULTS)
      checkNoResultUpdate()
      getUpdateCount()
    } finally ignore.close()
  }

  @throws[SQLException]
  override def executeLargeUpdate(): Long = {
    val ignore = lock.obtain()
    try {
      executeWithFlags(QueryExecutor.QUERY_NO_RESULTS)
      checkNoResultUpdate()
      getLargeUpdateCount()
    } finally ignore.close()
  }

  @throws[SQLException]
  override def execute(sql: String): Boolean =
    throw new PSQLException(
      GT.tr("Can''t use query methods that take a query string on a PreparedStatement."),
      PSQLState.WRONG_OBJECT_TYPE
    )

  @throws[SQLException]
  override def execute(): Boolean = {
    val ignore = lock.obtain()
    try {
      executeWithFlags(0)
    } finally ignore.close()
  }

  @throws[SQLException]
  override def executeWithFlags(flagsIn: Int): Boolean = {
    var flags = flagsIn
    try {
      val ignore = lock.obtain()
      try {
        checkClosed()

        if (connection.getPreferQueryMode() == PreferQueryMode.SIMPLE) {
          flags |= QueryExecutor.QUERY_EXECUTE_AS_SIMPLE
        }

        execute(preparedQuery, preparedParameters, flags)

        checkClosed()
        result != null && result.nn.getResultSet() != null
      } finally ignore.close()
    } finally {
      defaultTimeZone = null
    }
  }

  override protected[jdbc] def isOneShotQuery(cachedQuery0: CachedQuery | Null): Boolean = {
    var cachedQuery = cachedQuery0
    if (cachedQuery == null) {
      cachedQuery = preparedQuery
    }
    super.isOneShotQuery(cachedQuery)
  }

  @throws[SQLException]
  override def closeImpl(): Unit = {
    if (preparedQuery != null) {
      connection.asInstanceOf[PgConnection].releaseQuery(preparedQuery)
    }
  }

  @throws[SQLException]
  override def setNull(parameterIndex: Int, sqlType: Int): Unit = {
    checkClosed()

    if (parameterIndex < 1 || parameterIndex > preparedParameters.getParameterCount()) {
      throw new PSQLException(
        GT.tr(
          "The column index is out of range: {0}, number of columns: {1}.",
          Integer.valueOf(parameterIndex),
          Integer.valueOf(preparedParameters.getParameterCount())
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    val oid: Int = sqlType match {
      case Types.SQLXML =>
        Oid.XML
      case Types.INTEGER =>
        Oid.INT4
      case Types.TINYINT | Types.SMALLINT =>
        Oid.INT2
      case Types.BIGINT =>
        Oid.INT8
      case Types.REAL =>
        Oid.FLOAT4
      case Types.DOUBLE | Types.FLOAT =>
        Oid.FLOAT8
      case Types.DECIMAL | Types.NUMERIC =>
        Oid.NUMERIC
      case Types.CHAR =>
        Oid.BPCHAR
      case Types.VARCHAR | Types.LONGVARCHAR =>
        if (connection.getStringVarcharFlag()) Oid.VARCHAR else Oid.UNSPECIFIED
      case Types.DATE =>
        Oid.DATE
      case Types.TIME | Types.TIME_WITH_TIMEZONE | Types.TIMESTAMP_WITH_TIMEZONE | Types.TIMESTAMP =>
        Oid.UNSPECIFIED
      case Types.BOOLEAN | Types.BIT =>
        Oid.BOOL
      case Types.BINARY | Types.VARBINARY | Types.LONGVARBINARY =>
        Oid.BYTEA
      case Types.BLOB | Types.CLOB =>
        Oid.OID
      case Types.REF_CURSOR =>
        Oid.REF_CURSOR
      case Types.ARRAY | Types.DISTINCT | Types.STRUCT | Types.NULL | Types.OTHER =>
        Oid.UNSPECIFIED
      case _ =>
        // Bad Types value.
        throw new PSQLException(GT.tr("Unknown Types value."), PSQLState.INVALID_PARAMETER_TYPE)
    }
    preparedParameters.setNull(parameterIndex, oid)
  }

  @throws[SQLException]
  override def setBoolean(parameterIndex: Int, x: Boolean): Unit = {
    checkClosed()
    // The key words TRUE and FALSE are the preferred (SQL-compliant) usage.
    bindLiteral(parameterIndex, if (x) "TRUE" else "FALSE", Oid.BOOL)
  }

  @throws[SQLException]
  override def setByte(parameterIndex: Int, x: Byte): Unit =
    setShort(parameterIndex, x.toShort)

  @throws[SQLException]
  override def setShort(parameterIndex: Int, x: Short): Unit = {
    checkClosed()
    if (connection.binaryTransferSend(Oid.INT2)) {
      val v = new Array[Byte](2)
      ByteConverter.int2(v, 0, x.toInt)
      bindBytes(parameterIndex, v, Oid.INT2)
    } else {
      bindLiteral(parameterIndex, Integer.toString(x.toInt), Oid.INT2)
    }
  }

  @throws[SQLException]
  override def setInt(parameterIndex: Int, x: Int): Unit = {
    checkClosed()
    if (connection.binaryTransferSend(Oid.INT4)) {
      val v = new Array[Byte](4)
      ByteConverter.int4(v, 0, x)
      bindBytes(parameterIndex, v, Oid.INT4)
    } else {
      bindLiteral(parameterIndex, Integer.toString(x), Oid.INT4)
    }
  }

  @throws[SQLException]
  override def setLong(parameterIndex: Int, x: Long): Unit = {
    checkClosed()
    if (connection.binaryTransferSend(Oid.INT8)) {
      val v = new Array[Byte](8)
      ByteConverter.int8(v, 0, x)
      bindBytes(parameterIndex, v, Oid.INT8)
    } else {
      bindLiteral(parameterIndex, java.lang.Long.toString(x), Oid.INT8)
    }
  }

  @throws[SQLException]
  override def setFloat(parameterIndex: Int, x: Float): Unit = {
    checkClosed()
    if (connection.binaryTransferSend(Oid.FLOAT4)) {
      val v = new Array[Byte](4)
      ByteConverter.float4(v, 0, x)
      bindBytes(parameterIndex, v, Oid.FLOAT4)
    } else {
      bindLiteral(parameterIndex, java.lang.Float.toString(x), Oid.FLOAT8)
    }
  }

  @throws[SQLException]
  override def setDouble(parameterIndex: Int, x: Double): Unit = {
    checkClosed()
    if (connection.binaryTransferSend(Oid.FLOAT8)) {
      val v = new Array[Byte](8)
      ByteConverter.float8(v, 0, x)
      bindBytes(parameterIndex, v, Oid.FLOAT8)
    } else {
      bindLiteral(parameterIndex, java.lang.Double.toString(x), Oid.FLOAT8)
    }
  }

  @throws[SQLException]
  override def setBigDecimal(parameterIndex: Int, x: BigDecimal | Null): Unit = {
    if (x != null && connection.binaryTransferSend(Oid.NUMERIC)) {
      val bytes: Array[Byte] = ByteConverter.numeric(x.nn)
      bindBytes(parameterIndex, bytes, Oid.NUMERIC)
    } else {
      setNumber(parameterIndex, x)
    }
  }

  @throws[SQLException]
  override def setString(parameterIndex: Int, x: String | Null): Unit = {
    checkClosed()
    setString(parameterIndex, x, getStringType())
  }

  private def getStringType(): Int =
    if (connection.getStringVarcharFlag()) Oid.VARCHAR else Oid.UNSPECIFIED

  @throws[SQLException]
  protected[jdbc] def setString(parameterIndex: Int, x: String | Null, oid: Int): Unit = {
    // if the passed string is null, then set this column to null
    checkClosed()
    if (x == null) {
      preparedParameters.setNull(parameterIndex, oid)
    } else {
      bindString(parameterIndex, x.nn, oid)
    }
  }

  @throws[SQLException]
  override def setBytes(parameterIndex: Int, x: Array[Byte] | Null): Unit = {
    checkClosed()

    if (null == x) {
      setNull(parameterIndex, Types.VARBINARY)
    } else {
      // Version 7.2 supports the bytea datatype for byte arrays
      val copy = new Array[Byte](x.nn.length)
      System.arraycopy(x, 0, copy, 0, x.nn.length)
      preparedParameters.setBytea(parameterIndex, copy, 0, x.nn.length)
    }
  }

  @throws[SQLException]
  private def setByteStreamWriter(parameterIndex: Int, x: ByteStreamWriter): Unit =
    preparedParameters.setBytea(parameterIndex, x)

  @throws[SQLException]
  override def setDate(parameterIndex: Int, x: Date | Null): Unit =
    setDate(parameterIndex, x, null)

  @throws[SQLException]
  override def setTime(parameterIndex: Int, x: Time | Null): Unit =
    setTime(parameterIndex, x, null)

  @throws[SQLException]
  override def setTimestamp(parameterIndex: Int, x: Timestamp | Null): Unit =
    setTimestamp(parameterIndex, x, null)

  @throws[SQLException]
  private def setCharacterStreamPost71(
      parameterIndex: Int,
      x: InputStream | Null,
      length: Int,
      encoding: String
  ): Unit = {

    if (x == null) {
      setNull(parameterIndex, Types.VARCHAR)
      return
    }
    if (length < 0) {
      throw new PSQLException(
        GT.tr("Invalid stream length {0}.", Integer.valueOf(length)),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    // Version 7.2 supports AsciiStream for all PG text types (char, varchar, text)
    // As the spec/javadoc for this method indicate this is to be used for
    // large String values (i.e. LONGVARCHAR) PG doesn't have a separate
    // long varchar datatype, but with toast all text datatypes are capable of
    // handling very large values. Thus the implementation ends up calling
    // setString() since there is no current way to stream the value to the server
    try {
      val inStream = new InputStreamReader(x, encoding)
      val chars = new Array[Char](length)
      var charsRead = 0
      // Java: while (true) { ... break; ... break; } expressed with a loop flag.
      var loop = true
      while (loop) {
        val n = inStream.read(chars, charsRead, length - charsRead)
        if (n == -1) {
          loop = false
        } else {
          charsRead += n

          if (charsRead == length) {
            loop = false
          }
        }
      }

      setString(parameterIndex, new String(chars, 0, charsRead), Oid.VARCHAR)
    } catch {
      case uee: UnsupportedEncodingException =>
        throw new PSQLException(
          GT.tr("The JVM claims not to support the {0} encoding.", encoding),
          PSQLState.UNEXPECTED_ERROR,
          uee
        )
      case ioe: IOException =>
        throw new PSQLException(GT.tr("Provided InputStream failed."), PSQLState.UNEXPECTED_ERROR, ioe)
    }
  }

  @throws[SQLException]
  override def setAsciiStream(parameterIndex: Int, x: InputStream | Null, length: Int): Unit = {
    checkClosed()
    setCharacterStreamPost71(parameterIndex, x, length, "ASCII")
  }

  // Java: @SuppressWarnings("deprecation")
  @throws[SQLException]
  override def setUnicodeStream(parameterIndex: Int, x: InputStream | Null, length: Int): Unit = {
    checkClosed()

    setCharacterStreamPost71(parameterIndex, x, length, "UTF-8")
  }

  @throws[SQLException]
  override def setBinaryStream(parameterIndex: Int, x: InputStream | Null, length: Int): Unit = {
    // Version 7.2 supports BinaryStream for the PG bytea type
    // As the spec/javadoc for this method indicate this is to be used for
    // large binary values (i.e. LONGVARBINARY) PG doesn't have a separate
    // long binary datatype, but with toast the bytea datatype is capable of
    // handling very large values.
    setBinaryStream(parameterIndex, x, length.toLong)
  }

  @throws[SQLException]
  override def clearParameters(): Unit =
    preparedParameters.clear()

  // Helper method for setting parameters to PGobject subclasses.
  @throws[SQLException]
  private def setPGobject(parameterIndex: Int, x: PGobject): Unit = {
    val typename = x.getType()
    val oid = connection.getTypeInfo().getPGType(typename)
    if (oid == Oid.UNSPECIFIED) {
      throw new PSQLException(GT.tr("Unknown type {0}.", typename), PSQLState.INVALID_PARAMETER_TYPE)
    }

    if (x.isInstanceOf[PGBinaryObject] && connection.binaryTransferSend(oid)) {
      val binObj = x.asInstanceOf[PGBinaryObject]
      val length = binObj.lengthInBytes()
      if (length == 0) {
        preparedParameters.setNull(parameterIndex, oid)
        return
      }
      val data = new Array[Byte](length)
      binObj.toBytes(data, 0)
      bindBytes(parameterIndex, data, oid)
    } else {
      setString(parameterIndex, x.getValue(), oid)
    }
  }

  @throws[SQLException]
  private def setMap(parameterIndex: Int, x: JMap[?, ?]): Unit = {
    val oid = connection.getTypeInfo().getPGType("hstore")
    if (oid == Oid.UNSPECIFIED) {
      throw new PSQLException(GT.tr("No hstore extension installed."), PSQLState.INVALID_PARAMETER_TYPE)
    }
    if (connection.binaryTransferSend(oid)) {
      val data = HStoreConverter.toBytes(x, connection.getEncoding())
      bindBytes(parameterIndex, data, oid)
    } else {
      setString(parameterIndex, HStoreConverter.toString(x), oid)
    }
  }

  @throws[SQLException]
  private def setNumber(parameterIndex: Int, x: Number | Null): Unit = {
    checkClosed()
    if (x == null) {
      setNull(parameterIndex, Types.DECIMAL)
    } else {
      bindLiteral(parameterIndex, x.toString(), Oid.NUMERIC)
    }
  }

  @throws[SQLException]
  override def setObject(parameterIndex: Int, in: Object | Null, targetSqlType: Int, scale: Int): Unit = {
    checkClosed()

    if (in == null) {
      setNull(parameterIndex, targetSqlType)
      return
    }

    if (
      targetSqlType == Types.OTHER && in.isInstanceOf[UUID]
      && connection.haveMinimumServerVersion(ServerVersion.v8_3)
    ) {
      setUuid(parameterIndex, in.asInstanceOf[UUID])
      return
    }

    targetSqlType match {
      case Types.SQLXML =>
        if (in.isInstanceOf[SQLXML]) {
          setSQLXML(parameterIndex, in.asInstanceOf[SQLXML])
        } else {
          // pgjdbc: setSQLXML(parameterIndex, new PgSQLXML(connection, in.toString()));
          // TODO(slice: PgSQLXML): PgSQLXML is a later-slice abstract skeleton and cannot be
          // instantiated yet; restore the line above once it is ported.
          throw Driver.notImplemented(classOf[PgSQLXML], "PgSQLXML(BaseConnection, String)")
        }
      case Types.INTEGER =>
        setInt(parameterIndex, castToInt(in))
      case Types.TINYINT | Types.SMALLINT =>
        setShort(parameterIndex, castToShort(in))
      case Types.BIGINT =>
        setLong(parameterIndex, castToLong(in))
      case Types.REAL =>
        setFloat(parameterIndex, castToFloat(in))
      case Types.DOUBLE | Types.FLOAT =>
        setDouble(parameterIndex, castToDouble(in))
      case Types.DECIMAL | Types.NUMERIC =>
        setBigDecimal(parameterIndex, castToBigDecimal(in, scale))
      case Types.CHAR =>
        setString(parameterIndex, castToString(in), Oid.BPCHAR)
      case Types.VARCHAR =>
        setString(parameterIndex, castToString(in), getStringType())
      case Types.LONGVARCHAR =>
        if (in.isInstanceOf[InputStream]) {
          preparedParameters.setText(parameterIndex, in.asInstanceOf[InputStream])
        } else {
          setString(parameterIndex, castToString(in), getStringType())
        }
      case Types.DATE =>
        if (in.isInstanceOf[Date]) {
          setDate(parameterIndex, in.asInstanceOf[Date])
        } else {
          // Java: the LocalDate branch sets the value and `break`s out of the switch, skipping
          // the trailing setDate(parameterIndex, tmpd).
          if (in.isInstanceOf[java.util.Date]) {
            // TODO: should we convert it to LocalDate instead?
            val res = new Date(in.asInstanceOf[java.util.Date].getTime())
            val tmpd: Date | Null = res
            setDate(parameterIndex, tmpd)
          } else if (in.isInstanceOf[LocalDate]) {
            setDate(parameterIndex, in.asInstanceOf[LocalDate])
          } else {
            val tmpd: Date | Null = getTimestampUtils().toDate(getDefaultCalendar(), in.toString())
            setDate(parameterIndex, tmpd)
          }
        }
      case Types.TIME =>
        if (in.isInstanceOf[Time]) {
          setTime(parameterIndex, in.asInstanceOf[Time])
        } else {
          // Java: the LocalTime and OffsetTime branches `break` out of the switch, skipping the
          // trailing setTime(parameterIndex, tmpt).
          if (in.isInstanceOf[java.util.Date]) {
            // TODO: should we convert it to OffsetTime instead?
            val res = new Time(in.asInstanceOf[java.util.Date].getTime())
            val tmpt: Time | Null = res
            setTime(parameterIndex, tmpt)
          } else if (in.isInstanceOf[LocalTime]) {
            setTime(parameterIndex, in.asInstanceOf[LocalTime])
          } else if (in.isInstanceOf[OffsetTime]) {
            setTime(parameterIndex, in.asInstanceOf[OffsetTime])
          } else {
            val tmpt: Time | Null = getTimestampUtils().toTime(getDefaultCalendar(), in.toString())
            setTime(parameterIndex, tmpt)
          }
        }
      case Types.TIMESTAMP =>
        if (in.isInstanceOf[PGTimestamp]) {
          setObject(parameterIndex, in)
        } else if (in.isInstanceOf[Timestamp]) {
          setTimestamp(parameterIndex, in.asInstanceOf[Timestamp])
        } else {
          // Java: the LocalDateTime branch `break`s out of the switch, skipping the trailing
          // setTimestamp(parameterIndex, tmpts).
          if (in.isInstanceOf[java.util.Date]) {
            // TODO: should we convert it to LocalDateTime instead?
            val res = new Timestamp(in.asInstanceOf[java.util.Date].getTime())
            val tmpts: Timestamp | Null = res
            setTimestamp(parameterIndex, tmpts)
          } else if (in.isInstanceOf[LocalDateTime]) {
            setTimestamp(parameterIndex, in.asInstanceOf[LocalDateTime])
          } else {
            val connectionCharset = Charset.forName(connection.getEncoding().name())
            val tmpts: Timestamp | Null =
              getTimestampUtils().toTimestamp(getDefaultCalendar(), in.toString().getBytes(connectionCharset))
            setTimestamp(parameterIndex, tmpts)
          }
        }
      case Types.TIMESTAMP_WITH_TIMEZONE =>
        if (in.isInstanceOf[OffsetDateTime]) {
          setTimestamp(parameterIndex, in.asInstanceOf[OffsetDateTime])
        } else if (in.isInstanceOf[PGTimestamp]) {
          setObject(parameterIndex, in)
        } else {
          throw new PSQLException(
            GT.tr(
              "Cannot cast an instance of {0} to type {1}",
              in.getClass().getName(),
              "Types.TIMESTAMP_WITH_TIMEZONE"
            ),
            PSQLState.INVALID_PARAMETER_TYPE
          )
        }
      case Types.BOOLEAN | Types.BIT =>
        setBoolean(parameterIndex, BooleanTypeUtil.castToBoolean(in))
      case Types.BINARY | Types.VARBINARY | Types.LONGVARBINARY =>
        setObject(parameterIndex, in)
      case Types.BLOB =>
        if (in.isInstanceOf[Blob]) {
          setBlob(parameterIndex, in.asInstanceOf[Blob])
        } else if (in.isInstanceOf[InputStream]) {
          val oid = createBlob(in.asInstanceOf[InputStream], java.lang.Long.MAX_VALUE)
          setLong(parameterIndex, oid)
        } else {
          throw new PSQLException(
            GT.tr("Cannot cast an instance of {0} to type {1}", in.getClass().getName(), "Types.BLOB"),
            PSQLState.INVALID_PARAMETER_TYPE
          )
        }
      case Types.CLOB =>
        if (in.isInstanceOf[Clob]) {
          setClob(parameterIndex, in.asInstanceOf[Clob])
        } else {
          throw new PSQLException(
            GT.tr("Cannot cast an instance of {0} to type {1}", in.getClass().getName(), "Types.CLOB"),
            PSQLState.INVALID_PARAMETER_TYPE
          )
        }
      case Types.ARRAY =>
        if (in.isInstanceOf[SqlArray]) {
          setArray(parameterIndex, in.asInstanceOf[SqlArray])
        } else {
          try {
            setObjectArray[AnyRef](parameterIndex, in)
          } catch {
            case e: Exception =>
              throw new PSQLException(
                GT.tr("Cannot cast an instance of {0} to type {1}", in.getClass().getName(), "Types.ARRAY"),
                PSQLState.INVALID_PARAMETER_TYPE,
                e
              )
          }
        }
      case Types.DISTINCT =>
        bindString(parameterIndex, in.toString(), Oid.UNSPECIFIED)
      case Types.OTHER =>
        if (in.isInstanceOf[PGobject]) {
          setPGobject(parameterIndex, in.asInstanceOf[PGobject])
        } else if (in.isInstanceOf[JMap[?, ?]]) {
          setMap(parameterIndex, in.asInstanceOf[JMap[?, ?]])
        } else {
          bindString(parameterIndex, in.toString(), Oid.UNSPECIFIED)
        }
      case _ =>
        throw new PSQLException(
          GT.tr("Unsupported Types value: {0}", Integer.valueOf(targetSqlType)),
          PSQLState.INVALID_PARAMETER_TYPE
        )
    }
  }

  @throws[SQLException]
  private def setObjectArray[A <: AnyRef](parameterIndex: Int, in: A): Unit = {
    val arraySupport: ArrayEncoding.ArrayEncoder[A] = ArrayEncoding.getArrayEncoder(in)

    val typeInfo: TypeInfo = connection.getTypeInfo()

    var oid = arraySupport.getDefaultArrayTypeOid()

    if (
      arraySupport.supportBinaryRepresentation(oid) && connection.getPreferQueryMode() != PreferQueryMode.SIMPLE
    ) {
      bindBytes(parameterIndex, arraySupport.toBinaryRepresentation(connection, in, oid), oid)
    } else {
      // Scala Native: `getArrayType` walks the element type inferred by
      // `ArrayEncoding.componentTypeOf`; it can only be NoInfo when reference array types are erased
      // (never on the JVM). See docs/ARRAYS.md 6.4 and 6.5.
      val arrayType: ArrayEncoding.ComponentType | Null =
        if (oid == Oid.UNSPECIFIED) getArrayType(in) else null
      if (arrayType != null && arrayType.isNoInfo) {
        // Scala Native: the array has no non-null leaf at any depth, so no element class is known
        // and `getJavaArrayType` could only give UNSPECIFIED. Bind its text form as an untyped
        // literal (Oid.UNSPECIFIED), through the same call `setObject(i, string, Types.OTHER)` uses:
        // the server types it from the context, as pgjdbc does for every array in simple mode.
        // An array with zero leaves in total is sent as `{}` because PostgreSQL rejects `{{}}`; the
        // encoder's own text form stays 1:1 with pgjdbc. The delimiter is `,` since no type is
        // known: the only built-in type with another array delimiter is `box` (`;`), so an all-null
        // array bound into a `box[]` context would be parsed as one element. That edge case is
        // theoretical and deliberately not special-cased. See docs/ARRAYS.md 6.5.
        val literal: String =
          if (ArrayEncoding.countArrayLeaves(in) == 0) "{}" else arraySupport.toArrayString(',', in)
        bindString(parameterIndex, literal, Oid.UNSPECIFIED)
      } else {
        if (oid == Oid.UNSPECIFIED) {
          oid = typeInfo.getJavaArrayType(arrayType.asInstanceOf[ArrayEncoding.ComponentType].leaf.nn.getName())
          if (oid == Oid.UNSPECIFIED) {
            throw new SQLFeatureNotSupportedException()
          }
        }
        val baseOid = typeInfo.getPGArrayElement(oid)
        val baseType: String = castNonNull(typeInfo.getPGType(baseOid)).asInstanceOf[String]

        val array: SqlArray = getPGConnection().createArrayOf(baseType, in)
        this.setArray(parameterIndex, array)
      }
    }
  }

  @throws[SQLException]
  override def setObject(parameterIndex: Int, x: Object | Null, targetSqlType: Int): Unit =
    setObject(parameterIndex, x, targetSqlType, -1)

  /*
   * This stores an Object into a parameter.
   */
  @throws[SQLException]
  override def setObject(parameterIndex: Int, x: Object | Null): Unit = {
    checkClosed()
    x match {
      case null =>
        setNull(parameterIndex, Types.OTHER)
      case u: UUID if connection.haveMinimumServerVersion(ServerVersion.v8_3) =>
        setUuid(parameterIndex, u)
      case v: SQLXML =>
        setSQLXML(parameterIndex, v)
      case v: String =>
        setString(parameterIndex, v)
      case v: BigDecimal =>
        setBigDecimal(parameterIndex, v)
      case v: java.lang.Short =>
        setShort(parameterIndex, v.shortValue())
      case v: java.lang.Integer =>
        setInt(parameterIndex, v.intValue())
      case v: java.lang.Long =>
        setLong(parameterIndex, v.longValue())
      case v: java.lang.Float =>
        setFloat(parameterIndex, v.floatValue())
      case v: java.lang.Double =>
        setDouble(parameterIndex, v.doubleValue())
      case v: Array[Byte] =>
        setBytes(parameterIndex, v)
      case v: ByteStreamWriter =>
        setByteStreamWriter(parameterIndex, v)
      case v: Date =>
        setDate(parameterIndex, v)
      case v: Time =>
        setTime(parameterIndex, v)
      case v: Timestamp =>
        setTimestamp(parameterIndex, v)
      case v: java.lang.Boolean =>
        setBoolean(parameterIndex, v.booleanValue())
      case v: java.lang.Byte =>
        setByte(parameterIndex, v.byteValue())
      case v: Blob =>
        setBlob(parameterIndex, v)
      case v: Clob =>
        setClob(parameterIndex, v)
      case v: SqlArray =>
        setArray(parameterIndex, v)
      case v: PGobject =>
        setPGobject(parameterIndex, v)
      case v: java.lang.Character =>
        setString(parameterIndex, v.toString())
      case v: LocalDate =>
        setDate(parameterIndex, v)
      case v: LocalTime =>
        setTime(parameterIndex, v)
      case v: OffsetTime =>
        setTime(parameterIndex, v)
      case v: LocalDateTime =>
        setTimestamp(parameterIndex, v)
      case v: OffsetDateTime =>
        setTimestamp(parameterIndex, v)
      case v: JMap[?, ?] =>
        setMap(parameterIndex, v)
      case v: Number =>
        setNumber(parameterIndex, v)
      case v if v.getClass().isArray() =>
        try {
          setObjectArray[AnyRef](parameterIndex, v)
        } catch {
          case e: Exception =>
            throw new PSQLException(
              GT.tr("Cannot cast an instance of {0} to type {1}", v.getClass().getName(), "Types.ARRAY"),
              PSQLState.INVALID_PARAMETER_TYPE,
              e
            )
        }
      case v =>
        // Can't infer a type.
        throw new PSQLException(
          GT.tr(
            "Can''t infer the SQL type to use for an instance of {0}. Use setObject() with an explicit Types value to specify the type to use.",
            v.getClass().getName()
          ),
          PSQLState.INVALID_PARAMETER_TYPE
        )
    }
  }

  /** Returns the SQL statement with the current template values substituted.
    *
    * @return SQL statement with the current template values substituted
    */
  override def toString(): String = {
    if (preparedQuery == null) {
      return super.toString()
    }

    val batchStatements: JList[Query] | Null = this.batchStatements
    if (batchStatements == null || batchStatements.nn.isEmpty()) {
      return preparedQuery.query.toString(preparedParameters)
    }
    val batchParameters: JList[ParameterList | Null] | Null = this.batchParameters
    val sj = new StringJoiner(";\n")
    if (batchStatements.nn.size() == 1 && batchParameters != null) {
      // For rewritebatchinserts=true case, we have a single batch statement and multiple parameter rows
      val query = batchStatements.nn.get(0)
      val it = batchParameters.nn.iterator()
      while (it.hasNext()) {
        val batchParameter = it.next()
        sj.add(query.toString(batchParameter))
      }
    } else {
      var i = 0
      while (i < batchStatements.nn.size()) {
        val statement = batchStatements.nn.get(i)
        sj.add(statement.toString(if (batchParameters == null) null else batchParameters.nn.get(i)))
        i += 1
      }
    }
    sj.toString()
  }

  /** Note if s is a String it should be escaped by the caller to avoid SQL injection attacks. It is
    * not done here for efficiency reasons as most calls to this method do not require escaping as
    * the source of the string is known safe (i.e. {@code Integer.toString()})
    *
    * @param paramIndex parameter index
    * @param s value (the value should already be escaped)
    * @param oid type oid
    * @throws SQLException if something goes wrong
    */
  @throws[SQLException]
  protected[jdbc] def bindLiteral(paramIndex: Int, s: String, oid: Int): Unit =
    preparedParameters.setLiteralParameter(paramIndex, s, oid)

  @throws[SQLException]
  protected[jdbc] def bindBytes(paramIndex: Int, b: Array[Byte], oid: Int): Unit =
    preparedParameters.setBinaryParameter(paramIndex, b, oid)

  /** This version is for values that should turn into strings e.g. setString directly calls
    * bindString with no escaping; the per-protocol ParameterList does escaping as needed.
    *
    * @param paramIndex parameter index
    * @param s value
    * @param oid type oid
    * @throws SQLException if something goes wrong
    */
  @throws[SQLException]
  private def bindString(paramIndex: Int, s: String, oid: Int): Unit =
    preparedParameters.setStringParameter(paramIndex, s, oid)

  override def isUseServerPrepare(): Boolean =
    preparedQuery != null && mPrepareThreshold != 0 &&
      preparedQuery.getExecuteCount() + 1 >= mPrepareThreshold

  @throws[SQLException]
  override def addBatch(sql: String): Unit = {
    checkClosed()

    throw new PSQLException(
      GT.tr("Can''t use query methods that take a query string on a PreparedStatement."),
      PSQLState.WRONG_OBJECT_TYPE
    )
  }

  @throws[SQLException]
  override def addBatch(): Unit = {
    checkClosed()
    var batchStatements = this.batchStatements
    if (batchStatements == null) {
      batchStatements = new ArrayList[Query]()
      this.batchStatements = batchStatements
    }
    var batchParameters = this.batchParameters
    if (batchParameters == null) {
      batchParameters = new ArrayList[ParameterList | Null]()
      this.batchParameters = batchParameters
    }
    // we need to create copies of our parameters, otherwise the values can be changed
    batchParameters.nn.add(preparedParameters.copy())
    val query = preparedQuery.query
    if (!query.isInstanceOf[BatchedQuery] || batchStatements.nn.isEmpty()) {
      batchStatements.nn.add(query)
    }
  }

  @throws[SQLException]
  override def getMetaData(): ResultSetMetaData | Null = {
    checkClosed()
    var rs: ResultSet | Null = getResultSet()

    if (rs == null || rs.asInstanceOf[PgResultSet].isResultSetClosed()) {
      // OK, we haven't executed it yet, or it was closed
      // we've got to go to the backend
      // for more info. We send the full query, but just don't
      // execute it.

      val flags = QueryExecutor.QUERY_DESCRIBE_ONLY | QueryExecutor.QUERY_SUPPRESS_BEGIN
      val handler = new StatementResultHandler()
      connection.getQueryExecutor().execute(preparedQuery.query, preparedParameters, handler, 0, 0, flags)
      val wrapper = handler.getResults()
      if (wrapper != null) {
        rs = wrapper.nn.getResultSet()
      }
    }

    if (rs != null) {
      return rs.nn.getMetaData()
    }

    null
  }

  @throws[SQLException]
  override def setArray(i: Int, x: SqlArray | Null): Unit = {
    checkClosed()

    if (null == x) {
      setNull(i, Types.ARRAY)
      return
    }

    // This only works for Array implementations that return a valid array
    // literal from Array.toString(), such as the implementation we return
    // from ResultSet.getArray(). Eventually we need a proper implementation
    // here that works for any Array implementation.
    val typename = x.nn.getBaseTypeName()
    val oid = connection.getTypeInfo().getPGArrayType(typename)
    if (oid == Oid.UNSPECIFIED) {
      throw new PSQLException(GT.tr("Unknown type {0}.", typename), PSQLState.INVALID_PARAMETER_TYPE)
    }

    if (x.isInstanceOf[PgArray]) {
      val arr = x.asInstanceOf[PgArray]
      val bytes = arr.toBytes()
      if (bytes != null) {
        bindBytes(i, bytes.nn, oid)
        return
      }
    }

    setString(i, x.toString(), oid)
  }

  @throws[SQLException]
  protected[jdbc] def createBlob(inputStream: InputStream, length0: Long): Long = {
    var length = length0
    val lom: LargeObjectManager = connection.getLargeObjectAPI()
    val oid = lom.createLO()
    // Java: try (LargeObject lob = lom.open(oid); OutputStream outputStream = lob.getOutputStream())
    // { ... } catch (IOException se) { ... } -- try-with-resources expanded by hand: resources are
    // closed in reverse order, close failures are suppressed onto the primary exception, and the
    // IOException handler covers the body and both close() calls.
    try {
      val lob: LargeObject = lom.open(oid)
      var lobPrimary: Throwable | Null = null
      try {
        val outputStream: OutputStream = lob.getOutputStream()
        var osPrimary: Throwable | Null = null
        try {
          // The actual buffer size does not matter much, see benchmarks
          // https://github.com/pgjdbc/pgjdbc/pull/3044#issuecomment-1838057929
          // BlobOutputStream would gradually increase the buffer, so it will level the number of
          // database calls.
          // At the same time, inputStream.read might produce less rows than requested, so we can not
          // use a plain lob.write(buf, 0, numRead) as it might not align with 2K boundaries.
          val buf = new Array[Byte](Math.min(length, 8192L).toInt)
          var numRead = 0
          while (
            length > 0 && {
              numRead = inputStream.read(buf, 0, Math.min(buf.length.toLong, length).toInt)
              numRead >= 0
            }
          ) {
            length -= numRead
            outputStream.write(buf, 0, numRead)
          }
        } catch {
          case t: Throwable =>
            osPrimary = t
            throw t
        } finally {
          if (osPrimary != null) {
            try outputStream.close()
            catch { case s: Throwable => osPrimary.nn.addSuppressed(s) }
          } else {
            outputStream.close()
          }
        }
      } catch {
        case t: Throwable =>
          lobPrimary = t
          throw t
      } finally {
        if (lobPrimary != null) {
          try lob.close()
          catch { case s: Throwable => lobPrimary.nn.addSuppressed(s) }
        } else {
          lob.close()
        }
      }
    } catch {
      case se: IOException =>
        throw new PSQLException(
          GT.tr("Unexpected error writing large object to database."),
          PSQLState.UNEXPECTED_ERROR,
          se
        )
    }
    oid
  }

  @throws[SQLException]
  override def setBlob(i: Int, x: Blob | Null): Unit = {
    checkClosed()

    if (x == null) {
      setNull(i, Types.BLOB)
      return
    }

    // Java: try (InputStream inStream = x.getBinaryStream(); ) { ... } catch (IOException e) { ... }
    // -- try-with-resources expanded by hand (see createBlob).
    try {
      val inStream: InputStream = x.nn.getBinaryStream()
      var primary: Throwable | Null = null
      try {
        var maxLength = x.nn.length()
        if (maxLength < 0) {
          // Hibernate used to create blob instances that report -1 length, so we ignore the length
          // and assume we need to read all the data from the stream.
          // See https://github.com/pgjdbc/pgjdbc/issues/3134
          maxLength = java.lang.Long.MAX_VALUE
        }
        val oid = createBlob(inStream, maxLength)
        setLong(i, oid)
      } catch {
        case t: Throwable =>
          primary = t
          throw t
      } finally {
        if (inStream != null) {
          if (primary != null) {
            try inStream.close()
            catch { case s: Throwable => primary.nn.addSuppressed(s) }
          } else {
            inStream.close()
          }
        }
      }
    } catch {
      case e: IOException =>
        throw new PSQLException(
          GT.tr("Unexpected error when closing Blob binary stream"),
          PSQLState.UNEXPECTED_ERROR,
          e
        )
    }
  }

  @throws[SQLException]
  override def setCharacterStream(i: Int, x: Reader | Null, length: Int): Unit = {
    checkClosed()

    if (x == null) {
      setNull(i, Types.VARCHAR)
      return
    }

    if (length < 0) {
      throw new PSQLException(
        GT.tr("Invalid stream length {0}.", Integer.valueOf(length)),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    // Version 7.2 supports CharacterStream for the PG text types
    // As the spec/javadoc for this method indicate this is to be used for
    // large text values (i.e. LONGVARCHAR) PG doesn't have a separate
    // long varchar datatype, but with toast all the text datatypes are capable of
    // handling very large values. Thus the implementation ends up calling
    // setString() since there is no current way to stream the value to the server
    setString(i, readerToString(x.nn, length))
  }

  @throws[SQLException]
  override def setClob(i: Int, x: Clob | Null): Unit = {
    checkClosed()

    if (x == null) {
      setNull(i, Types.CLOB)
      return
    }

    val inStream: Reader = x.nn.getCharacterStream()
    var length = x.nn.length().toInt
    if (length < 0) {
      // See #setBlob(int, Blob)
      length = Integer.MAX_VALUE
    }
    val lom: LargeObjectManager = connection.getLargeObjectAPI()
    val oid = lom.createLO()
    val lob: LargeObject = lom.open(oid)
    val connectionCharset = Charset.forName(connection.getEncoding().name())
    val los: OutputStream = lob.getOutputStream()
    val lw: Writer = new OutputStreamWriter(los, connectionCharset)
    try {
      // could be buffered, but then the OutputStream returned by LargeObject
      // is buffered internally anyhow, so there would be no performance
      // boost gained, if anything it would be worse!
      var c = inStream.read()
      var p = 0
      while (c > -1 && p < length) {
        lw.write(c)
        c = inStream.read()
        p += 1
      }
      lw.close()
    } catch {
      case se: IOException =>
        throw new PSQLException(
          GT.tr("Unexpected error writing large object to database."),
          PSQLState.UNEXPECTED_ERROR,
          se
        )
    }
    // lob is closed by the stream so don't call lob.close()
    setLong(i, oid)
  }

  @throws[SQLException]
  override def setNull(parameterIndex: Int, t: Int, typeName: String | Null): Unit = {
    if (typeName == null) {
      setNull(parameterIndex, t)
      return
    }

    checkClosed()

    val typeInfo: TypeInfo = connection.getTypeInfo()
    val oid = typeInfo.getPGType(typeName.nn)

    preparedParameters.setNull(parameterIndex, oid)
  }

  @throws[SQLException]
  override def setRef(i: Int, x: Ref | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setRef(int,Ref)")

  @throws[SQLException]
  override def setDate(i: Int, d: Date | Null, cal0: Calendar | Null): Unit = {
    checkClosed()

    if (d == null) {
      setNull(i, Types.DATE)
      return
    }

    var cal = cal0

    if (connection.binaryTransferSend(Oid.DATE)) {
      val v = new Array[Byte](4)
      val tz: TimeZone | Null = if (cal != null) cal.nn.getTimeZone() else null
      getTimestampUtils().toBinDate(tz, v, d.nn)
      preparedParameters.setBinaryParameter(i, v, Oid.DATE)
      return
    }

    // We must use UNSPECIFIED here, or inserting a Date-with-timezone into a
    // timestamptz field does an unexpected rotation by the server's TimeZone:
    //
    // We want to interpret 2005/01/01 with calendar +0100 as
    // "local midnight in +0100", but if we go via date it interprets it
    // as local midnight in the server's timezone:

    // template1=# select '2005-01-01+0100'::timestamptz;
    // timestamptz
    // ------------------------
    // 2005-01-01 02:00:00+03
    // (1 row)

    // template1=# select '2005-01-01+0100'::date::timestamptz;
    // timestamptz
    // ------------------------
    // 2005-01-01 00:00:00+03
    // (1 row)

    if (cal == null) {
      cal = getDefaultCalendar()
    }
    bindString(i, getTimestampUtils().toString(cal, d.nn), Oid.UNSPECIFIED)
  }

  @throws[SQLException]
  override def setTime(i: Int, t: Time | Null, cal0: Calendar | Null): Unit = {
    checkClosed()

    if (t == null) {
      setNull(i, Types.TIME)
      return
    }

    var cal = cal0
    var oid = Oid.UNSPECIFIED

    // If a PGTime is used, we can define the OID explicitly.
    if (t.isInstanceOf[PGTime]) {
      val pgTime = t.asInstanceOf[PGTime]
      if (pgTime.getCalendar() == null) {
        oid = Oid.TIME
      } else {
        oid = Oid.TIMETZ
        cal = pgTime.getCalendar()
      }
    }

    if (cal == null) {
      cal = getDefaultCalendar()
    }
    bindString(i, getTimestampUtils().toString(cal, t.nn), oid)
  }

  @throws[SQLException]
  override def setTimestamp(i: Int, t: Timestamp | Null, cal0: Calendar | Null): Unit = {
    checkClosed()

    if (t == null) {
      setNull(i, Types.TIMESTAMP)
      return
    }

    var cal = cal0
    var oid = Oid.UNSPECIFIED

    // Use UNSPECIFIED as a compromise to get both TIMESTAMP and TIMESTAMPTZ working.
    // This is because you get this in a +1300 timezone:
    //
    // template1=# select '2005-01-01 15:00:00 +1000'::timestamptz;
    // timestamptz
    // ------------------------
    // 2005-01-01 18:00:00+13
    // (1 row)

    // template1=# select '2005-01-01 15:00:00 +1000'::timestamp;
    // timestamp
    // ---------------------
    // 2005-01-01 15:00:00
    // (1 row)

    // template1=# select '2005-01-01 15:00:00 +1000'::timestamptz::timestamp;
    // timestamp
    // ---------------------
    // 2005-01-01 18:00:00
    // (1 row)

    // So we want to avoid doing a timestamptz -> timestamp conversion, as that
    // will first convert the timestamptz to an equivalent time in the server's
    // timezone (+1300, above), then turn it into a timestamp with the "wrong"
    // time compared to the string we originally provided. But going straight
    // to timestamp is OK as the input parser for timestamp just throws away
    // the timezone part entirely. Since we don't know ahead of time what type
    // we're actually dealing with, UNSPECIFIED seems the lesser evil, even if it
    // does give more scope for type-mismatch errors being silently hidden.

    // If a PGTimestamp is used, we can define the OID explicitly.
    if (t.isInstanceOf[PGTimestamp]) {
      val pgTimestamp = t.asInstanceOf[PGTimestamp]
      if (pgTimestamp.getCalendar() == null) {
        oid = Oid.TIMESTAMP
      } else {
        oid = Oid.TIMESTAMPTZ
        cal = pgTimestamp.getCalendar()
      }
    }
    if (cal == null) {
      cal = getDefaultCalendar()
    }
    bindString(i, getTimestampUtils().toString(cal, t.nn), oid)
  }

  @throws[SQLException]
  private def setDate(i: Int, localDate: LocalDate): Unit = {
    val oid = Oid.DATE
    bindString(i, getTimestampUtils().toString(localDate), oid)
  }

  @throws[SQLException]
  private def setTime(i: Int, localTime: LocalTime): Unit = {
    val oid = Oid.TIME
    bindString(i, getTimestampUtils().toString(localTime), oid)
  }

  @throws[SQLException]
  private def setTime(i: Int, offsetTime: OffsetTime): Unit = {
    val oid = Oid.TIMETZ
    bindString(i, getTimestampUtils().toString(offsetTime), oid)
  }

  @throws[SQLException]
  private def setTimestamp(i: Int, localDateTime: LocalDateTime): Unit = {
    val oid = Oid.TIMESTAMP
    bindString(i, getTimestampUtils().toString(localDateTime), oid)
  }

  @throws[SQLException]
  private def setTimestamp(i: Int, offsetDateTime: OffsetDateTime): Unit = {
    val oid = Oid.TIMESTAMPTZ
    bindString(i, getTimestampUtils().toString(offsetDateTime), oid)
  }

  @throws[SQLException]
  def createParameterMetaData(conn: BaseConnection, oids: Array[Int]): ParameterMetaData =
    new PgParameterMetaData(conn, oids)

  @throws[SQLException]
  override def setObject(parameterIndex: Int, x: Object | Null, targetSqlType: SQLType, scaleOrLength: Int): Unit =
    throw Driver.notImplemented(this.getClass(), "setObject")

  @throws[SQLException]
  override def setObject(parameterIndex: Int, x: Object | Null, targetSqlType: SQLType): Unit =
    throw Driver.notImplemented(this.getClass(), "setObject")

  @throws[SQLException]
  override def setRowId(parameterIndex: Int, x: RowId | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setRowId(int, RowId)")

  @throws[SQLException]
  override def setNString(parameterIndex: Int, value: String | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setNString(int, String)")

  @throws[SQLException]
  override def setNCharacterStream(parameterIndex: Int, value: Reader | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setNCharacterStream(int, Reader, long)")

  @throws[SQLException]
  override def setNCharacterStream(parameterIndex: Int, value: Reader | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setNCharacterStream(int, Reader)")

  @throws[SQLException]
  override def setCharacterStream(parameterIndex: Int, value: Reader | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setCharacterStream(int, Reader, long)")

  @throws[SQLException]
  override def setCharacterStream(parameterIndex: Int, value: Reader | Null): Unit = {
    if (connection.getPreferQueryMode() == PreferQueryMode.SIMPLE) {
      val s: String | Null = if (value != null) readerToString(value.nn, Integer.MAX_VALUE) else null
      setString(parameterIndex, s)
      return
    }
    val is: InputStream | Null = if (value != null) new ReaderInputStream(value.nn) else null
    setObject(parameterIndex, is, Types.LONGVARCHAR)
  }

  @throws[SQLException]
  override def setBinaryStream(parameterIndex: Int, value: InputStream | Null, length: Long): Unit = {
    checkClosed()

    if (value == null) {
      setNull(parameterIndex, Types.VARBINARY)
      return
    }

    //noinspection ConstantConditions
    if (length > Integer.MAX_VALUE) {
      throw new PSQLException(
        GT.tr("Object is too large to send over the protocol."),
        PSQLState.NUMERIC_CONSTANT_OUT_OF_RANGE
      )
    } else if (length < 0) {
      throw new PSQLException(
        GT.tr("Invalid stream length {0}.", java.lang.Long.valueOf(length)),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    preparedParameters.setBytea(parameterIndex, value.nn, length.toInt)
  }

  @throws[SQLException]
  override def setBinaryStream(parameterIndex: Int, value: InputStream | Null): Unit = {
    if (value == null) {
      preparedParameters.setNull(parameterIndex, Oid.BYTEA)
    } else {
      preparedParameters.setBytea(parameterIndex, value.nn)
    }
  }

  @throws[SQLException]
  override def setAsciiStream(parameterIndex: Int, value: InputStream | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setAsciiStream(int, InputStream, long)")

  @throws[SQLException]
  override def setAsciiStream(parameterIndex: Int, value: InputStream | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setAsciiStream(int, InputStream)")

  @throws[SQLException]
  override def setNClob(parameterIndex: Int, value: NClob | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setNClob(int, NClob)")

  @throws[SQLException]
  override def setClob(parameterIndex: Int, reader: Reader | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setClob(int, Reader, long)")

  @throws[SQLException]
  override def setClob(parameterIndex: Int, reader: Reader | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setClob(int, Reader)")

  @throws[SQLException]
  override def setBlob(parameterIndex: Int, inputStream: InputStream | Null, length: Long): Unit = {
    checkClosed()

    if (inputStream == null) {
      setNull(parameterIndex, Types.BLOB)
      return
    }

    //noinspection ConstantConditions
    if (length < 0) {
      throw new PSQLException(
        GT.tr("Invalid stream length {0}.", java.lang.Long.valueOf(length)),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    val oid = createBlob(inputStream.nn, length)
    setLong(parameterIndex, oid)
  }

  @throws[SQLException]
  override def setBlob(parameterIndex: Int, inputStream: InputStream | Null): Unit = {
    checkClosed()

    if (inputStream == null) {
      setNull(parameterIndex, Types.BLOB)
      return
    }

    val oid = createBlob(inputStream.nn, java.lang.Long.MAX_VALUE)
    setLong(parameterIndex, oid)
  }

  @throws[SQLException]
  override def setNClob(parameterIndex: Int, reader: Reader | Null, length: Long): Unit =
    throw Driver.notImplemented(this.getClass(), "setNClob(int, Reader, long)")

  @throws[SQLException]
  override def setNClob(parameterIndex: Int, reader: Reader | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setNClob(int, Reader)")

  @throws[SQLException]
  override def setSQLXML(parameterIndex: Int, xmlObject: SQLXML | Null): Unit = {
    checkClosed()
    val stringValue: String | Null = if (xmlObject == null) null else xmlObject.nn.getString()
    if (stringValue == null) {
      setNull(parameterIndex, Types.SQLXML)
    } else {
      setString(parameterIndex, stringValue, Oid.XML)
    }
  }

  @throws[SQLException]
  private def setUuid(parameterIndex: Int, uuid: UUID): Unit = {
    if (connection.binaryTransferSend(Oid.UUID)) {
      val v = new Array[Byte](16)
      ByteConverter.int8(v, 0, uuid.getMostSignificantBits())
      ByteConverter.int8(v, 8, uuid.getLeastSignificantBits())
      bindBytes(parameterIndex, v, Oid.UUID)
    } else {
      bindLiteral(parameterIndex, uuid.toString(), Oid.UUID)
    }
  }

  @throws[SQLException]
  override def setURL(parameterIndex: Int, x: URL | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "setURL(int,URL)")

  @throws[SQLException]
  override def executeBatch(): Array[Int] = {
    try {
      // Note: in batch prepared statements batchStatements == 1, and batchParameters is equal
      // to the number of addBatch calls
      // batchParameters might be empty in case of empty batch
      if (batchParameters != null && batchParameters.nn.size() > 1 && mPrepareThreshold > 0) {
        // Use server-prepared statements when there's more than one statement in a batch
        // Technically speaking, it might cause to create a server-prepared statement
        // just for 2 executions even for prepareThreshold=5. That however should be
        // acceptable since prepareThreshold is a optimization kind of parameter.
        this.preparedQuery.increaseExecuteCount(mPrepareThreshold)
      }
      super.executeBatch()
    } finally {
      defaultTimeZone = null
    }
  }

  private def getDefaultCalendar(): Calendar = {
    if (getTimestampUtils().hasFastDefaultTimeZone()) {
      return getTimestampUtils().getSharedCalendar(null)
    }
    val sharedCalendar = getTimestampUtils().getSharedCalendar(defaultTimeZone)
    if (defaultTimeZone == null) {
      defaultTimeZone = sharedCalendar.getTimeZone()
    }
    sharedCalendar
  }

  @throws[SQLException]
  override def getParameterMetaData(): ParameterMetaData = {
    val flags = QueryExecutor.QUERY_ONESHOT | QueryExecutor.QUERY_DESCRIBE_ONLY |
      QueryExecutor.QUERY_SUPPRESS_BEGIN
    val handler = new StatementResultHandler()
    connection.getQueryExecutor().execute(preparedQuery.query, preparedParameters, handler, 0, 0, flags)

    val oids = preparedParameters.getTypeOIDs()
    createParameterMetaData(connection, oids)
  }

  @throws[SQLException]
  override protected[jdbc] def transformQueriesAndParameters(): Unit = {
    val batchParameters: ArrayList[ParameterList | Null] | Null = this.batchParameters
    if (
      batchParameters == null || batchParameters.nn.size() <= 1
      || !preparedQuery.query.isInstanceOf[BatchedQuery]
    ) {
      return
    }
    val originalQuery = preparedQuery.query.asInstanceOf[BatchedQuery]
    // Single query cannot have more than {@link Short#MAX_VALUE} binds, thus
    // the number of multi-values blocks should be capped.
    // Typically, it does not make much sense to batch more than 128 rows: performance
    // does not improve much after updating 128 statements with 1 multi-valued one, thus
    // we cap maximum batch size and split there.
    val bindCount = originalQuery.getBindCount()
    val highestBlockCount = 128
    val maxValueBlocks =
      if (bindCount == 0) 1024 /* if no binds, use 1024 rows */
      else
        Integer.highestOneBit( // deriveForMultiBatch supports powers of two only
          Math.min(Math.max(1, maximumNumberOfParameters() / bindCount), highestBlockCount)
        )
    var unprocessedBatchCount = batchParameters.nn.size()
    val fullValueBlocksCount = unprocessedBatchCount / maxValueBlocks
    val partialValueBlocksCount = Integer.bitCount(unprocessedBatchCount % maxValueBlocks)
    val count = fullValueBlocksCount + partialValueBlocksCount
    val newBatchStatements = new ArrayList[Query](count)
    val newBatchParameters = new ArrayList[ParameterList | Null](count)
    var offset = 0
    var i = 0
    while (i < count) {
      var valueBlock = 0
      if (unprocessedBatchCount >= maxValueBlocks) {
        valueBlock = maxValueBlocks
      } else {
        valueBlock = Integer.highestOneBit(unprocessedBatchCount)
      }
      // Find appropriate batch for block count.
      val bq = originalQuery.deriveForMultiBatch(valueBlock)
      val newPl = bq.createParameterList()
      var j = 0
      while (j < valueBlock) {
        val pl = batchParameters.nn.get(offset)
        offset += 1
        if (pl != null) {
          newPl.appendAll(pl.nn)
        }
        j += 1
      }
      newBatchStatements.add(bq)
      newBatchParameters.add(newPl)
      unprocessedBatchCount -= valueBlock
      i += 1
    }
    this.batchStatements = newBatchStatements
    this.batchParameters = newBatchParameters
  }
}

object PgPreparedStatement {

  // Scala Native: pgjdbc's `getArrayType(in.getClass())` walks `getComponentType()` to the innermost
  // class. Here it takes the array itself and walks the element type inferred by
  // `ArrayEncoding.componentTypeOf` instead, as `ArrayEncoding.getArrayEncoder` does. The result
  // always has `dimensions == 0`: its `leaf` is the innermost class (exactly pgjdbc's on the JVM), or
  // `null` (NoInfo) when the array has no non-null leaf on Scala Native. See docs/ARRAYS.md 6.4.
  private def getArrayType(in: AnyRef): ArrayEncoding.ComponentType = {
    var `type`: ArrayEncoding.ComponentType = ArrayEncoding.ComponentType(in.getClass(), 0)
    var subType: ArrayEncoding.ComponentType | Null = ArrayEncoding.componentTypeOf(in)
    while (subType != null) {
      `type` = subType.nn
      subType = `type`.componentType()
    }
    `type`
  }

  @throws[SQLException]
  private def asString(in: Clob): String =
    in.getSubString(1, in.length().toInt)

  @throws[SQLException]
  private def castToInt(in: Object): Int = {
    val r: Option[Int] =
      try {
        in match {
          case s: String => Some(Integer.parseInt(s))
          case n: Number => Some(n.intValue())
          case d: java.util.Date =>
            val time = d.getTime()
            Some(time.toInt)
          case b: java.lang.Boolean => Some(if (b.booleanValue()) 1 else 0)
          case c: Clob => Some(Integer.parseInt(asString(c)))
          case c: java.lang.Character => Some(Integer.parseInt(c.toString()))
          case _ => None
        }
      } catch {
        case e: Exception =>
          throw cannotCastException(in.getClass().getName(), "int", e)
      }
    r.getOrElse(throw cannotCastException(in.getClass().getName(), "int"))
  }

  @throws[SQLException]
  private def castToShort(in: Object): Short = {
    val r: Option[Short] =
      try {
        in match {
          case s: String => Some(java.lang.Short.parseShort(s))
          case n: Number => Some(n.shortValue())
          case d: java.util.Date =>
            val time = d.getTime()
            Some(time.toShort)
          case b: java.lang.Boolean => Some(if (b.booleanValue()) 1.toShort else 0.toShort)
          case c: Clob => Some(java.lang.Short.parseShort(asString(c)))
          case c: java.lang.Character => Some(java.lang.Short.parseShort(c.toString()))
          case _ => None
        }
      } catch {
        case e: Exception =>
          throw cannotCastException(in.getClass().getName(), "short", e)
      }
    r.getOrElse(throw cannotCastException(in.getClass().getName(), "short"))
  }

  @throws[SQLException]
  private def castToLong(in: Object): Long = {
    val r: Option[Long] =
      try {
        in match {
          case s: String => Some(java.lang.Long.parseLong(s))
          case n: Number => Some(n.longValue())
          case d: java.util.Date =>
            val time = d.getTime()
            Some(time)
          case b: java.lang.Boolean => Some(if (b.booleanValue()) 1L else 0L)
          case c: Clob => Some(java.lang.Long.parseLong(asString(c)))
          case c: java.lang.Character => Some(java.lang.Long.parseLong(c.toString()))
          case _ => None
        }
      } catch {
        case e: Exception =>
          throw cannotCastException(in.getClass().getName(), "long", e)
      }
    r.getOrElse(throw cannotCastException(in.getClass().getName(), "long"))
  }

  @throws[SQLException]
  private def castToFloat(in: Object): Float = {
    val r: Option[Float] =
      try {
        in match {
          case s: String => Some(java.lang.Float.parseFloat(s))
          case n: Number => Some(n.floatValue())
          case d: java.util.Date =>
            val time = d.getTime()
            Some(time.toFloat)
          case b: java.lang.Boolean => Some(if (b.booleanValue()) 1f else 0f)
          case c: Clob => Some(java.lang.Float.parseFloat(asString(c)))
          case c: java.lang.Character => Some(java.lang.Float.parseFloat(c.toString()))
          case _ => None
        }
      } catch {
        case e: Exception =>
          throw cannotCastException(in.getClass().getName(), "float", e)
      }
    r.getOrElse(throw cannotCastException(in.getClass().getName(), "float"))
  }

  @throws[SQLException]
  private def castToDouble(in: Object): Double = {
    val r: Option[Double] =
      try {
        in match {
          case s: String => Some(java.lang.Double.parseDouble(s))
          case n: Number => Some(n.doubleValue())
          case d: java.util.Date =>
            val time = d.getTime()
            Some(time.toDouble)
          case b: java.lang.Boolean => Some(if (b.booleanValue()) 1d else 0d)
          case c: Clob => Some(java.lang.Double.parseDouble(asString(c)))
          case c: java.lang.Character => Some(java.lang.Double.parseDouble(c.toString()))
          case _ => None
        }
      } catch {
        case e: Exception =>
          throw cannotCastException(in.getClass().getName(), "double", e)
      }
    r.getOrElse(throw cannotCastException(in.getClass().getName(), "double"))
  }

  @throws[SQLException]
  private def castToBigDecimal(in: Object, scale: Int): BigDecimal = {
    val r: BigDecimal | Null =
      try {
        var rc: BigDecimal | Null = null
        if (in.isInstanceOf[String]) {
          rc = new BigDecimal(in.asInstanceOf[String])
        } else if (in.isInstanceOf[BigDecimal]) {
          rc = in.asInstanceOf[BigDecimal]
        } else if (in.isInstanceOf[BigInteger]) {
          rc = new BigDecimal(in.asInstanceOf[BigInteger])
        } else if (
          in.isInstanceOf[java.lang.Long] || in.isInstanceOf[java.lang.Integer] || in.isInstanceOf[java.lang.Short]
          || in.isInstanceOf[java.lang.Byte]
        ) {
          rc = BigDecimal.valueOf(in.asInstanceOf[Number].longValue())
        } else if (in.isInstanceOf[java.lang.Double] || in.isInstanceOf[java.lang.Float]) {
          rc = BigDecimal.valueOf(in.asInstanceOf[Number].doubleValue())
        } else if (in.isInstanceOf[java.util.Date]) {
          val time = in.asInstanceOf[java.util.Date].getTime()
          rc = BigDecimal.valueOf(time)
        } else if (in.isInstanceOf[java.lang.Boolean]) {
          rc = if (in.asInstanceOf[java.lang.Boolean].booleanValue()) BigDecimal.ONE else BigDecimal.ZERO
        } else if (in.isInstanceOf[Clob]) {
          rc = new BigDecimal(asString(in.asInstanceOf[Clob]))
        } else if (in.isInstanceOf[java.lang.Character]) {
          rc = new BigDecimal(Array[Char](in.asInstanceOf[java.lang.Character].charValue()))
        }
        if (rc != null) {
          if (scale >= 0) {
            rc = rc.nn.setScale(scale, RoundingMode.HALF_UP)
          }
        }
        rc
      } catch {
        case e: Exception =>
          throw cannotCastException(in.getClass().getName(), "BigDecimal", e)
      }
    if (r != null) {
      return r.nn
    }
    throw cannotCastException(in.getClass().getName(), "BigDecimal")
  }

  @throws[SQLException]
  private def castToString(in: Object): String = {
    try {
      if (in.isInstanceOf[String]) {
        return in.asInstanceOf[String]
      }
      if (in.isInstanceOf[Clob]) {
        return asString(in.asInstanceOf[Clob])
      }
      // convert any unknown objects to string.
      in.toString()

    } catch {
      case e: Exception =>
        throw cannotCastException(in.getClass().getName(), "String", e)
    }
  }

  private def cannotCastException(fromType: String, toType: String): PSQLException =
    cannotCastException(fromType, toType, null)

  private def cannotCastException(fromType: String, toType: String, cause: Exception | Null): PSQLException =
    new PSQLException(
      GT.tr("Cannot convert an instance of {0} to type {1}", fromType, toType),
      PSQLState.INVALID_PARAMETER_TYPE,
      cause
    )

  @throws[SQLException]
  private def readerToString(value: Reader, maxLength: Int): String = {
    try {
      val bufferSize = Math.min(maxLength, 1024)
      val v = new java.lang.StringBuilder(bufferSize)
      val buf = new Array[Char](bufferSize)
      var nRead = 0
      while (nRead > -1 && v.length() < maxLength) {
        nRead = value.read(buf, 0, Math.min(bufferSize, maxLength - v.length()))
        if (nRead > 0) {
          v.append(buf, 0, nRead)
        }
      }
      v.toString()
    } catch {
      case ioe: IOException =>
        throw new PSQLException(GT.tr("Provided Reader failed."), PSQLState.UNEXPECTED_ERROR, ioe)
    }
  }
}
