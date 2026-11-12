/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.Driver
import org.postgresql.core.{
  BaseConnection,
  BaseStatement,
  Encoding,
  Field,
  Oid,
  Provider,
  Query,
  ResultCursor,
  ResultHandlerBase,
  TransactionState,
  Tuple,
  TypeInfo,
  Utils
}
import org.postgresql.util.{
  ByteConverter,
  GT,
  HStoreConverter,
  JdbcBlackHole,
  NumberParser,
  PGbytea,
  PGobject,
  PGtokenizer,
  PSQLException,
  PSQLState
}

import java.io.{
  ByteArrayInputStream,
  CharArrayReader,
  IOException,
  InputStream,
  InputStreamReader,
  Reader,
  UnsupportedEncodingException
}
import java.math.{BigDecimal => JBigDecimal, BigInteger => JBigInteger}
import java.net.{InetAddress, URL, UnknownHostException}
import java.nio.charset.StandardCharsets
import java.sql.{
  Array => SqlArray,
  Blob,
  Clob,
  Date => SqlDate,
  PreparedStatement,
  ResultSet,
  ResultSetMetaData,
  SQLException,
  SQLFeatureNotSupportedException,
  SQLWarning,
  SQLXML,
  Statement,
  Time => SqlTime,
  Timestamp => SqlTimestamp,
  Types
}
import java.time.{
  LocalDate,
  LocalDateTime,
  LocalTime,
  OffsetDateTime,
  OffsetTime,
  ZoneOffset
}
import java.util.{
  ArrayList,
  Arrays,
  Calendar,
  HashMap,
  Iterator => JIterator,
  List => JList,
  Locale,
  Map => JMap,
  Objects,
  StringTokenizer,
  TimeZone,
  UUID
}
import java.util.concurrent.TimeUnit
import java.util.logging.Level

class PgResultSet(
    val originalQuery: Query | Null,
    val statement: BaseStatement,
    val fields: Array[Field],
    tuples: JList[Tuple],
    _cursor: ResultCursor | Null,
    val maxRows: Int,
    val maxFieldSize: Int,
    val rsType: Int,
    val rsConcurrency: Int,
    val rsHoldability: Int,
    _adaptiveFetch: Boolean
) extends ResultSet {

  // Fail-fast on invalid null inputs
  if (tuples == null) throw new NullPointerException("tuples must be non-null")
  if (fields == null) throw new NullPointerException("fields must be non-null")

  // needed for updateable result set support
  private var updateable: Boolean = false
  private var doingUpdates: Boolean = false
  private var updateValues: HashMap[String, Object] | Null = null
  private var usingOID: Boolean = false
  private var primaryKeys: JList[PgResultSet#PrimaryKey] | Null = null
  private var singleTable: Boolean = false
  private var onlyTable: String = ""
  private var tableName: String | Null = null
  private var deleteStatement: PreparedStatement | Null = null
  private val resultsettype: Int = rsType
  private val resultsetconcurrency: Int = rsConcurrency
  private var fetchdirection: Int = PgResultSet.FETCH_UNKNOWN
  private var defaultTimeZone: TimeZone | Null = null

  protected val connection: BaseConnection =
    statement.getConnection().asInstanceOf[BaseConnection]

  private var timestampUtils: TimestampUtils | Null = null

  protected var rows: JList[Tuple] | Null = tuples
  protected var currentRow: Int = -1
  protected var rowOffset: Int = 0
  protected var thisRow: Tuple | Null = null
  protected var warnings: SQLWarning | Null = null
  protected var wasNullFlag: Boolean = false
  protected var onInsertRow: Boolean = false

  private var rowBuffer: Tuple | Null = null

  protected var fetchSize: Int = 0
  protected var lastUsedFetchSize: Int = tuples.size()
  protected var adaptiveFetch: Boolean = _adaptiveFetch
  protected var cursor: ResultCursor | Null = _cursor

  private var columnNameIndexMap: JMap[String, Integer] | Null = null
  private var rsMetaData: ResultSetMetaData | Null = null
  private val lock: ResourceLock = new ResourceLock()

  // Cache for the boolean conversion property to avoid repeated property lookups
  private var convertBooleanToNumericCache: java.lang.Boolean | Null = null

  @throws[SQLException]
  protected def createMetaData(): ResultSetMetaData =
    new PgResultSetMetaData(connection, fields)

  @throws[SQLException]
  def getMetaData(): ResultSetMetaData = {
    checkClosed()
    if (rsMetaData == null) {
      rsMetaData = createMetaData()
    }
    rsMetaData.nn
  }

  @throws[SQLException]
  def getURL(columnIndex: Int): URL = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getURL columnIndex: {0}", columnIndex)
    checkClosed()
    throw Driver.notImplemented(this.getClass(), "getURL(int)")
  }

  @throws[SQLException]
  def getURL(columnName: String): URL =
    getURL(findColumn(columnName))

  @throws[SQLException]
  protected def internalGetObject(
      columnIndex: Int,
      field: Field
  ): Object | Null = {
    thisRow.nn
    (getSQLType(columnIndex): @unchecked) match {
      case Types.BOOLEAN | Types.BIT =>
        if (field.getOID() == Oid.BOOL) {
          return java.lang.Boolean.valueOf(getBoolean(columnIndex))
        }
        if (field.getOID() == Oid.BIT) {
          // Let's peek at the data - bit(1) returns a boolean for backwards compat
          val data = getRawValue(columnIndex)
          if (data == null || data.nn.length == 1) {
            return java.lang.Boolean.valueOf(getBoolean(columnIndex))
          }
        }
        null
      case Types.SQLXML =>
        getSQLXML(columnIndex)
      case Types.TINYINT | Types.SMALLINT | Types.INTEGER =>
        java.lang.Integer.valueOf(getInt(columnIndex))
      case Types.BIGINT =>
        java.lang.Long.valueOf(getLong(columnIndex))
      case Types.NUMERIC | Types.DECIMAL =>
        getNumeric(
          columnIndex,
          if (field.getMod() == -1) -1 else ((field.getMod() - 4) & 0xffff),
          true
        )
      case Types.REAL =>
        java.lang.Float.valueOf(getFloat(columnIndex))
      case Types.FLOAT | Types.DOUBLE =>
        java.lang.Double.valueOf(getDouble(columnIndex))
      case Types.CHAR | Types.VARCHAR | Types.LONGVARCHAR =>
        getString(columnIndex)
      case Types.DATE =>
        getDate(columnIndex)
      case Types.TIME =>
        getTime(columnIndex)
      case Types.TIMESTAMP =>
        getTimestamp(columnIndex, null)
      case Types.BINARY | Types.VARBINARY | Types.LONGVARBINARY =>
        getBytes(columnIndex)
      case Types.ARRAY =>
        getArray(columnIndex)
      case Types.CLOB =>
        getClob(columnIndex)
      case Types.BLOB =>
        getBlob(columnIndex)

      case _ =>
        val `type` = getPGType(columnIndex)
        // if the backend doesn't know the type then coerce to String
        if ("unknown" == `type`) {
          return getString(columnIndex)
        }
        if ("uuid" == `type`) {
          if (isBinary(columnIndex)) {
            return getUUID(thisRow.nn.get(columnIndex - 1).nn)
          }
          return getUUID(getString(columnIndex).nn)
        }
        // Specialized support for ref cursors is neater.
        if ("refcursor" == `type`) {
          val cursorName = getString(columnIndex).nn
          val sb = new StringBuilder("FETCH ALL IN ")
          Utils.escapeIdentifier(sb, cursorName)
          val rs = connection
            .execSQLQuery(sb.toString(), resultsettype, ResultSet.CONCUR_READ_ONLY)
          rs.asInstanceOf[PgResultSet].setRefCursor(cursorName)
          rs.asInstanceOf[PgResultSet].closeRefCursor()
          return rs
        }
        if ("hstore" == `type`) {
          if (isBinary(columnIndex)) {
            return HStoreConverter.fromBytes(
              thisRow.nn.get(columnIndex - 1).nn,
              connection.getEncoding()
            )
          }
          return HStoreConverter.fromString(getString(columnIndex).nn)
        }
        // Caller determines what to do
        null
    }
  }

  @throws[SQLException]
  private def checkScrollable(): Unit = {
    checkClosed()
    if (resultsettype == ResultSet.TYPE_FORWARD_ONLY) {
      throw new PSQLException(
        GT.tr(
          "Operation requires a scrollable ResultSet, but this ResultSet is FORWARD_ONLY."
        ),
        PSQLState.INVALID_CURSOR_STATE
      )
    }
  }

  @throws[SQLException]
  def absolute(index: Int): Boolean = {
    checkScrollable()

    var internalIndex: Int = 0

    if (index == 0) {
      beforeFirst()
      return false
    }

    val rowsSize = rows.nn.size()

    if (index < 0) {
      if (index >= -rowsSize) {
        internalIndex = rowsSize + index
      } else {
        beforeFirst()
        return false
      }
    } else {
      if (index <= rowsSize) {
        internalIndex = index - 1
      } else {
        afterLast()
        return false
      }
    }

    currentRow = internalIndex
    initRowBuffer()
    onInsertRow = false

    true
  }

  @throws[SQLException]
  def afterLast(): Unit = {
    checkScrollable()
    val rowsSize = rows.nn.size()
    if (rowsSize > 0) {
      currentRow = rowsSize
    }
    onInsertRow = false
    thisRow = null
    rowBuffer = null
  }

  @throws[SQLException]
  def beforeFirst(): Unit = {
    checkScrollable()
    if (!rows.nn.isEmpty()) {
      currentRow = -1
    }
    onInsertRow = false
    thisRow = null
    rowBuffer = null
  }

  @throws[SQLException]
  def first(): Boolean = {
    checkScrollable()
    if (rows.nn.size() <= 0) {
      return false
    }
    currentRow = 0
    initRowBuffer()
    onInsertRow = false
    true
  }

  @throws[SQLException]
  def getArray(colName: String): SqlArray | Null =
    getArray(findColumn(colName))

  @throws[SQLException]
  protected def makeArray(oid: Int, value: Array[Byte]): SqlArray =
    new PgArray(connection, oid, value) {
      def getBaseTypeName(): String =
        throw new SQLFeatureNotSupportedException()
      def getBaseType(): Int = throw new SQLFeatureNotSupportedException()
      def getArray(): AnyRef = throw new SQLFeatureNotSupportedException()
      def getArray(map: java.util.Map[String, Class[?]] | Null): AnyRef =
        throw new SQLFeatureNotSupportedException()
      def getArray(index: Long, count: Int): AnyRef =
        throw new SQLFeatureNotSupportedException()
      def getArray(
          index: Long,
          count: Int,
          map: java.util.Map[String, Class[?]] | Null
      ): AnyRef = throw new SQLFeatureNotSupportedException()
      def getResultSet(): ResultSet =
        throw new SQLFeatureNotSupportedException()
      def getResultSet(map: java.util.Map[String, Class[?]] | Null): ResultSet =
        throw new SQLFeatureNotSupportedException()
      def getResultSet(index: Long, count: Int): ResultSet =
        throw new SQLFeatureNotSupportedException()
      def getResultSet(
          index: Long,
          count: Int,
          map: java.util.Map[String, Class[?]] | Null
      ): ResultSet = throw new SQLFeatureNotSupportedException()
      def free(): Unit = throw new SQLFeatureNotSupportedException()
    }

  @throws[SQLException]
  protected def makeArray(oid: Int, value: String): SqlArray =
    new PgArray(connection, oid, value) {
      def getBaseTypeName(): String =
        throw new SQLFeatureNotSupportedException()
      def getBaseType(): Int = throw new SQLFeatureNotSupportedException()
      def getArray(): AnyRef = throw new SQLFeatureNotSupportedException()
      def getArray(map: java.util.Map[String, Class[?]] | Null): AnyRef =
        throw new SQLFeatureNotSupportedException()
      def getArray(index: Long, count: Int): AnyRef =
        throw new SQLFeatureNotSupportedException()
      def getArray(
          index: Long,
          count: Int,
          map: java.util.Map[String, Class[?]] | Null
      ): AnyRef = throw new SQLFeatureNotSupportedException()
      def getResultSet(): ResultSet =
        throw new SQLFeatureNotSupportedException()
      def getResultSet(map: java.util.Map[String, Class[?]] | Null): ResultSet =
        throw new SQLFeatureNotSupportedException()
      def getResultSet(index: Long, count: Int): ResultSet =
        throw new SQLFeatureNotSupportedException()
      def getResultSet(
          index: Long,
          count: Int,
          map: java.util.Map[String, Class[?]] | Null
      ): ResultSet = throw new SQLFeatureNotSupportedException()
      def free(): Unit = throw new SQLFeatureNotSupportedException()
    }

  @throws[SQLException]
  def getArray(i: Int): SqlArray | Null = {
    val value = getRawValue(i)
    if (value == null) return null
    val oid = fields(i - 1).getOID()
    if (isBinary(i)) {
      return makeArray(oid, value.nn)
    }
    makeArray(oid, getFixedString(i).nn)
  }

  @throws[SQLException]
  def getBigDecimal(columnIndex: Int): JBigDecimal | Null =
    getBigDecimal(columnIndex, -1)

  @throws[SQLException]
  def getBigDecimal(columnName: String): JBigDecimal | Null =
    getBigDecimal(findColumn(columnName))

  @throws[SQLException]
  def getBlob(columnName: String): Blob | Null =
    getBlob(findColumn(columnName))

  @throws[SQLException]
  protected def makeBlob(oid: Long): Blob =
    new PgBlob(connection, oid)

  @throws[SQLException]
  def getBlob(i: Int): Blob | Null = {
    val value = getRawValue(i)
    if (value == null) return null
    makeBlob(getLong(i))
  }

  @throws[SQLException]
  def getCharacterStream(columnName: String): Reader | Null =
    getCharacterStream(findColumn(columnName))

  @throws[SQLException]
  def getCharacterStream(i: Int): Reader | Null = {
    val value = getString(i)
    if (value == null) return null
    new CharArrayReader(value.nn.toCharArray())
  }

  @throws[SQLException]
  def getClob(columnName: String): Clob | Null =
    getClob(findColumn(columnName))

  @throws[SQLException]
  protected def makeClob(oid: Long): Clob =
    new PgClob(connection, oid)

  @throws[SQLException]
  def getClob(i: Int): Clob | Null = {
    val value = getRawValue(i)
    if (value == null) return null
    makeClob(getLong(i))
  }

  @throws[SQLException]
  def getConcurrency(): Int = {
    checkClosed()
    resultsetconcurrency
  }

  @throws[SQLException]
  def getDate(i: Int, cal: Calendar | Null): SqlDate | Null = {
    val value = getRawValue(i)
    if (value == null) return null

    val useCal = if (cal == null) getDefaultCalendar() else cal.nn
    if (isBinary(i)) {
      val col = i - 1
      val oid = fields(col).getOID()
      val tz = useCal.getTimeZone()
      if (oid == Oid.DATE) {
        return getTimestampUtils().toDateBin(tz, value.nn)
      } else if (oid == Oid.TIMESTAMP || oid == Oid.TIMESTAMPTZ) {
        val timestamp = getTimestamp(i, useCal).nn
        return getTimestampUtils().convertToDate(timestamp.getTime(), tz)
      } else {
        throw new PSQLException(
          GT.tr(
            "Cannot convert the column of type {0} to requested type {1}.",
            Oid.toString(oid),
            "date"
          ),
          PSQLState.DATA_TYPE_MISMATCH
        )
      }
    }
    getTimestampUtils().toDate(useCal, new String(value.nn, StandardCharsets.UTF_8))
  }

  @throws[SQLException]
  def getTime(i: Int, cal: Calendar | Null): SqlTime | Null = {
    val value = getRawValue(i)
    if (value == null) return null

    val useCal = if (cal == null) getDefaultCalendar() else cal.nn
    if (isBinary(i)) {
      val col = i - 1
      val oid = fields(col).getOID()
      val tz = useCal.getTimeZone()
      if (oid == Oid.TIME || oid == Oid.TIMETZ) {
        return getTimestampUtils().toTimeBin(tz, value.nn)
      } else if (oid == Oid.TIMESTAMP || oid == Oid.TIMESTAMPTZ) {
        val timestamp = getTimestamp(i, useCal)
        if (timestamp == null) return null
        val timeMillis = timestamp.nn.getTime()
        if (oid == Oid.TIMESTAMPTZ) {
          return new SqlTime(timeMillis % TimeUnit.DAYS.toMillis(1))
        }
        return getTimestampUtils().convertToTime(timeMillis, tz)
      } else {
        throw new PSQLException(
          GT.tr(
            "Cannot convert the column of type {0} to requested type {1}.",
            Oid.toString(oid),
            "time"
          ),
          PSQLState.DATA_TYPE_MISMATCH
        )
      }
    }
    getTimestampUtils().toTime(useCal, new String(value.nn, StandardCharsets.UTF_8))
  }

  @throws[SQLException]
  def getTimestamp(i: Int, cal: Calendar | Null): SqlTimestamp | Null = {
    val value = getRawValue(i)
    if (value == null) return null

    val useCal = if (cal == null) getDefaultCalendar() else cal.nn
    val col = i - 1
    val oid = fields(col).getOID()

    if (isBinary(i)) {
      val row = thisRow.nn.get(col).nn
      if (oid == Oid.TIMESTAMPTZ || oid == Oid.TIMESTAMP) {
        val hasTimeZone = oid == Oid.TIMESTAMPTZ
        val tz = useCal.getTimeZone()
        return getTimestampUtils().toTimestampBin(tz, row, hasTimeZone)
      } else if (oid == Oid.TIME) {
        val tsWithMicros =
          getTimestampUtils().toTimestampBin(useCal.getTimeZone(), row, false)
        val tsUnixEpochDate =
          new SqlTimestamp(getTime(i, useCal).nn.getTime())
        tsUnixEpochDate.setNanos(tsWithMicros.getNanos())
        return tsUnixEpochDate
      } else if (oid == Oid.TIMETZ) {
        val tz = useCal.getTimeZone()
        val timeBytesWithoutTimeZone = Arrays.copyOfRange(row, 0, 8)
        val tsWithMicros =
          getTimestampUtils().toTimestampBin(tz, timeBytesWithoutTimeZone, false)
        val tsUnixEpochDate =
          new SqlTimestamp(getTime(i, useCal).nn.getTime())
        tsUnixEpochDate.setNanos(tsWithMicros.getNanos())
        return tsUnixEpochDate
      } else if (oid == Oid.DATE) {
        return new SqlTimestamp(getDate(i, useCal).nn.getTime())
      } else {
        throw new PSQLException(
          GT.tr(
            "Cannot convert the column of type {0} to requested type {1}.",
            Oid.toString(oid),
            "timestamp"
          ),
          PSQLState.DATA_TYPE_MISMATCH
        )
      }
    }

    if (oid == Oid.TIME || oid == Oid.TIMETZ) {
      val tsWithMicros = getTimestampUtils().toTimestamp(useCal, value.nn)
      val tsUnixEpochDate =
        new SqlTimestamp(getTimestampUtils().toTime(useCal, value.nn).nn.getTime())
      tsUnixEpochDate.setNanos(tsWithMicros.nn.getNanos())
      return tsUnixEpochDate
    }

    getTimestampUtils().toTimestamp(useCal, value.nn)
  }

  // TODO: In Java 8 this constant is missing, later versions (at least 11) have LocalDate#EPOCH:
  private val LOCAL_DATE_EPOCH: LocalDate = LocalDate.of(1970, 1, 1)

  @throws[SQLException]
  private def getOffsetDateTime(i: Int): OffsetDateTime | Null = {
    val value = getRawValue(i)
    if (value == null) return null

    val col = i - 1
    val oid = fields(col).getOID()

    if (isBinary(i)) {
      if (oid == Oid.TIMESTAMPTZ || oid == Oid.TIMESTAMP) {
        return getTimestampUtils().toOffsetDateTimeBin(value.nn)
      } else if (oid == Oid.TIMETZ) {
        return getTimestampUtils().toOffsetTimeBin(value.nn).atDate(LOCAL_DATE_EPOCH)
      }
    } else {
      if (oid == Oid.TIMESTAMPTZ || oid == Oid.TIMESTAMP) {
        val offsetDateTime = getTimestampUtils().toOffsetDateTime(value.nn)
        if (
          !offsetDateTime.equals(OffsetDateTime.MAX) &&
          !offsetDateTime.equals(OffsetDateTime.MIN)
        ) {
          return offsetDateTime.withOffsetSameInstant(ZoneOffset.UTC)
        } else {
          return offsetDateTime
        }
      }
      if (oid == Oid.TIMETZ) {
        return getTimestampUtils().toOffsetDateTime(value.nn)
      }
    }

    throw new PSQLException(
      GT.tr(
        "Cannot convert the column of type {0} to requested type {1}.",
        Oid.toString(oid),
        "java.time.OffsetDateTime"
      ),
      PSQLState.DATA_TYPE_MISMATCH
    )
  }

  @throws[SQLException]
  private def getOffsetTime(i: Int): OffsetTime | Null = {
    val value = getRawValue(i)
    if (value == null) return null

    val col = i - 1
    val oid = fields(col).getOID()

    if (oid == Oid.TIMETZ) {
      if (isBinary(i)) {
        return getTimestampUtils().toOffsetTimeBin(value.nn)
      } else {
        return getTimestampUtils().toOffsetTime(
          new String(getRawValue(i).nn, StandardCharsets.UTF_8)
        )
      }
    }

    throw new PSQLException(
      GT.tr(
        "Cannot convert the column of type {0} to requested type {1}.",
        Oid.toString(oid),
        "java.time.OffsetTime"
      ),
      PSQLState.DATA_TYPE_MISMATCH
    )
  }

  @throws[SQLException]
  private def getLocalDateTime(i: Int): LocalDateTime | Null = {
    val value = getRawValue(i)
    if (value == null) return null

    val col = i - 1
    val oid = fields(col).getOID()

    if (oid == Oid.TIMESTAMP) {
      if (isBinary(i)) {
        return getTimestampUtils().toLocalDateTimeBin(value.nn)
      } else {
        return getTimestampUtils().toLocalDateTime(getString(i).nn)
      }
    }

    throw new PSQLException(
      GT.tr(
        "Cannot convert the column of type {0} to requested type {1}.",
        Oid.toString(oid),
        "java.time.LocalDateTime"
      ),
      PSQLState.DATA_TYPE_MISMATCH
    )
  }

  @throws[SQLException]
  private def getLocalDate(i: Int): LocalDate | Null = {
    val value = getRawValue(i)
    if (value == null) return null

    val col = i - 1
    val oid = fields(col).getOID()

    if (isBinary(i)) {
      if (oid == Oid.DATE) {
        return getTimestampUtils().toLocalDateBin(value.nn)
      } else if (oid == Oid.TIMESTAMP) {
        return getTimestampUtils().toLocalDateTimeBin(value.nn).toLocalDate()
      }
    } else {
      if (oid == Oid.DATE) {
        return getTimestampUtils().toLocalDate(value.nn)
      }
      if (oid == Oid.TIMESTAMP) {
        return getTimestampUtils()
          .toLocalDateTime(getRawValue(i).nn)
          .nn
          .toLocalDate()
      }
    }

    throw new PSQLException(
      GT.tr(
        "Cannot convert the column of type {0} to requested type {1}.",
        Oid.toString(oid),
        "java.time.LocalDate"
      ),
      PSQLState.DATA_TYPE_MISMATCH
    )
  }

  @throws[SQLException]
  private def getLocalTime(i: Int): LocalTime | Null = {
    val value = getRawValue(i)
    if (value == null) return null

    val col = i - 1
    val oid = fields(col).getOID()

    if (oid == Oid.TIME) {
      if (isBinary(i)) {
        return getTimestampUtils().toLocalTimeBin(value.nn)
      } else {
        return getTimestampUtils().toLocalTime(getString(i))
      }
    }

    throw new PSQLException(
      GT.tr(
        "Cannot convert the column of type {0} to requested type {1}.",
        Oid.toString(oid),
        "java.time.LocalTime"
      ),
      PSQLState.DATA_TYPE_MISMATCH
    )
  }

  @throws[SQLException]
  def getDate(c: String, cal: Calendar | Null): SqlDate | Null =
    getDate(findColumn(c), cal)

  @throws[SQLException]
  def getTime(c: String, cal: Calendar | Null): SqlTime | Null =
    getTime(findColumn(c), cal)

  @throws[SQLException]
  def getTimestamp(c: String, cal: Calendar | Null): SqlTimestamp | Null =
    getTimestamp(findColumn(c), cal)

  @throws[SQLException]
  def getFetchDirection(): Int = {
    checkClosed()
    fetchdirection
  }

  @throws[SQLException]
  def getObjectImpl(
      columnName: String,
      map: JMap[String, Class[?]] | Null
  ): Object | Null =
    getObjectImpl(findColumn(columnName), map)

  @throws[SQLException]
  def getObjectImpl(
      i: Int,
      map: JMap[String, Class[?]] | Null
  ): Object | Null = {
    checkClosed()
    if (map == null || map.nn.isEmpty()) {
      return getObject(i)
    }
    throw Driver.notImplemented(this.getClass(), "getObjectImpl(int,Map)")
  }

  @throws[SQLException]
  def getRef(columnName: String): java.sql.Ref | Null =
    getRef(findColumn(columnName))

  @throws[SQLException]
  def getRef(i: Int): java.sql.Ref | Null = {
    checkClosed()
    throw Driver.notImplemented(this.getClass(), "getRef(int)")
  }

  @throws[SQLException]
  override def getRow(): Int = {
    checkClosed()
    if (onInsertRow) return 0
    val rowsSize = rows.nn.size()
    if (currentRow < 0 || currentRow >= rowsSize) return 0
    rowOffset + currentRow + 1
  }

  @throws[SQLException]
  def getStatement(): Statement = {
    checkClosed()
    statement.asInstanceOf[Statement]
  }

  @throws[SQLException]
  def getType(): Int = {
    checkClosed()
    resultsettype
  }

  @throws[SQLException]
  override def isAfterLast(): Boolean = {
    checkClosed()
    if (onInsertRow) return false
    val rowsRef = rows.nn
    val rowsSize = rowsRef.size()
    if (rowOffset + rowsSize == 0) return false
    currentRow >= rowsSize
  }

  @throws[SQLException]
  override def isBeforeFirst(): Boolean = {
    checkClosed()
    if (onInsertRow) return false
    (rowOffset + currentRow) < 0 && !rows.nn.isEmpty()
  }

  @throws[SQLException]
  override def isFirst(): Boolean = {
    checkClosed()
    if (onInsertRow) return false
    val rowsSize = rows.nn.size()
    if (rowOffset + rowsSize == 0) return false
    (rowOffset + currentRow) == 0
  }

  @throws[SQLException]
  override def isLast(): Boolean = {
    checkClosed()
    if (onInsertRow) return false
    val rowsRef = rows.nn
    val rowsSize = rowsRef.size()
    if (rowsSize == 0) return false
    if (currentRow != (rowsSize - 1)) return false

    val cur = this.cursor
    if (cur == null) return true
    if (maxRows > 0 && rowOffset + currentRow == maxRows) return true

    // Prepend the current row and fetch next block to see if more data
    rowOffset += rowsSize - 1

    var fetchRows = fetchSize
    val adaptiveFetchRows = connection
      .getQueryExecutor()
      .getAdaptiveFetchSize(adaptiveFetch, cur.nn)

    if (adaptiveFetchRows != -1) {
      fetchRows = adaptiveFetchRows
    }

    if (maxRows != 0) {
      if (fetchRows == 0 || rowOffset + fetchRows > maxRows) {
        fetchRows = maxRows - rowOffset
      }
    }

    connection
      .getQueryExecutor()
      .fetch(cur.nn, new CursorResultHandler(), fetchRows, adaptiveFetch)

    lastUsedFetchSize = fetchRows

    val rowsRef2 = rows.nn
    rowsRef2.add(0, thisRow.nn)
    currentRow = 0

    rowsRef2.size() == 1
  }

  @throws[SQLException]
  def last(): Boolean = {
    checkScrollable()
    val rowsRef = rows.nn
    val rowsSize = rowsRef.size()
    if (rowsSize <= 0) return false

    currentRow = rowsSize - 1
    initRowBuffer()
    onInsertRow = false
    true
  }

  @throws[SQLException]
  def previous(): Boolean = {
    checkScrollable()
    if (onInsertRow) {
      throw new PSQLException(
        GT.tr("Can''t use relative move methods while on the insert row."),
        PSQLState.INVALID_CURSOR_STATE
      )
    }
    if (currentRow - 1 < 0) {
      currentRow = -1
      thisRow = null
      rowBuffer = null
      return false
    } else {
      currentRow -= 1
    }
    initRowBuffer()
    true
  }

  @throws[SQLException]
  def relative(rows: Int): Boolean = {
    checkScrollable()
    if (onInsertRow) {
      throw new PSQLException(
        GT.tr("Can''t use relative move methods while on the insert row."),
        PSQLState.INVALID_CURSOR_STATE
      )
    }
    val index = currentRow + 1 + rows
    if (index < 0) {
      beforeFirst()
      return false
    }
    absolute(index)
  }

  @throws[SQLException]
  def setFetchDirection(direction: Int): Unit = {
    checkClosed()
    direction match {
      case PgResultSet.FETCH_FORWARD =>
      case PgResultSet.FETCH_REVERSE | PgResultSet.FETCH_UNKNOWN =>
        checkScrollable()
      case _ =>
        throw new PSQLException(
          GT.tr("Invalid fetch direction constant: {0}.", java.lang.Integer.valueOf(direction)),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    }
    this.fetchdirection = direction
  }

  @throws[SQLException]
  def cancelRowUpdates(): Unit = {
    val ignore = lock.obtain()
    try {
      checkClosed()
      if (onInsertRow) {
        throw new PSQLException(
          GT.tr("Cannot call cancelRowUpdates() when on the insert row."),
          PSQLState.INVALID_CURSOR_STATE
        )
      }
      if (doingUpdates) {
        doingUpdates = false
        clearRowBuffer(true)
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  def deleteRow(): Unit = {
    val ignore = lock.obtain()
    try {
      checkUpdateable()

      if (onInsertRow) {
        throw new PSQLException(
          GT.tr("Cannot call deleteRow() when on the insert row."),
          PSQLState.INVALID_CURSOR_STATE
        )
      }
      if (isBeforeFirst()) {
        throw new PSQLException(
          GT.tr(
            "Currently positioned before the start of the ResultSet.  You cannot call deleteRow() here."
          ),
          PSQLState.INVALID_CURSOR_STATE
        )
      }
      if (isAfterLast()) {
        throw new PSQLException(
          GT.tr(
            "Currently positioned after the end of the ResultSet.  You cannot call deleteRow() here."
          ),
          PSQLState.INVALID_CURSOR_STATE
        )
      }
      val rowsRef = rows.nn
      if (rowsRef.isEmpty()) {
        throw new PSQLException(
          GT.tr("There are no rows in this ResultSet."),
          PSQLState.INVALID_CURSOR_STATE
        )
      }

      val pks = primaryKeys.nn
      val numKeys = pks.size()
      var deleteStmt = this.deleteStatement
      if (deleteStmt == null) {
        val deleteSQL =
          new StringBuilder("DELETE FROM ")
            .append(onlyTable)
            .append(tableName.nn)
            .append(" where ")

        var i = 0
        while (i < numKeys) {
          Utils.escapeIdentifier(deleteSQL, pks.get(i).nn.name)
          deleteSQL.append(" = ?")
          if (i < numKeys - 1) {
            deleteSQL.append(" and ")
          }
          i += 1
        }
        deleteStmt = connection.prepareStatement(deleteSQL.toString())
        this.deleteStatement = deleteStmt
      }
      val deleteStatement = deleteStmt.nn
      deleteStatement.clearParameters()

      var i = 0
      while (i < numKeys) {
        deleteStatement.setObject(i + 1, pks.get(i).nn.getValue())
        i += 1
      }
      deleteStatement.executeUpdate()

      rowsRef.remove(currentRow)
      currentRow -= 1
      moveToCurrentRow()
    } finally ignore.close()
  }

  @throws[SQLException]
  def insertRow(): Unit = {
    val ignore = lock.obtain()
    try {
      checkUpdateable()
      rows.nn
      if (!onInsertRow) {
        throw new PSQLException(
          GT.tr("Not on the insert row."),
          PSQLState.INVALID_CURSOR_STATE
        )
      }
      val updValues = this.updateValues
      if (updValues == null || updValues.nn.isEmpty()) {
        throw new PSQLException(
          GT.tr("You must specify at least one column value to insert a row."),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
      val updValuesNN = updValues.nn

      val insertSQL =
        new StringBuilder("INSERT INTO ").append(tableName.nn).append(" (")
      val paramSQL = new StringBuilder(") values (")

      val columnNames = updValuesNN.keySet().iterator()
      val numColumns = updValuesNN.size()

      var i = 0
      while (columnNames.hasNext()) {
        val columnName = columnNames.next().nn
        Utils.escapeIdentifier(insertSQL, columnName)
        if (i < numColumns - 1) {
          insertSQL.append(", ")
          paramSQL.append("?,")
        } else {
          paramSQL.append("?)")
        }
        i += 1
      }

      insertSQL.append(paramSQL.toString())
      var insertStatement: PreparedStatement | Null = null

      val rowBuf = this.rowBuffer.nn
      try {
        insertStatement = connection.prepareStatement(
          insertSQL.toString(),
          Statement.RETURN_GENERATED_KEYS
        )

        val values = updValuesNN.values().iterator()
        var j = 1
        while (values.hasNext()) {
          insertStatement.nn.setObject(j, values.next())
          j += 1
        }
        insertStatement.nn.executeUpdate()

        if (usingOID) {
          val insertedOID =
            insertStatement.nn.asInstanceOf[PgStatement].getLastOID()
          updValuesNN.put("oid", java.lang.Long.valueOf(insertedOID))
        }

        updateRowBuffer(insertStatement, rowBuf, updValuesNN)
      } finally {
        JdbcBlackHole.close(insertStatement)
      }

      rows.nn.add(rowBuf)
      thisRow = rowBuf
      clearRowBuffer(false)
    } finally ignore.close()
  }

  @throws[SQLException]
  def moveToCurrentRow(): Unit = {
    val ignore = lock.obtain()
    try {
      checkUpdateable()
      rows.nn
      if (currentRow < 0 || currentRow >= rows.nn.size()) {
        thisRow = null
        rowBuffer = null
      } else {
        initRowBuffer()
      }
      onInsertRow = false
      doingUpdates = false
    } finally ignore.close()
  }

  @throws[SQLException]
  def moveToInsertRow(): Unit = {
    val ignore = lock.obtain()
    try {
      checkUpdateable()
      clearRowBuffer(false)
      onInsertRow = true
      doingUpdates = false
    } finally ignore.close()
  }

  @throws[SQLException]
  private def clearRowBuffer(copyCurrentRow: Boolean): Unit = {
    val ignore = lock.obtain()
    try {
      if (copyCurrentRow) {
        rowBuffer = thisRow.nn.updateableCopy()
      } else {
        rowBuffer = new Tuple(fields.length)
      }
      val updValues = this.updateValues
      if (updValues != null) {
        updValues.nn.clear()
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  def rowDeleted(): Boolean = {
    checkClosed()
    false
  }

  @throws[SQLException]
  def rowInserted(): Boolean = {
    checkClosed()
    false
  }

  @throws[SQLException]
  def rowUpdated(): Boolean = {
    checkClosed()
    false
  }

  @throws[SQLException]
  def updateAsciiStream(
      columnIndex: Int,
      x: InputStream | Null,
      length: Int
  ): Unit = {
    val ignore = lock.obtain()
    try {
      if (x == null) {
        updateNull(columnIndex)
        return
      }
      try {
        val reader = new InputStreamReader(x, StandardCharsets.US_ASCII)
        val data = new Array[Char](length)
        var numRead = 0
        var done = false
        while (!done) {
          val n = reader.read(data, numRead, length - numRead)
          if (n == -1) {
            done = true
          } else {
            numRead += n
            if (numRead == length) done = true
          }
        }
        updateString(columnIndex, new String(data, 0, numRead))
      } catch {
        case ie: IOException =>
          throw new PSQLException(
            GT.tr("Provided InputStream failed."),
            null.asInstanceOf[PSQLState | Null],
            ie
          )
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  def updateBigDecimal(columnIndex: Int, x: JBigDecimal | Null): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateBinaryStream(
      columnIndex: Int,
      x: InputStream | Null,
      length: Int
  ): Unit = {
    val ignore = lock.obtain()
    try {
      if (x == null) {
        updateNull(columnIndex)
        return
      }
      val data = new Array[Byte](length)
      var numRead = 0
      try {
        var done = false
        while (!done) {
          val n = x.read(data, numRead, length - numRead)
          if (n == -1) {
            done = true
          } else {
            numRead += n
            if (numRead == length) done = true
          }
        }
      } catch {
        case ie: IOException =>
          throw new PSQLException(
            GT.tr("Provided InputStream failed."),
            null.asInstanceOf[PSQLState | Null],
            ie
          )
      }
      if (numRead == length) {
        updateBytes(columnIndex, data)
      } else {
        val data2 = new Array[Byte](numRead)
        System.arraycopy(data, 0, data2, 0, numRead)
        updateBytes(columnIndex, data2)
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  def updateBoolean(columnIndex: Int, x: Boolean): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, java.lang.Boolean.valueOf(x))
    finally ignore.close()
  }

  @throws[SQLException]
  def updateByte(columnIndex: Int, x: Byte): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, String.valueOf(x))
    finally ignore.close()
  }

  @throws[SQLException]
  def updateBytes(columnIndex: Int, x: Array[Byte] | Null): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateCharacterStream(
      columnIndex: Int,
      x: Reader | Null,
      length: Int
  ): Unit = {
    val ignore = lock.obtain()
    try {
      if (x == null) {
        updateNull(columnIndex)
        return
      }
      try {
        val data = new Array[Char](length)
        var numRead = 0
        var done = false
        while (!done) {
          val n = x.read(data, numRead, length - numRead)
          if (n == -1) {
            done = true
          } else {
            numRead += n
            if (numRead == length) done = true
          }
        }
        updateString(columnIndex, new String(data, 0, numRead))
      } catch {
        case ie: IOException =>
          throw new PSQLException(
            GT.tr("Provided Reader failed."),
            null.asInstanceOf[PSQLState | Null],
            ie
          )
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  def updateDate(columnIndex: Int, x: SqlDate | Null): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateDouble(columnIndex: Int, x: Double): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, java.lang.Double.valueOf(x))
    finally ignore.close()
  }

  @throws[SQLException]
  def updateFloat(columnIndex: Int, x: Float): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, java.lang.Float.valueOf(x))
    finally ignore.close()
  }

  @throws[SQLException]
  def updateInt(columnIndex: Int, x: Int): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, java.lang.Integer.valueOf(x))
    finally ignore.close()
  }

  @throws[SQLException]
  def updateLong(columnIndex: Int, x: Long): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, java.lang.Long.valueOf(x))
    finally ignore.close()
  }

  @throws[SQLException]
  def updateNull(columnIndex: Int): Unit = {
    val ignore = lock.obtain()
    try {
      checkColumnIndex(columnIndex)
      val columnTypeName = getPGType(columnIndex)
      updateValue(columnIndex, new PgResultSet.NullObject(columnTypeName))
    } finally ignore.close()
  }

  @throws[SQLException]
  def updateObject(columnIndex: Int, x: Object | Null): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateObject(columnIndex: Int, x: Object | Null, scale: Int): Unit = {
    val ignore = lock.obtain()
    try this.updateObject(columnIndex, x)
    finally ignore.close()
  }

  @throws[SQLException]
  def refreshRow(): Unit = {
    checkUpdateable()
    if (onInsertRow) {
      throw new PSQLException(
        GT.tr("Can''t refresh the insert row."),
        PSQLState.INVALID_CURSOR_STATE
      )
    }
    if (isBeforeFirst() || isAfterLast() || rows.nn.isEmpty()) return

    val selectSQL = new StringBuilder("select ")

    val rsmd = getMetaData()
    val pgmd = rsmd.asInstanceOf[org.postgresql.PGResultSetMetaData]
    var i = 1
    while (i <= rsmd.getColumnCount()) {
      if (i > 1) selectSQL.append(", ")
      Utils.escapeIdentifier(selectSQL, pgmd.getBaseColumnName(i))
      i += 1
    }
    selectSQL
      .append(" from ")
      .append(onlyTable)
      .append(tableName.nn)
      .append(" where ")

    val pks = primaryKeys.nn
    val numKeys = pks.size()

    var k = 0
    while (k < numKeys) {
      val primaryKey = pks.get(k).nn
      Utils.escapeIdentifier(selectSQL, primaryKey.name)
      selectSQL.append(" = ?")
      if (k < numKeys - 1) selectSQL.append(" and ")
      k += 1
    }
    val sqlText = selectSQL.toString()
    if (connection.getLogger().isLoggable(Level.FINE)) {
      connection.getLogger().log(Level.FINE, "selecting {0}", sqlText)
    }
    var selectStatement: PreparedStatement | Null = null
    try {
      selectStatement = connection.prepareStatement(
        sqlText,
        ResultSet.TYPE_SCROLL_INSENSITIVE,
        ResultSet.CONCUR_UPDATABLE
      )
      var j = 0
      while (j < numKeys) {
        selectStatement.nn.setObject(j + 1, pks.get(j).nn.getValue())
        j += 1
      }
      val rs = selectStatement.nn.executeQuery().asInstanceOf[PgResultSet]
      if (rs.next()) {
        if (rs.thisRow == null) {
          rowBuffer = null
        } else {
          rowBuffer = rs.thisRow.nn.updateableCopy()
        }
      }
      rows.nn.set(currentRow, rowBuffer.nn)
      thisRow = rowBuffer
      connection.getLogger().log(Level.FINE, "done updates")
      rs.close()
    } finally {
      JdbcBlackHole.close(selectStatement)
    }
  }

  @throws[SQLException]
  def updateRow(): Unit = {
    val ignore = lock.obtain()
    try {
      checkUpdateable()
      if (onInsertRow) {
        throw new PSQLException(
          GT.tr("Cannot call updateRow() when on the insert row."),
          PSQLState.INVALID_CURSOR_STATE
        )
      }
      val rowsRef = rows.nn
      if (isBeforeFirst() || isAfterLast() || rowsRef.isEmpty()) {
        throw new PSQLException(
          GT.tr(
            "Cannot update the ResultSet because it is either before the start or after the end of the results."
          ),
          PSQLState.INVALID_CURSOR_STATE
        )
      }
      if (!doingUpdates) return

      val updateSQL =
        new StringBuilder("UPDATE " + onlyTable + tableName.nn + " SET  ")

      val updValues = this.updateValues.nn
      val numColumns = updValues.size()
      val columns = updValues.keySet().iterator()

      var i = 0
      while (columns.hasNext()) {
        val column = columns.next().nn
        Utils.escapeIdentifier(updateSQL, column)
        updateSQL.append(" = ?")
        if (i < numColumns - 1) updateSQL.append(", ")
        i += 1
      }

      updateSQL.append(" WHERE ")

      val pks = primaryKeys.nn
      val numKeys = pks.size()

      var j = 0
      while (j < numKeys) {
        val primaryKey = pks.get(j).nn
        Utils.escapeIdentifier(updateSQL, primaryKey.name)
        updateSQL.append(" = ?")
        if (j < numKeys - 1) updateSQL.append(" and ")
        j += 1
      }

      val sqlText = updateSQL.toString()
      if (connection.getLogger().isLoggable(Level.FINE)) {
        connection.getLogger().log(Level.FINE, "updating {0}", sqlText)
      }
      var updateStatement: PreparedStatement | Null = null
      try {
        updateStatement = connection.prepareStatement(sqlText)

        var idx = 0
        val it = updValues.values().iterator()
        while (it.hasNext()) {
          val o = it.next()
          updateStatement.nn.setObject(idx + 1, o)
          idx += 1
        }
        var k = 0
        while (k < numKeys) {
          updateStatement.nn.setObject(idx + 1, pks.get(k).nn.getValue())
          k += 1
          idx += 1
        }
        updateStatement.nn.executeUpdate()
      } finally {
        JdbcBlackHole.close(updateStatement)
      }

      val rowBuf = this.rowBuffer.nn
      updateRowBuffer(null, rowBuf, updValues)

      connection.getLogger().log(Level.FINE, "copying data")
      thisRow = rowBuf.readOnlyCopy()
      rowsRef.set(currentRow, rowBuf)

      connection.getLogger().log(Level.FINE, "done updates")
      updValues.clear()
      doingUpdates = false
    } finally ignore.close()
  }

  @throws[SQLException]
  def updateShort(columnIndex: Int, x: Short): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, java.lang.Short.valueOf(x))
    finally ignore.close()
  }

  @throws[SQLException]
  def updateString(columnIndex: Int, x: String | Null): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateTime(columnIndex: Int, x: SqlTime | Null): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateTimestamp(columnIndex: Int, x: SqlTimestamp | Null): Unit = {
    val ignore = lock.obtain()
    try updateValue(columnIndex, x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateNull(columnName: String): Unit = {
    val ignore = lock.obtain()
    try updateNull(findColumn(columnName))
    finally ignore.close()
  }

  @throws[SQLException]
  def updateBoolean(columnName: String, x: Boolean): Unit = {
    val ignore = lock.obtain()
    try updateBoolean(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateByte(columnName: String, x: Byte): Unit = {
    val ignore = lock.obtain()
    try updateByte(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateShort(columnName: String, x: Short): Unit = {
    val ignore = lock.obtain()
    try updateShort(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateInt(columnName: String, x: Int): Unit = {
    val ignore = lock.obtain()
    try updateInt(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateLong(columnName: String, x: Long): Unit = {
    val ignore = lock.obtain()
    try updateLong(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateFloat(columnName: String, x: Float): Unit = {
    val ignore = lock.obtain()
    try updateFloat(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateDouble(columnName: String, x: Double): Unit = {
    val ignore = lock.obtain()
    try updateDouble(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateBigDecimal(columnName: String, x: JBigDecimal | Null): Unit = {
    val ignore = lock.obtain()
    try updateBigDecimal(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateString(columnName: String, x: String | Null): Unit = {
    val ignore = lock.obtain()
    try updateString(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateBytes(columnName: String, x: Array[Byte] | Null): Unit = {
    val ignore = lock.obtain()
    try updateBytes(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateDate(columnName: String, x: SqlDate | Null): Unit = {
    val ignore = lock.obtain()
    try updateDate(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateTime(columnName: String, x: SqlTime | Null): Unit = {
    val ignore = lock.obtain()
    try updateTime(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateTimestamp(columnName: String, x: SqlTimestamp | Null): Unit = {
    val ignore = lock.obtain()
    try updateTimestamp(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateAsciiStream(
      columnName: String,
      x: InputStream | Null,
      length: Int
  ): Unit = {
    val ignore = lock.obtain()
    try updateAsciiStream(findColumn(columnName), x, length)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateBinaryStream(
      columnName: String,
      x: InputStream | Null,
      length: Int
  ): Unit = {
    val ignore = lock.obtain()
    try updateBinaryStream(findColumn(columnName), x, length)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateCharacterStream(
      columnName: String,
      reader: Reader | Null,
      length: Int
  ): Unit = {
    val ignore = lock.obtain()
    try updateCharacterStream(findColumn(columnName), reader, length)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateObject(
      columnName: String,
      x: Object | Null,
      scale: Int
  ): Unit = {
    val ignore = lock.obtain()
    try updateObject(findColumn(columnName), x)
    finally ignore.close()
  }

  @throws[SQLException]
  def updateObject(columnName: String, x: Object | Null): Unit = {
    val ignore = lock.obtain()
    try updateObject(findColumn(columnName), x)
    finally ignore.close()
  }

  /** Is this ResultSet updateable? */
  @throws[SQLException]
  def isUpdateable(): Boolean = {
    checkClosed()

    if (resultsetconcurrency == ResultSet.CONCUR_READ_ONLY) {
      throw new PSQLException(
        GT.tr(
          "ResultSets with concurrency CONCUR_READ_ONLY cannot be updated."
        ),
        PSQLState.INVALID_CURSOR_STATE
      )
    }

    if (updateable) return true

    connection.getLogger().log(Level.FINE, "checking if rs is updateable")

    parseQuery()

    if (tableName == null) {
      connection.getLogger().log(Level.FINE, "tableName is not found")
      return false
    }
    if (!singleTable) {
      connection.getLogger().log(Level.FINE, "not a single table")
      return false
    }

    usingOID = false
    connection.getLogger().log(Level.FINE, "getting primary keys")

    // Primary key lookup via PgDatabaseMetaData.getPrimaryUniqueKeys is not yet
    // ported. Tests exercising updateable result sets will need this later.
    throw Driver.notImplemented(this.getClass(), "isUpdateable(primary keys)")
  }

  @throws[SQLException]
  def setAdaptiveFetch(adaptiveFetch: Boolean): Unit = {
    checkClosed()
    updateQueryInsideAdaptiveFetchCache(adaptiveFetch)
    this.adaptiveFetch = adaptiveFetch
  }

  private def updateQueryInsideAdaptiveFetchCache(
      newAdaptiveFetch: Boolean
  ): Unit = {
    if (Objects.nonNull(cursor)) {
      val resultCursor = cursor.nn
      if (!this.adaptiveFetch && newAdaptiveFetch) {
        connection
          .getQueryExecutor()
          .addQueryToAdaptiveFetchCache(true, resultCursor)
      }
      if (this.adaptiveFetch && !newAdaptiveFetch && Objects.nonNull(cursor)) {
        connection
          .getQueryExecutor()
          .removeQueryFromAdaptiveFetchCache(true, resultCursor)
      }
    }
  }

  @throws[SQLException]
  def getAdaptiveFetch(): Boolean = {
    checkClosed()
    adaptiveFetch
  }

  private def parseQuery(): Unit = {
    val oq = this.originalQuery
    if (oq == null) return
    val sql = oq.nn.toString(null)
    val st = new StringTokenizer(sql, " \r\t\n")
    var tableFound = false
    val tablesChecked = false
    var name: String = ""

    singleTable = true

    while (!tableFound && !tablesChecked && st.hasMoreTokens()) {
      name = st.nextToken().nn
      if ("from".equalsIgnoreCase(name)) {
        tableName = st.nextToken()
        if ("only".equalsIgnoreCase(tableName)) {
          tableName = st.nextToken()
          onlyTable = "ONLY "
        }
        tableFound = true
      }
    }
  }

  @throws[SQLException]
  private def setRowBufferColumn(
      rowBuffer: Tuple,
      columnIndex: Int,
      valueObject: Object | Null
  ): Unit = {
    valueObject match {
      case pg: PGobject =>
        val value = pg.getValue()
        rowBuffer.set(
          columnIndex,
          if (value == null) null else connection.encodeString(value)
        )
      case _ =>
        if (valueObject == null) {
          rowBuffer.set(columnIndex, null)
          return
        }
        (getSQLType(columnIndex + 1): @unchecked) match {
          case Types.BIT | Types.BOOLEAN =>
            rowBuffer.set(
              columnIndex,
              connection.encodeString(
                if (valueObject.asInstanceOf[java.lang.Boolean].booleanValue())
                  "t"
                else "f"
              )
            )
          case Types.DATE =>
            rowBuffer.set(
              columnIndex,
              connection.encodeString(
                getTimestampUtils().toString(
                  getDefaultCalendar(),
                  valueObject.asInstanceOf[SqlDate]
                )
              )
            )
          case Types.TIME =>
            rowBuffer.set(
              columnIndex,
              connection.encodeString(
                getTimestampUtils().toString(
                  getDefaultCalendar(),
                  valueObject.asInstanceOf[SqlTime]
                )
              )
            )
          case Types.TIMESTAMP =>
            rowBuffer.set(
              columnIndex,
              connection.encodeString(
                getTimestampUtils().toString(
                  getDefaultCalendar(),
                  valueObject.asInstanceOf[SqlTimestamp]
                )
              )
            )
          case Types.NULL =>
            // Should never happen?
            ()
          case Types.BINARY | Types.LONGVARBINARY | Types.VARBINARY =>
            if (isBinary(columnIndex + 1)) {
              rowBuffer.set(columnIndex, valueObject.asInstanceOf[Array[Byte]])
            } else {
              try {
                rowBuffer.set(
                  columnIndex,
                  PGbytea
                    .toPGString(valueObject.asInstanceOf[Array[Byte]])
                    .nn
                    .getBytes(connection.getEncoding().name())
                )
              } catch {
                case e: UnsupportedEncodingException =>
                  throw new PSQLException(
                    GT.tr(
                      "The JVM claims not to support the encoding: {0}",
                      connection.getEncoding().name()
                    ),
                    PSQLState.UNEXPECTED_ERROR,
                    e
                  )
              }
            }
          case _ =>
            rowBuffer.set(
              columnIndex,
              connection.encodeString(String.valueOf(valueObject))
            )
        }
    }
  }

  @throws[SQLException]
  private def updateRowBuffer(
      insertStatement: PreparedStatement | Null,
      rowBuffer: Tuple,
      updateValues: JMap[String, Object]
  ): Unit = {
    val it = updateValues.entrySet().iterator()
    while (it.hasNext()) {
      val entry = it.next().nn
      val columnIndex = findColumn(entry.getKey().nn) - 1
      val valueObject = entry.getValue()
      setRowBufferColumn(rowBuffer, columnIndex, valueObject)
    }

    if (insertStatement == null) return
    val generatedKeys = insertStatement.nn.getGeneratedKeys()
    try {
      generatedKeys.next()
      val pks = primaryKeys.nn
      val numKeys = pks.size()
      var i = 0
      while (i < numKeys) {
        val key = pks.get(i).nn
        val columnIndex = key.index - 1
        val valueObject = generatedKeys.getObject(key.name)
        setRowBufferColumn(rowBuffer, columnIndex, valueObject)
        i += 1
      }
    } finally {
      generatedKeys.close()
    }
  }

  class CursorResultHandler extends ResultHandlerBase {
    override def handleResultRows(
        fromQuery: Query,
        fields: Array[Field],
        tuples: JList[Tuple],
        cursor: ResultCursor | Null
    ): Unit = {
      PgResultSet.this.rows = tuples
      PgResultSet.this.cursor = cursor
    }

    override def handleCommandStatus(
        status: String,
        updateCount: Long,
        insertOID: Long
    ): Unit = {
      handleError(
        new PSQLException(
          GT.tr("Unexpected command status: {0}.", status),
          PSQLState.PROTOCOL_VIOLATION
        )
      )
    }

    @throws[SQLException]
    override def handleCompletion(): Unit = {
      val warning = getWarning()
      if (warning != null) {
        PgResultSet.this.addWarning(warning.nn)
      }
      super.handleCompletion()
    }
  }

  def getPGStatement(): BaseStatement = statement

  //
  // Backwards compatibility with PGRefCursorResultSet
  //

  private var refCursorName: String | Null = null

  def getRefCursor(): String | Null = refCursorName

  private def setRefCursor(refCursorName: String): Unit = {
    this.refCursorName = refCursorName
  }

  @throws[SQLException]
  def setFetchSize(rows: Int): Unit = {
    checkClosed()
    if (rows < 0) {
      throw new PSQLException(
        GT.tr("Fetch size must be a value greater than or equal to 0."),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    fetchSize = rows
  }

  @throws[SQLException]
  def getFetchSize(): Int = {
    checkClosed()
    if (adaptiveFetch) lastUsedFetchSize else fetchSize
  }

  @throws[SQLException]
  def getLastUsedFetchSize(): Int = {
    checkClosed()
    lastUsedFetchSize
  }

  @throws[SQLException]
  override def next(): Boolean = {
    checkClosed()
    val rowsRef = rows.nn

    if (onInsertRow) {
      throw new PSQLException(
        GT.tr("Can''t use relative move methods while on the insert row."),
        PSQLState.INVALID_CURSOR_STATE
      )
    }

    if (currentRow + 1 >= rowsRef.size()) {
      val cur = this.cursor
      if (cur == null || (maxRows > 0 && rowOffset + rowsRef.size() >= maxRows)) {
        currentRow = rowsRef.size()
        thisRow = null
        rowBuffer = null
        return false
      }

      rowOffset += rowsRef.size()

      var fetchRows = fetchSize
      val adaptiveFetchRows = connection
        .getQueryExecutor()
        .getAdaptiveFetchSize(adaptiveFetch, cur.nn)
      if (adaptiveFetchRows != -1) {
        fetchRows = adaptiveFetchRows
      }
      if (maxRows != 0) {
        if (fetchRows == 0 || rowOffset + fetchRows > maxRows) {
          fetchRows = maxRows - rowOffset
        }
      }

      connection
        .getQueryExecutor()
        .fetch(cur.nn, new CursorResultHandler(), fetchRows, adaptiveFetch)

      closeRefCursor()

      lastUsedFetchSize = fetchRows
      currentRow = 0

      if (rows == null || rows.nn.isEmpty()) {
        thisRow = null
        rowBuffer = null
        return false
      }
    } else {
      currentRow += 1
    }

    initRowBuffer()
    true
  }

  @throws[SQLException]
  override def close(): Unit = {
    try closeInternally()
    finally {
      statement.asInstanceOf[PgStatement].checkCompletion()
    }
  }

  @throws[SQLException]
  protected def closeInternally(): Unit = {
    rows = null
    thisRow = null
    rowBuffer = null
    JdbcBlackHole.close(deleteStatement)
    deleteStatement = null
    if (cursor != null) {
      cursor.nn.close()
      cursor = null
    }
    closeRefCursor()
  }

  @throws[SQLException]
  private def closeRefCursor(): Unit = {
    val name = this.refCursorName
    if (name == null || cursor != null) return
    try {
      if (connection.getTransactionState() == TransactionState.OPEN) {
        val sb = new StringBuilder("CLOSE ")
        Utils.escapeIdentifier(sb, name.nn)
        connection.execSQLUpdate(sb.toString())
      }
    } finally {
      this.refCursorName = null
    }
  }

  @throws[SQLException]
  override def wasNull(): Boolean = {
    checkClosed()
    wasNullFlag
  }

  @throws[SQLException]
  override def getString(columnIndex: Int): String = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getString columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return null.asInstanceOf[String]

    if (isBinary(columnIndex) && getSQLType(columnIndex) != Types.VARCHAR) {
      val field = fields(columnIndex - 1)
      val ts = getTimestampUtils()
      field.getOID() match {
        case Oid.TIME        => return ts.toString(ts.toLocalTimeBin(value.nn))
        case Oid.TIMETZ      => return ts.toStringOffsetTimeBin(value.nn)
        case Oid.DATE        => return ts.toString(ts.toLocalDateBin(value.nn))
        case Oid.TIMESTAMP   => return ts.toString(ts.toLocalDateTimeBin(value.nn))
        case Oid.TIMESTAMPTZ => return ts.toStringOffsetDateTime(value.nn)
        case _               => ()
      }
      thisRow.nn
      var obj = internalGetObject(columnIndex, field)
      if (obj == null) {
        obj = getObject(columnIndex)
        if (obj == null) return null.asInstanceOf[String]
        return obj.nn.toString()
      }
      if ("hstore" == getPGType(columnIndex)) {
        return HStoreConverter.toString(obj.asInstanceOf[JMap[?, ?]])
      }
      return trimString(columnIndex, obj.nn.toString())
    }

    val encoding = connection.getEncoding()
    try {
      trimString(columnIndex, encoding.decode(value.nn))
    } catch {
      case ioe: IOException =>
        throw new PSQLException(
          GT.tr(
            "Invalid character data was found.  This is most likely caused by stored data containing characters that are invalid for the character set the database was created in.  The most common example of this is storing 8bit data in a SQL_ASCII database."
          ),
          PSQLState.DATA_ERROR,
          ioe
        )
    }
  }

  @throws[SQLException]
  override def getBoolean(columnIndex: Int): Boolean = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getBoolean columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return false

    val col = columnIndex - 1
    if (Oid.BOOL == fields(col).getOID()) {
      val v = value.nn
      return (1 == v.length) &&
        ((116 == v(0) && !isBinary(columnIndex)) ||
          (1 == v(0) && isBinary(columnIndex)))
    }

    if (isBinary(columnIndex)) {
      return BooleanTypeUtil.castToBoolean(
        java.lang.Double.valueOf(
          PgResultSet.readDoubleValue(value.nn, fields(col).getOID(), "boolean")
        )
      )
    }

    val stringValue = getString(columnIndex).nn
    BooleanTypeUtil.castToBoolean(stringValue)
  }

  /** Helper method to check if boolean-to-numeric conversion should be
    * attempted.
    */
  private def tryConvertBooleanToNumeric(
      stringValue: String | Null,
      columnIndex: Int
  ): Int = {
    if (stringValue == null || stringValue.nn.isEmpty()) return -1

    if (convertBooleanToNumericCache == null) {
      convertBooleanToNumericCache =
        java.lang.Boolean.valueOf(connection.getConvertBooleanToNumeric())
    }

    if (!convertBooleanToNumericCache.nn.booleanValue()) return -1

    val trimmed = stringValue.nn.trim().nn
    if (trimmed.isEmpty()) return -1

    val col = columnIndex - 1
    val isBooleanColumn = fields(col).getOID() == Oid.BOOL

    if (isBooleanColumn && trimmed.length() == 1) {
      val c = trimmed.charAt(0)
      if (c == 't') return 1
      if (c == 'f') return 0
    }

    -1
  }

  @throws[SQLException]
  def getByte(columnIndex: Int): Byte = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getByte columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return 0.toByte

    if (isBinary(columnIndex)) {
      val col = columnIndex - 1
      return PgResultSet
        .readLongValue(
          value.nn,
          fields(col).getOID(),
          java.lang.Byte.MIN_VALUE.toLong,
          java.lang.Byte.MAX_VALUE.toLong,
          "byte"
        )
        .toByte
    }

    val encoding = connection.getEncoding()
    if (encoding.hasAsciiNumbers()) {
      try {
        return NumberParser
          .getFastLong(
            value.nn,
            java.lang.Byte.MIN_VALUE.toLong,
            java.lang.Byte.MAX_VALUE.toLong
          )
          .toByte
      } catch {
        case _: NumberFormatException => // fall through
      }
    }

    val s0 = getString(columnIndex)
    if (s0 != null) {
      val s = s0.nn.trim().nn
      if (s.isEmpty()) return 0.toByte
      try {
        return java.lang.Byte.parseByte(s)
      } catch {
        case _: NumberFormatException =>
          val booleanValue = tryConvertBooleanToNumeric(s, columnIndex)
          if (booleanValue != -1) return booleanValue.toByte
          try {
            val n = new JBigDecimal(s)
            val i = n.toBigInteger().nn
            val gt = i.compareTo(PgResultSet.BYTEMAX)
            val lt = i.compareTo(PgResultSet.BYTEMIN)
            if (gt > 0 || lt < 0) {
              throw new PSQLException(
                GT.tr("Bad value for type {0} : {1}", "byte", s),
                PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
              )
            }
            return i.byteValue()
          } catch {
            case _: NumberFormatException =>
              throw new PSQLException(
                GT.tr("Bad value for type {0} : {1}", "byte", s),
                PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
              )
          }
      }
    }
    0.toByte
  }

  @throws[SQLException]
  override def getShort(columnIndex: Int): Short = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getShort columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return 0.toShort

    if (isBinary(columnIndex)) {
      val col = columnIndex - 1
      val oid = fields(col).getOID()
      if (oid == Oid.INT2) {
        return ByteConverter.int2(value.nn, 0)
      }
      return PgResultSet
        .readLongValue(
          value.nn,
          oid,
          java.lang.Short.MIN_VALUE.toLong,
          java.lang.Short.MAX_VALUE.toLong,
          "short"
        )
        .toShort
    }
    val encoding = connection.getEncoding()
    if (encoding.hasAsciiNumbers()) {
      try {
        return NumberParser
          .getFastLong(
            value.nn,
            java.lang.Short.MIN_VALUE.toLong,
            java.lang.Short.MAX_VALUE.toLong
          )
          .toShort
      } catch {
        case _: NumberFormatException => // fall through
      }
    }
    val s = getFixedString(columnIndex)
    val booleanValue = tryConvertBooleanToNumeric(s, columnIndex)
    if (booleanValue != -1) return booleanValue.toShort

    PgResultSet.toShort(s)
  }

  @throws[SQLException]
  override def getInt(columnIndex: Int): Int = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getInt columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return 0

    if (isBinary(columnIndex)) {
      val col = columnIndex - 1
      val oid = fields(col).getOID()
      if (oid == Oid.INT4) {
        return ByteConverter.int4(value.nn, 0)
      }
      return PgResultSet
        .readLongValue(
          value.nn,
          oid,
          java.lang.Integer.MIN_VALUE.toLong,
          java.lang.Integer.MAX_VALUE.toLong,
          "int"
        )
        .toInt
    }

    val encoding = connection.getEncoding()
    if (encoding.hasAsciiNumbers()) {
      try {
        return NumberParser
          .getFastLong(
            value.nn,
            java.lang.Integer.MIN_VALUE.toLong,
            java.lang.Integer.MAX_VALUE.toLong
          )
          .toInt
      } catch {
        case _: NumberFormatException => // fall through
      }
    }
    val s = getFixedString(columnIndex)
    val booleanValue = tryConvertBooleanToNumeric(s, columnIndex)
    if (booleanValue != -1) return booleanValue

    PgResultSet.toInt(s)
  }

  @throws[SQLException]
  override def getLong(columnIndex: Int): Long = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getLong columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return 0L

    if (isBinary(columnIndex)) {
      val col = columnIndex - 1
      val oid = fields(col).getOID()
      if (oid == Oid.INT8) {
        return ByteConverter.int8(value.nn, 0)
      }
      return PgResultSet.readLongValue(
        value.nn,
        oid,
        java.lang.Long.MIN_VALUE,
        java.lang.Long.MAX_VALUE,
        "long"
      )
    }

    val encoding = connection.getEncoding()
    if (encoding.hasAsciiNumbers()) {
      try {
        return NumberParser.getFastLong(
          value.nn,
          java.lang.Long.MIN_VALUE,
          java.lang.Long.MAX_VALUE
        )
      } catch {
        case _: NumberFormatException => // fall through
      }
    }
    val s = getFixedString(columnIndex)
    val booleanValue = tryConvertBooleanToNumeric(s, columnIndex)
    if (booleanValue != -1) return booleanValue.toLong

    PgResultSet.toLong(s)
  }

  @throws[SQLException]
  override def getFloat(columnIndex: Int): Float = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getFloat columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return 0.0f

    if (isBinary(columnIndex)) {
      val col = columnIndex - 1
      val oid = fields(col).getOID()
      if (oid == Oid.FLOAT4) {
        return ByteConverter.float4(value.nn, 0)
      }
      return PgResultSet.readDoubleValue(value.nn, oid, "float").toFloat
    }

    val s = getFixedString(columnIndex)
    val booleanValue = tryConvertBooleanToNumeric(s, columnIndex)
    if (booleanValue != -1) return booleanValue.toFloat

    PgResultSet.toFloat(s)
  }

  @throws[SQLException]
  override def getDouble(columnIndex: Int): Double = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getDouble columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return 0.0

    if (isBinary(columnIndex)) {
      val col = columnIndex - 1
      val oid = fields(col).getOID()
      if (oid == Oid.FLOAT8) {
        return ByteConverter.float8(value.nn, 0)
      }
      return PgResultSet.readDoubleValue(value.nn, oid, "double")
    }

    val s = getFixedString(columnIndex)
    val booleanValue = tryConvertBooleanToNumeric(s, columnIndex)
    if (booleanValue != -1) return booleanValue.toDouble

    PgResultSet.toDouble(s)
  }

  @throws[SQLException]
  def getBigDecimal(columnIndex: Int, scale: Int): JBigDecimal | Null = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getBigDecimal columnIndex: {0}", columnIndex)
    getNumeric(columnIndex, scale, false).asInstanceOf[JBigDecimal | Null]
  }

  @throws[SQLException]
  private def getNumeric(
      columnIndex: Int,
      scale: Int,
      allowSpecial: Boolean
  ): Number | Null = {
    val value = getRawValue(columnIndex)
    if (value == null) return null

    if (isBinary(columnIndex)) {
      val sqlType = getSQLType(columnIndex)
      if (sqlType != Types.NUMERIC && sqlType != Types.DECIMAL) {
        val obj = internalGetObject(columnIndex, fields(columnIndex - 1))
        if (obj == null) return null
        obj match {
          case _: java.lang.Long | _: java.lang.Integer | _: java.lang.Byte =>
            var res = JBigDecimal.valueOf(obj.asInstanceOf[Number].longValue())
            res = PgResultSet.scaleBigDecimal(res, scale)
            return res
          case _ =>
            return PgResultSet.toBigDecimal(
              PgResultSet.trimMoney(String.valueOf(obj)),
              scale
            )
        }
      } else {
        val num = ByteConverter.numeric(value.nn)
        if (!allowSpecial && num.isInstanceOf[java.lang.Double]) {
          val valStr = java.lang.Double.toString(num.doubleValue())
          throw new PSQLException(
            GT.tr("Bad value for type {0} : {1}", "BigDecimal", valStr),
            PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
          )
        }
        return num
      }
    }

    val encoding = connection.getEncoding()
    if (encoding.hasAsciiNumbers()) {
      try {
        var res = PgResultSet.getFastBigDecimal(value.nn)
        res = PgResultSet.scaleBigDecimal(res, scale)
        return res
      } catch {
        case _: NumberFormatException => // fall through
      }
    }

    val stringValue = getFixedString(columnIndex)
    val booleanValue = tryConvertBooleanToNumeric(stringValue, columnIndex)
    if (booleanValue != -1) {
      val res = JBigDecimal.valueOf(booleanValue.toLong)
      return PgResultSet.scaleBigDecimal(res, scale)
    }

    if (allowSpecial) {
      if ("NaN".equalsIgnoreCase(stringValue))
        return java.lang.Double.valueOf(Double.NaN)
      else if ("Infinity".equalsIgnoreCase(stringValue))
        return java.lang.Double.valueOf(Double.PositiveInfinity)
      else if ("-Infinity".equalsIgnoreCase(stringValue))
        return java.lang.Double.valueOf(Double.NegativeInfinity)
    }
    PgResultSet.toBigDecimal(stringValue, scale)
  }

  @throws[SQLException]
  override def getBytes(columnIndex: Int): Array[Byte] = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getBytes columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return null.asInstanceOf[Array[Byte]]

    if (isBinary(columnIndex)) {
      return value.nn
    }
    if (fields(columnIndex - 1).getOID() == Oid.BYTEA) {
      return trimBytes(columnIndex, PGbytea.toBytes(value.nn).nn)
    } else {
      return trimBytes(columnIndex, value.nn)
    }
  }

  @throws[SQLException]
  def getDate(columnIndex: Int): SqlDate | Null = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getDate columnIndex: {0}", columnIndex)
    getDate(columnIndex, null)
  }

  @throws[SQLException]
  def getTime(columnIndex: Int): SqlTime | Null = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getTime columnIndex: {0}", columnIndex)
    getTime(columnIndex, null)
  }

  @throws[SQLException]
  def getTimestamp(columnIndex: Int): SqlTimestamp | Null = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getTimestamp columnIndex: {0}", columnIndex)
    getTimestamp(columnIndex, null)
  }

  @throws[SQLException]
  def getAsciiStream(columnIndex: Int): InputStream | Null = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getAsciiStream columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return null
    val stringValue = getString(columnIndex).nn
    new ByteArrayInputStream(stringValue.getBytes(StandardCharsets.US_ASCII))
  }

  @throws[SQLException]
  def getUnicodeStream(columnIndex: Int): InputStream | Null = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getUnicodeStream columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return null
    val stringValue = getString(columnIndex).nn
    new ByteArrayInputStream(stringValue.getBytes(StandardCharsets.UTF_8))
  }

  @throws[SQLException]
  def getBinaryStream(columnIndex: Int): InputStream | Null = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getBinaryStream columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return null
    val b = getBytes(columnIndex)
    if (b != null) new ByteArrayInputStream(b) else null
  }

  @throws[SQLException]
  override def getString(columnName: String): String =
    getString(findColumn(columnName))

  @throws[SQLException]
  override def getBoolean(columnName: String): Boolean =
    getBoolean(findColumn(columnName))

  @throws[SQLException]
  def getByte(columnName: String): Byte =
    getByte(findColumn(columnName))

  @throws[SQLException]
  override def getShort(columnName: String): Short =
    getShort(findColumn(columnName))

  @throws[SQLException]
  override def getInt(columnName: String): Int =
    getInt(findColumn(columnName))

  @throws[SQLException]
  override def getLong(columnName: String): Long =
    getLong(findColumn(columnName))

  @throws[SQLException]
  override def getFloat(columnName: String): Float =
    getFloat(findColumn(columnName))

  @throws[SQLException]
  override def getDouble(columnName: String): Double =
    getDouble(findColumn(columnName))

  @throws[SQLException]
  def getBigDecimal(columnName: String, scale: Int): JBigDecimal | Null =
    getBigDecimal(findColumn(columnName), scale)

  @throws[SQLException]
  override def getBytes(columnName: String): Array[Byte] =
    getBytes(findColumn(columnName))

  @throws[SQLException]
  def getDate(columnName: String): SqlDate | Null =
    getDate(findColumn(columnName), null)

  @throws[SQLException]
  def getTime(columnName: String): SqlTime | Null =
    getTime(findColumn(columnName), null)

  @throws[SQLException]
  def getTimestamp(columnName: String): SqlTimestamp | Null =
    getTimestamp(findColumn(columnName), null)

  @throws[SQLException]
  def getAsciiStream(columnName: String): InputStream | Null =
    getAsciiStream(findColumn(columnName))

  @throws[SQLException]
  def getUnicodeStream(columnName: String): InputStream | Null =
    getUnicodeStream(findColumn(columnName))

  @throws[SQLException]
  def getBinaryStream(columnName: String): InputStream | Null =
    getBinaryStream(findColumn(columnName))

  @throws[SQLException]
  def getWarnings(): SQLWarning | Null = {
    checkClosed()
    warnings
  }

  @throws[SQLException]
  def clearWarnings(): Unit = {
    checkClosed()
    warnings = null
  }

  protected def addWarning(warnings: SQLWarning): Unit = {
    if (this.warnings != null) {
      this.warnings.nn.setNextWarning(warnings)
    } else {
      this.warnings = warnings
    }
  }

  @throws[SQLException]
  def getCursorName(): String | Null = {
    checkClosed()
    null
  }

  @throws[SQLException]
  def getObject(columnIndex: Int): Object | Null = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getObject columnIndex: {0}", columnIndex)
    val value = getRawValue(columnIndex)
    if (value == null) return null

    val field = fields(columnIndex - 1)
    if (field == null) {
      wasNullFlag = true
      return null
    }

    val result = internalGetObject(columnIndex, field)
    if (result != null) return result

    if (isBinary(columnIndex)) {
      return connection.getObject(getPGType(columnIndex), null, value.nn)
    }
    val stringValue = getString(columnIndex).nn
    connection.getObject(getPGType(columnIndex), stringValue, null)
  }

  @throws[SQLException]
  def getObject(columnName: String): Object | Null =
    getObject(findColumn(columnName))

  @throws[SQLException]
  override def findColumn(columnName: String): Int = {
    checkClosed()
    val col = findColumnIndex(columnName)
    if (col == 0) {
      throw new PSQLException(
        GT.tr(
          "The column name {0} was not found in this ResultSet.",
          columnName
        ),
        PSQLState.UNDEFINED_COLUMN
      )
    }
    col
  }

  private def findColumnIndex(columnName: String): Int = {
    if (columnNameIndexMap == null) {
      if (originalQuery != null) {
        columnNameIndexMap = originalQuery.nn.getResultSetColumnNameIndexMap()
      }
      if (columnNameIndexMap == null) {
        columnNameIndexMap = PgResultSet
          .createColumnNameIndexMap(
            fields,
            connection.isColumnSanitiserDisabled()
          )
      }
    }

    val map = columnNameIndexMap.nn
    var index = map.get(columnName)
    if (index != null) return index.nn.intValue()

    index = map.get(columnName.toLowerCase(Locale.US))
    if (index != null) {
      map.put(columnName, index.nn)
      return index.nn.intValue()
    }

    index = map.get(columnName.toUpperCase(Locale.US))
    if (index != null) {
      map.put(columnName, index.nn)
      return index.nn.intValue()
    }

    0
  }

  /** Returns the OID of a field. */
  def getColumnOID(field: Int): Int =
    fields(field - 1).getOID()

  /** Fix get*() methods on Money fields. */
  @throws[SQLException]
  def getFixedString(col: Int): String | Null = {
    val stringValue = getString(col).nn
    PgResultSet.trimMoney(stringValue)
  }

  @throws[SQLException]
  protected def getPGType(column: Int): String = {
    val field = fields(column - 1)
    initSqlType(field)
    field.getPGType()
  }

  @throws[SQLException]
  protected def getSQLType(column: Int): Int = {
    val field = fields(column - 1)
    initSqlType(field)
    field.getSQLType()
  }

  @throws[SQLException]
  private def initSqlType(field: Field): Unit = {
    if (field.isTypeInitialized()) return
    val typeInfo = connection.getTypeInfo()
    val oid = field.getOID()
    val pgType = typeInfo.getPGType(oid).nn
    val sqlType = typeInfo.getSQLType(pgType)
    field.setSQLType(sqlType)
    field.setPGType(pgType)
  }

  @throws[SQLException]
  private def checkUpdateable(): Unit = {
    checkClosed()
    if (!isUpdateable()) {
      throw new PSQLException(
        GT.tr(
          "ResultSet is not updateable.  The query that generated this result set must select only one table, and must select all primary keys from that table. See the JDBC 2.1 API Specification, section 5.6 for more details."
        ),
        PSQLState.INVALID_CURSOR_STATE
      )
    }
    if (updateValues == null) {
      updateValues = new HashMap[String, Object](
        (fields.length / 0.75).toInt,
        0.75f
      )
    }
    rows.nn
  }

  @throws[SQLException]
  protected def checkClosed(): Unit = {
    if (rows == null) {
      throw new PSQLException(
        GT.tr("This ResultSet is closed."),
        PSQLState.OBJECT_NOT_IN_STATE
      )
    }
  }

  protected def isResultSetClosed(): Boolean = rows == null

  @throws[SQLException]
  protected def checkColumnIndex(column: Int): Unit = {
    if (column < 1 || column > fields.length) {
      throw new PSQLException(
        GT.tr(
          "The column index is out of range: {0}, number of columns: {1}.",
          java.lang.Integer.valueOf(column),
          java.lang.Integer.valueOf(fields.length)
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
  }

  @throws[SQLException]
  protected def getRawValue(column: Int): Array[Byte] | Null = {
    checkClosed()
    if (thisRow == null) {
      throw new PSQLException(
        GT.tr(
          "ResultSet not positioned properly, perhaps you need to call next."
        ),
        PSQLState.INVALID_CURSOR_STATE
      )
    }
    checkColumnIndex(column)
    val bytes = thisRow.nn.get(column - 1)
    wasNullFlag = bytes == null
    bytes
  }

  protected def isBinary(column: Int): Boolean =
    fields(column - 1).getFormat() == Field.BINARY_FORMAT

  // ----------------- Helpers -------------------

  private def initRowBuffer(): Unit = {
    thisRow = rows.nn.get(currentRow)
    if (resultsetconcurrency == ResultSet.CONCUR_UPDATABLE) {
      rowBuffer = thisRow.nn.updateableCopy()
    } else {
      rowBuffer = null
    }
  }

  @throws[SQLException]
  private def isColumnTrimmable(columnIndex: Int): Boolean = {
    getSQLType(columnIndex) match {
      case Types.CHAR | Types.VARCHAR | Types.LONGVARCHAR |
          Types.BINARY | Types.VARBINARY | Types.LONGVARBINARY =>
        true
      case _ => false
    }
  }

  @throws[SQLException]
  private def trimBytes(columnIndex: Int, bytes: Array[Byte]): Array[Byte] = {
    if (
      maxFieldSize > 0 && bytes.length > maxFieldSize && isColumnTrimmable(
        columnIndex
      )
    ) {
      val newBytes = new Array[Byte](maxFieldSize)
      System.arraycopy(bytes, 0, newBytes, 0, maxFieldSize)
      newBytes
    } else {
      bytes
    }
  }

  @throws[SQLException]
  private def trimString(columnIndex: Int, string: String): String = {
    if (
      maxFieldSize > 0 && string.length() > maxFieldSize && isColumnTrimmable(
        columnIndex
      )
    ) {
      string.substring(0, maxFieldSize).nn
    } else {
      string
    }
  }

  @throws[SQLException]
  protected def updateValue(columnIndex: Int, value: Object | Null): Unit = {
    checkUpdateable()

    if (
      !onInsertRow && (isBeforeFirst() || isAfterLast() || rows.nn.isEmpty())
    ) {
      throw new PSQLException(
        GT.tr(
          "Cannot update the ResultSet because it is either before the start or after the end of the results."
        ),
        PSQLState.INVALID_CURSOR_STATE
      )
    }

    checkColumnIndex(columnIndex)

    doingUpdates = !onInsertRow
    if (value == null) {
      updateNull(columnIndex)
    } else {
      val md = getMetaData().asInstanceOf[org.postgresql.PGResultSetMetaData]
      updateValues.nn.put(md.getBaseColumnName(columnIndex), value)
    }
  }

  @throws[SQLException]
  protected def getUUID(data: String): Object = {
    try UUID.fromString(data)
    catch {
      case iae: IllegalArgumentException =>
        throw new PSQLException(
          GT.tr("Invalid UUID data."),
          PSQLState.INVALID_PARAMETER_VALUE,
          iae
        )
    }
  }

  @throws[SQLException]
  protected def getUUID(data: Array[Byte]): Object = {
    new UUID(ByteConverter.int8(data, 0), ByteConverter.int8(data, 8))
  }

  private class PrimaryKey(val index: Int, val name: String) {
    @throws[SQLException]
    def getValue(): Object | Null = getObject(index)
  }

  /** Used to add rows to an already existing ResultSet (e.g. generated keys). */
  def addRows(tuples: JList[Tuple]): Unit = {
    rows.nn.addAll(tuples)
  }

  @throws[SQLException]
  def updateRef(columnIndex: Int, x: java.sql.Ref | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "updateRef(int,Ref)")

  @throws[SQLException]
  def updateRef(columnName: String, x: java.sql.Ref | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "updateRef(String,Ref)")

  @throws[SQLException]
  def updateBlob(columnIndex: Int, x: Blob | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "updateBlob(int,Blob)")

  @throws[SQLException]
  def updateBlob(columnName: String, x: Blob | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "updateBlob(String,Blob)")

  @throws[SQLException]
  def updateClob(columnIndex: Int, x: Clob | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "updateClob(int,Clob)")

  @throws[SQLException]
  def updateClob(columnName: String, x: Clob | Null): Unit =
    throw Driver.notImplemented(this.getClass(), "updateClob(String,Clob)")

  @throws[SQLException]
  def updateArray(columnIndex: Int, x: SqlArray | Null): Unit =
    updateObject(columnIndex, x)

  @throws[SQLException]
  def updateArray(columnName: String, x: SqlArray | Null): Unit =
    updateArray(findColumn(columnName), x)

  @throws[SQLException]
  def getObject[T](columnIndex: Int, `type`: Class[T]): T = {
    if (`type` == null) throw new SQLException("type is null")
    val sqlType = getSQLType(columnIndex)
    if (`type` == classOf[JBigDecimal]) {
      if (sqlType == Types.NUMERIC || sqlType == Types.DECIMAL) {
        return `type`.cast(getBigDecimal(columnIndex))
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[String]) {
      if (sqlType == Types.CHAR || sqlType == Types.VARCHAR) {
        return `type`.cast(getString(columnIndex))
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[java.lang.Boolean]) {
      if (sqlType == Types.BOOLEAN || sqlType == Types.BIT) {
        val booleanValue = getBoolean(columnIndex)
        if (wasNull()) return null.asInstanceOf[T]
        return `type`.cast(java.lang.Boolean.valueOf(booleanValue))
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[java.lang.Short]) {
      if (sqlType == Types.SMALLINT) {
        val shortValue = getShort(columnIndex)
        if (wasNull()) return null.asInstanceOf[T]
        return `type`.cast(java.lang.Short.valueOf(shortValue))
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[java.lang.Integer]) {
      if (sqlType == Types.INTEGER || sqlType == Types.SMALLINT) {
        val intValue = getInt(columnIndex)
        if (wasNull()) return null.asInstanceOf[T]
        return `type`.cast(java.lang.Integer.valueOf(intValue))
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[java.lang.Long]) {
      if (sqlType == Types.BIGINT) {
        val longValue = getLong(columnIndex)
        if (wasNull()) return null.asInstanceOf[T]
        return `type`.cast(java.lang.Long.valueOf(longValue))
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[JBigInteger]) {
      if (sqlType == Types.BIGINT) {
        val longValue = getLong(columnIndex)
        if (wasNull()) return null.asInstanceOf[T]
        return `type`.cast(JBigInteger.valueOf(longValue))
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[java.lang.Float]) {
      if (sqlType == Types.REAL) {
        val floatValue = getFloat(columnIndex)
        if (wasNull()) return null.asInstanceOf[T]
        return `type`.cast(java.lang.Float.valueOf(floatValue))
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[java.lang.Double]) {
      if (sqlType == Types.FLOAT || sqlType == Types.DOUBLE) {
        val doubleValue = getDouble(columnIndex)
        if (wasNull()) return null.asInstanceOf[T]
        return `type`.cast(java.lang.Double.valueOf(doubleValue))
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[SqlDate]) {
      if (sqlType == Types.DATE) return `type`.cast(getDate(columnIndex))
      else
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    } else if (`type` == classOf[SqlTime]) {
      if (sqlType == Types.TIME) return `type`.cast(getTime(columnIndex))
      else
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    } else if (`type` == classOf[SqlTimestamp]) {
      if (sqlType == Types.TIMESTAMP || sqlType == Types.TIMESTAMP_WITH_TIMEZONE)
        return `type`.cast(getTimestamp(columnIndex))
      else
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    } else if (`type` == classOf[Calendar]) {
      if (sqlType == Types.TIMESTAMP || sqlType == Types.TIMESTAMP_WITH_TIMEZONE) {
        val timestampValue = getTimestamp(columnIndex)
        if (timestampValue == null) return null.asInstanceOf[T]
        val calendar = Calendar.getInstance(getDefaultCalendar().getTimeZone())
        calendar.setTimeInMillis(timestampValue.nn.getTime())
        return `type`.cast(calendar)
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[Blob]) {
      if (sqlType == Types.BLOB || sqlType == Types.BINARY || sqlType == Types.BIGINT)
        return `type`.cast(getBlob(columnIndex))
      else
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    } else if (`type` == classOf[Clob]) {
      if (sqlType == Types.CLOB || sqlType == Types.BIGINT)
        return `type`.cast(getClob(columnIndex))
      else
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    } else if (`type` == classOf[Array[Byte]]) {
      if (sqlType == Types.BINARY || sqlType == Types.VARBINARY || sqlType == Types.LONGVARBINARY)
        return `type`.cast(getBytes(columnIndex))
      else
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    } else if (`type` == classOf[java.util.Date]) {
      if (sqlType == Types.TIMESTAMP) {
        val timestamp = getTimestamp(columnIndex)
        if (timestamp == null) return null.asInstanceOf[T]
        val res = new java.util.Date(timestamp.nn.getTime())
        return `type`.cast(res)
      } else {
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else if (`type` == classOf[SqlArray]) {
      if (sqlType == Types.ARRAY) return `type`.cast(getArray(columnIndex))
      else
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    } else if (`type` == classOf[SQLXML]) {
      if (sqlType == Types.SQLXML) return `type`.cast(getSQLXML(columnIndex))
      else
        throw new PSQLException(
          GT.tr(
            "conversion to {0} from {1} not supported",
            `type`,
            getPGType(columnIndex)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    } else if (`type` == classOf[UUID]) {
      return `type`.cast(getObject(columnIndex))
    } else if (`type` == classOf[InetAddress]) {
      val inetText = getString(columnIndex)
      if (inetText == null) return null.asInstanceOf[T]
      val slash = inetText.nn.indexOf("/")
      try {
        return `type`.cast(
          InetAddress.getByName(
            if (slash < 0) inetText.nn else inetText.nn.substring(0, slash)
          )
        )
      } catch {
        case ex: UnknownHostException =>
          throw new PSQLException(
            GT.tr("Invalid Inet data."),
            PSQLState.INVALID_PARAMETER_VALUE,
            ex
          )
      }
    } else if (`type` == classOf[LocalDate]) {
      return `type`.cast(getLocalDate(columnIndex))
    } else if (`type` == classOf[LocalTime]) {
      return `type`.cast(getLocalTime(columnIndex))
    } else if (`type` == classOf[LocalDateTime]) {
      return `type`.cast(getLocalDateTime(columnIndex))
    } else if (`type` == classOf[OffsetDateTime]) {
      return `type`.cast(getOffsetDateTime(columnIndex))
    } else if (`type` == classOf[OffsetTime]) {
      return `type`.cast(getOffsetTime(columnIndex))
    } else if (classOf[PGobject].isAssignableFrom(`type`)) {
      val obj: Object | Null =
        if (isBinary(columnIndex)) {
          val byteValue = thisRow.nn.get(columnIndex - 1)
          connection.getObject(getPGType(columnIndex), null, byteValue)
        } else {
          connection.getObject(getPGType(columnIndex), getString(columnIndex), null)
        }
      return `type`.cast(obj)
    }
    throw new PSQLException(
      GT.tr(
        "conversion to {0} from {1} not supported",
        `type`,
        getPGType(columnIndex)
      ),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }

  @throws[SQLException]
  def getObject[T](columnLabel: String, `type`: Class[T]): T =
    getObject(findColumn(columnLabel), `type`)

  @throws[SQLException]
  def getObject(
      s: String,
      map: JMap[String, Class[?]] | Null
  ): Object | Null =
    getObjectImpl(s, map)

  @throws[SQLException]
  def getObject(
      i: Int,
      map: JMap[String, Class[?]] | Null
  ): Object | Null =
    getObjectImpl(i, map)

  @throws[SQLException]
  def getHoldability(): Int =
    throw Driver.notImplemented(this.getClass(), "getHoldability()")

  @throws[SQLException]
  def isClosed(): Boolean = rows == null

  @throws[SQLException]
  def getSQLXML(columnIndex: Int): SQLXML | Null = {
    connection
      .getLogger()
      .log(Level.FINEST, "  getSQLXML columnIndex: {0}", columnIndex)
    val data = getString(columnIndex)
    if (data == null) return null
    new PgSQLXML(connection, data.nn) {
      def free(): Unit = throw new SQLFeatureNotSupportedException()
      def getBinaryStream(): java.io.InputStream =
        throw new SQLFeatureNotSupportedException()
      def getCharacterStream(): java.io.Reader =
        throw new SQLFeatureNotSupportedException()
      def getSource[T <: javax.xml.transform.Source](
          sourceClass: Class[T] | Null
      ): T = throw new SQLFeatureNotSupportedException()
      def getString(): String = throw new SQLFeatureNotSupportedException()
      def setBinaryStream(): java.io.OutputStream =
        throw new SQLFeatureNotSupportedException()
      def setCharacterStream(): java.io.Writer =
        throw new SQLFeatureNotSupportedException()
      def setResult[T <: javax.xml.transform.Result](
          resultClass: Class[T] | Null
      ): T = throw new SQLFeatureNotSupportedException()
      def setString(value: String | Null): Unit =
        throw new SQLFeatureNotSupportedException()
    }
  }

  @throws[SQLException]
  def getSQLXML(columnName: String): SQLXML | Null =
    getSQLXML(findColumn(columnName))

  @throws[SQLException]
  def updateSQLXML(columnIndex: Int, xmlObject: SQLXML | Null): Unit =
    updateValue(columnIndex, xmlObject)

  @throws[SQLException]
  def updateSQLXML(columnName: String, xmlObject: SQLXML | Null): Unit =
    updateSQLXML(findColumn(columnName), xmlObject)

  @throws[SQLException]
  def isWrapperFor(iface: Class[?]): Boolean =
    iface.isAssignableFrom(getClass())

  @throws[SQLException]
  def unwrap[T](iface: Class[T]): T = {
    if (iface.isAssignableFrom(getClass())) {
      iface.cast(this)
    } else {
      throw new SQLException("Cannot unwrap to " + iface.getName())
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

  private def getTimestampUtils(): TimestampUtils = {
    if (timestampUtils == null) {
      timestampUtils = new TimestampUtils(
        !connection.getQueryExecutor().getIntegerDateTimes(),
        new QueryExecutorTimeZoneProvider(connection.getQueryExecutor())
          .asInstanceOf[Provider[TimeZone]]
      )
    }
    timestampUtils.nn
  }

  protected def upperCaseFieldLabels(): PgResultSet = {
    var i = 0
    while (i < fields.length) {
      fields(i).upperCaseLabel()
      i += 1
    }
    this
  }

  // ========================================================================
  // JDBC 4.x methods inherited from java.sql.ResultSet (Scala Native javalib)
  // that pgjdbc's PgResultSet.java does not override. Stubbed here so this
  // class can remain concrete. They throw SQLFeatureNotSupportedException to
  // match the JDBC spec expectation for "optional" methods.
  // ========================================================================
  private def nsfe(name: String): java.sql.SQLFeatureNotSupportedException =
    new java.sql.SQLFeatureNotSupportedException(
      s"$name is not supported"
    )

  override def getNCharacterStream(columnIndex: Int): Reader =
    throw nsfe("getNCharacterStream(int)")
  override def getNCharacterStream(columnLabel: String): Reader =
    throw nsfe("getNCharacterStream(String)")
  override def getNClob(columnIndex: Int): java.sql.NClob =
    throw nsfe("getNClob(int)")
  override def getNClob(columnLabel: String): java.sql.NClob =
    throw nsfe("getNClob(String)")
  override def getNString(columnIndex: Int): String =
    throw nsfe("getNString(int)")
  override def getNString(columnLabel: String): String =
    throw nsfe("getNString(String)")
  override def getRowId(columnIndex: Int): java.sql.RowId =
    throw nsfe("getRowId(int)")
  override def getRowId(columnLabel: String): java.sql.RowId =
    throw nsfe("getRowId(String)")

  override def updateAsciiStream(
      columnIndex: Int,
      x: java.io.InputStream,
      length: Long
  ): Unit = throw nsfe("updateAsciiStream(int,InputStream,long)")
  override def updateAsciiStream(
      columnLabel: String,
      x: java.io.InputStream,
      length: Long
  ): Unit = throw nsfe("updateAsciiStream(String,InputStream,long)")
  override def updateAsciiStream(
      columnIndex: Int,
      x: java.io.InputStream
  ): Unit = throw nsfe("updateAsciiStream(int,InputStream)")
  override def updateAsciiStream(
      columnLabel: String,
      x: java.io.InputStream
  ): Unit = throw nsfe("updateAsciiStream(String,InputStream)")

  override def updateBinaryStream(
      columnIndex: Int,
      x: java.io.InputStream,
      length: Long
  ): Unit = throw nsfe("updateBinaryStream(int,InputStream,long)")
  override def updateBinaryStream(
      columnLabel: String,
      x: java.io.InputStream,
      length: Long
  ): Unit = throw nsfe("updateBinaryStream(String,InputStream,long)")
  override def updateBinaryStream(
      columnIndex: Int,
      x: java.io.InputStream
  ): Unit = throw nsfe("updateBinaryStream(int,InputStream)")
  override def updateBinaryStream(
      columnLabel: String,
      x: java.io.InputStream
  ): Unit = throw nsfe("updateBinaryStream(String,InputStream)")

  override def updateBlob(
      columnIndex: Int,
      inputStream: java.io.InputStream,
      length: Long
  ): Unit = throw nsfe("updateBlob(int,InputStream,long)")
  override def updateBlob(
      columnLabel: String,
      inputStream: java.io.InputStream,
      length: Long
  ): Unit = throw nsfe("updateBlob(String,InputStream,long)")
  override def updateBlob(
      columnIndex: Int,
      inputStream: java.io.InputStream
  ): Unit = throw nsfe("updateBlob(int,InputStream)")
  override def updateBlob(
      columnLabel: String,
      inputStream: java.io.InputStream
  ): Unit = throw nsfe("updateBlob(String,InputStream)")

  override def updateCharacterStream(
      columnIndex: Int,
      x: Reader,
      length: Long
  ): Unit = throw nsfe("updateCharacterStream(int,Reader,long)")
  override def updateCharacterStream(
      columnLabel: String,
      reader: Reader,
      length: Long
  ): Unit = throw nsfe("updateCharacterStream(String,Reader,long)")
  override def updateCharacterStream(
      columnIndex: Int,
      x: Reader
  ): Unit = throw nsfe("updateCharacterStream(int,Reader)")
  override def updateCharacterStream(
      columnLabel: String,
      reader: Reader
  ): Unit = throw nsfe("updateCharacterStream(String,Reader)")

  override def updateClob(
      columnIndex: Int,
      reader: Reader,
      length: Long
  ): Unit = throw nsfe("updateClob(int,Reader,long)")
  override def updateClob(
      columnLabel: String,
      reader: Reader,
      length: Long
  ): Unit = throw nsfe("updateClob(String,Reader,long)")
  override def updateClob(columnIndex: Int, reader: Reader): Unit =
    throw nsfe("updateClob(int,Reader)")
  override def updateClob(columnLabel: String, reader: Reader): Unit =
    throw nsfe("updateClob(String,Reader)")

  override def updateNCharacterStream(
      columnIndex: Int,
      x: Reader,
      length: Long
  ): Unit = throw nsfe("updateNCharacterStream(int,Reader,long)")
  override def updateNCharacterStream(
      columnLabel: String,
      reader: Reader,
      length: Long
  ): Unit = throw nsfe("updateNCharacterStream(String,Reader,long)")
  override def updateNCharacterStream(columnIndex: Int, x: Reader): Unit =
    throw nsfe("updateNCharacterStream(int,Reader)")
  override def updateNCharacterStream(
      columnLabel: String,
      reader: Reader
  ): Unit = throw nsfe("updateNCharacterStream(String,Reader)")

  override def updateNClob(
      columnIndex: Int,
      nClob: java.sql.NClob
  ): Unit = throw nsfe("updateNClob(int,NClob)")
  override def updateNClob(
      columnLabel: String,
      nClob: java.sql.NClob
  ): Unit = throw nsfe("updateNClob(String,NClob)")
  override def updateNClob(
      columnIndex: Int,
      reader: Reader,
      length: Long
  ): Unit = throw nsfe("updateNClob(int,Reader,long)")
  override def updateNClob(
      columnLabel: String,
      reader: Reader,
      length: Long
  ): Unit = throw nsfe("updateNClob(String,Reader,long)")
  override def updateNClob(columnIndex: Int, reader: Reader): Unit =
    throw nsfe("updateNClob(int,Reader)")
  override def updateNClob(columnLabel: String, reader: Reader): Unit =
    throw nsfe("updateNClob(String,Reader)")

  override def updateNString(columnIndex: Int, nString: String): Unit =
    throw nsfe("updateNString(int,String)")
  override def updateNString(columnLabel: String, nString: String): Unit =
    throw nsfe("updateNString(String,String)")

  override def updateRowId(columnIndex: Int, x: java.sql.RowId): Unit =
    throw nsfe("updateRowId(int,RowId)")
  override def updateRowId(columnLabel: String, x: java.sql.RowId): Unit =
    throw nsfe("updateRowId(String,RowId)")
}

/** Companion for PgResultSet. Exposes the string-to-number conversion helpers
  * used by ArrayDecoding (landed in wave 5.7e) and houses static helpers used
  * inside PgResultSet itself.
  */
object PgResultSet {

  // JDBC ResultSet fetch direction constants (java.sql.ResultSet in standard JDBC)
  final val FETCH_FORWARD: Int = 1000
  final val FETCH_REVERSE: Int = 1001
  final val FETCH_UNKNOWN: Int = 1002

  private val SHORTMAX: JBigInteger = new JBigInteger(
    java.lang.Short.toString(java.lang.Short.MAX_VALUE)
  )
  private val SHORTMIN: JBigInteger = new JBigInteger(
    java.lang.Short.toString(java.lang.Short.MIN_VALUE)
  )
  private val INTMAX: JBigInteger = new JBigInteger(
    java.lang.Integer.toString(java.lang.Integer.MAX_VALUE)
  )
  private val INTMIN: JBigInteger = new JBigInteger(
    java.lang.Integer.toString(java.lang.Integer.MIN_VALUE)
  )
  private val LONGMAX: JBigInteger = new JBigInteger(
    java.lang.Long.toString(java.lang.Long.MAX_VALUE)
  )
  private val LONGMIN: JBigInteger = new JBigInteger(
    java.lang.Long.toString(java.lang.Long.MIN_VALUE)
  )
  private[jdbc] val BYTEMAX: JBigInteger = new JBigInteger(
    java.lang.Byte.toString(java.lang.Byte.MAX_VALUE)
  )
  private[jdbc] val BYTEMIN: JBigInteger = new JBigInteger(
    java.lang.Byte.toString(java.lang.Byte.MIN_VALUE)
  )

  // Float/Double boundaries for long conversion
  private val LONG_MAX_FLOAT: Float =
    Math.nextDown(java.lang.Long.MAX_VALUE.toFloat).toFloat
  private val LONG_MIN_FLOAT: Float =
    Math.nextUp(java.lang.Long.MIN_VALUE.toFloat).toFloat
  private val LONG_MAX_DOUBLE: Double =
    Math.nextDown(java.lang.Long.MAX_VALUE.toDouble)
  private val LONG_MIN_DOUBLE: Double =
    Math.nextUp(java.lang.Long.MIN_VALUE.toDouble)

  private val FAST_NUMBER_FAILED: NumberFormatException =
    new NumberFormatException() {
      override def fillInStackTrace(): Throwable = this
    }

  /** NullObject — simple extension of PGobject that always returns null values. */
  class NullObject(t: String) extends PGobject {
    this.`type` = t
    override def getValue(): String | Null = null
  }

  @throws[SQLException]
  def toShort(sIn: String | Null): Short = {
    if (sIn != null) {
      val s = sIn.nn.trim().nn
      try {
        java.lang.Short.parseShort(s)
      } catch {
        case _: NumberFormatException =>
          try {
            val n = new JBigDecimal(s)
            val i = n.toBigInteger().nn
            val gt = i.compareTo(SHORTMAX)
            val lt = i.compareTo(SHORTMIN)
            if (gt > 0 || lt < 0) {
              throw new PSQLException(
                GT.tr("Bad value for type {0} : {1}", "short", s),
                PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
              )
            }
            i.shortValue()
          } catch {
            case _: NumberFormatException =>
              throw new PSQLException(
                GT.tr("Bad value for type {0} : {1}", "short", s),
                PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
              )
          }
      }
    } else 0.toShort
  }

  @throws[SQLException]
  def toInt(sIn: String | Null): Int = {
    if (sIn != null) {
      val s = sIn.nn.trim().nn
      try {
        java.lang.Integer.parseInt(s)
      } catch {
        case _: NumberFormatException =>
          try {
            val n = new JBigDecimal(s)
            val i = n.toBigInteger().nn
            val gt = i.compareTo(INTMAX)
            val lt = i.compareTo(INTMIN)
            if (gt > 0 || lt < 0) {
              throw new PSQLException(
                GT.tr("Bad value for type {0} : {1}", "int", s),
                PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
              )
            }
            i.intValue()
          } catch {
            case _: NumberFormatException =>
              throw new PSQLException(
                GT.tr("Bad value for type {0} : {1}", "int", s),
                PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
              )
          }
      }
    } else 0
  }

  @throws[SQLException]
  def toLong(sIn: String | Null): Long = {
    if (sIn != null) {
      val s = sIn.nn.trim().nn
      try {
        java.lang.Long.parseLong(s)
      } catch {
        case _: NumberFormatException =>
          try {
            val n = new JBigDecimal(s)
            val i = n.toBigInteger().nn
            val gt = i.compareTo(LONGMAX)
            val lt = i.compareTo(LONGMIN)
            if (gt > 0 || lt < 0) {
              throw new PSQLException(
                GT.tr("Bad value for type {0} : {1}", "long", s),
                PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
              )
            }
            i.longValue()
          } catch {
            case _: NumberFormatException =>
              throw new PSQLException(
                GT.tr("Bad value for type {0} : {1}", "long", s),
                PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
              )
          }
      }
    } else 0L
  }

  @throws[SQLException]
  def toBigDecimal(sIn: String | Null): JBigDecimal | Null = {
    if (sIn == null) return null
    try {
      new JBigDecimal(sIn.nn.trim().nn)
    } catch {
      case _: NumberFormatException =>
        throw new PSQLException(
          GT.tr("Bad value for type {0} : {1}", "BigDecimal", sIn),
          PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
        )
    }
  }

  @throws[SQLException]
  def toBigDecimal(sIn: String | Null, scale: Int): JBigDecimal | Null = {
    if (sIn == null) return null
    val `val` = toBigDecimal(sIn)
    scaleBigDecimal(`val`.nn, scale)
  }

  @throws[PSQLException]
  private[jdbc] def scaleBigDecimal(
      `val`: JBigDecimal,
      scale: Int
  ): JBigDecimal = {
    if (scale == -1) return `val`
    try `val`.setScale(scale)
    catch {
      case _: ArithmeticException =>
        throw new PSQLException(
          GT.tr("Bad value for type {0} : {1}", "BigDecimal", `val`),
          PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
        )
    }
  }

  @throws[SQLException]
  def toFloat(sIn: String | Null): Float = {
    if (sIn != null) {
      val s = sIn.nn.trim().nn
      try {
        java.lang.Float.parseFloat(s)
      } catch {
        case _: NumberFormatException =>
          throw new PSQLException(
            GT.tr("Bad value for type {0} : {1}", "float", s),
            PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
          )
      }
    } else 0.0f
  }

  @throws[SQLException]
  def toDouble(sIn: String | Null): Double = {
    if (sIn != null) {
      val s = sIn.nn.trim().nn
      try {
        java.lang.Double.parseDouble(s)
      } catch {
        case _: NumberFormatException =>
          throw new PSQLException(
            GT.tr("Bad value for type {0} : {1}", "double", s),
            PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
          )
      }
    } else 0.0
  }

  /** Trim money-formatted string literals into parseable numeric form. */
  private[jdbc] def trimMoney(s: String | Null): String | Null = {
    if (s == null) return null
    if (s.nn.length() < 2) return s
    val ch = s.nn.charAt(0)
    if (ch > '-') return s

    var out = s.nn
    if (ch == '(') {
      out = "-" + PGtokenizer.removePara(out).substring(1)
    } else if (ch == '$') {
      out = out.substring(1).nn
    } else if (ch == '-' && out.charAt(1) == '$') {
      out = "-" + out.substring(2)
    }
    out
  }

  /** Crack table name / schema from a fully qualified table name. */
  def quotelessTableName(fullname: String): Array[String | Null] = {
    val parts: Array[String | Null] = Array[String | Null](null, "")
    var acc = new StringBuilder()
    var betweenQuotes = false
    var i = 0
    while (i < fullname.length()) {
      val c = fullname.charAt(i)
      c match {
        case '"' =>
          if ((i < fullname.length() - 1) && (fullname.charAt(i + 1) == '"')) {
            i += 1
            acc.append(c)
          } else {
            betweenQuotes = !betweenQuotes
          }
        case '.' =>
          if (betweenQuotes) {
            acc.append(c)
          } else {
            parts(1) = acc.toString()
            acc = new StringBuilder()
          }
        case _ =>
          acc.append(if (betweenQuotes) c else Character.toLowerCase(c))
      }
      i += 1
    }
    parts(0) = acc.toString()
    parts
  }

  def createColumnNameIndexMap(
      fields: Array[Field],
      isSanitiserDisabled: Boolean
  ): JMap[String, Integer] = {
    val columnNameIndexMap: JMap[String, Integer] =
      new HashMap[String, Integer](fields.length * 2)
    var i = fields.length - 1
    while (i >= 0) {
      val columnLabel = fields(i).getColumnLabel()
      if (isSanitiserDisabled) {
        columnNameIndexMap.put(columnLabel, java.lang.Integer.valueOf(i + 1))
      } else {
        columnNameIndexMap.put(
          columnLabel.toLowerCase(Locale.US),
          java.lang.Integer.valueOf(i + 1)
        )
      }
      i -= 1
    }
    columnNameIndexMap
  }

  /** Fast byte[] to BigDecimal parser. */
  @throws[NumberFormatException]
  private[jdbc] def getFastBigDecimal(bytes: Array[Byte]): JBigDecimal = {
    if (bytes.length == 0) {
      throw FAST_NUMBER_FAILED
    }
    var scale = 0
    var `val`: Long = 0L
    var start: Int = 0
    val neg: Boolean = bytes(0) == '-'
    if (neg) {
      start = 1
      if (bytes.length == 1 || bytes.length > 19) {
        throw FAST_NUMBER_FAILED
      }
    } else {
      start = 0
      if (bytes.length > 18) {
        throw FAST_NUMBER_FAILED
      }
    }
    var periodsSeen = 0
    while (start < bytes.length) {
      val b = bytes(start); start += 1
      if (b < '0' || b > '9') {
        if (b == '.' && periodsSeen == 0) {
          scale = bytes.length - start
          periodsSeen += 1
        } else {
          throw FAST_NUMBER_FAILED
        }
      } else {
        `val` *= 10
        `val` += (b - '0').toLong
      }
    }
    val numNonSignChars = if (neg) bytes.length - 1 else bytes.length
    if (periodsSeen > 1 || periodsSeen == numNonSignChars) {
      throw FAST_NUMBER_FAILED
    }
    if (neg) {
      `val` = -`val`
    }
    JBigDecimal.valueOf(`val`, scale)
  }

  /** Converts any numeric binary field to double value. */
  @throws[PSQLException]
  private[jdbc] def readDoubleValue(
      bytes: Array[Byte],
      oid: Int,
      targetType: String
  ): Double = {
    oid match {
      case Oid.INT2 => ByteConverter.int2(bytes, 0).toDouble
      case Oid.INT4 => ByteConverter.int4(bytes, 0).toDouble
      case Oid.INT8 => ByteConverter.int8(bytes, 0).toDouble
      case Oid.FLOAT4 => ByteConverter.float4(bytes, 0).toDouble
      case Oid.FLOAT8 => ByteConverter.float8(bytes, 0)
      case Oid.NUMERIC =>
        ByteConverter.numeric(bytes).doubleValue()
      case _ =>
        throw new PSQLException(
          GT.tr(
            "Cannot convert the column of type {0} to requested type {1}.",
            Oid.toString(oid),
            targetType
          ),
          PSQLState.DATA_TYPE_MISMATCH
        )
    }
  }

  /** Converts any numeric binary field to long value with range checking. */
  @throws[PSQLException]
  private[jdbc] def readLongValue(
      bytes: Array[Byte],
      oid: Int,
      minVal: Long,
      maxVal: Long,
      targetType: String
  ): Long = {
    val `val`: Long = oid match {
      case Oid.INT2 => ByteConverter.int2(bytes, 0).toLong
      case Oid.INT4 => ByteConverter.int4(bytes, 0).toLong
      case Oid.INT8 => ByteConverter.int8(bytes, 0)
      case Oid.FLOAT4 =>
        val f = ByteConverter.float4(bytes, 0)
        if (f <= LONG_MAX_FLOAT && f >= LONG_MIN_FLOAT) {
          f.toLong
        } else {
          throw new PSQLException(
            GT.tr("Bad value for type {0} : {1}", targetType, java.lang.Float.valueOf(f)),
            PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
          )
        }
      case Oid.FLOAT8 =>
        val d = ByteConverter.float8(bytes, 0)
        if (d <= LONG_MAX_DOUBLE && d >= LONG_MIN_DOUBLE) {
          d.toLong
        } else {
          throw new PSQLException(
            GT.tr("Bad value for type {0} : {1}", targetType, java.lang.Double.valueOf(d)),
            PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
          )
        }
      case Oid.NUMERIC =>
        val num = ByteConverter.numeric(bytes)
        val i = num.asInstanceOf[JBigDecimal].toBigInteger().nn
        val gt = i.compareTo(LONGMAX)
        val lt = i.compareTo(LONGMIN)
        if (gt > 0 || lt < 0) {
          throw new PSQLException(
            GT.tr("Bad value for type {0} : {1}", "long", num),
            PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
          )
        }
        num.longValue()
      case _ =>
        throw new PSQLException(
          GT.tr(
            "Cannot convert the column of type {0} to requested type {1}.",
            Oid.toString(oid),
            targetType
          ),
          PSQLState.DATA_TYPE_MISMATCH
        )
    }
    if (`val` < minVal || `val` > maxVal) {
      throw new PSQLException(
        GT.tr("Bad value for type {0} : {1}", targetType, java.lang.Long.valueOf(`val`)),
        PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
      )
    }
    `val`
  }
}
