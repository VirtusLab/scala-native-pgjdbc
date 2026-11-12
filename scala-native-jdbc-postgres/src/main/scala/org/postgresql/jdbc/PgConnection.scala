/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.{PGNotification, PGProperty}
import org.postgresql.copy.CopyManager
import org.postgresql.core.{
  BaseConnection,
  BaseStatement,
  CachedQuery,
  ConnectionFactory,
  Encoding,
  Oid,
  ProtocolVersion,
  Query,
  QueryExecutor,
  ReplicationProtocol,
  ResultHandlerBase,
  ServerVersion,
  TransactionState,
  TypeInfo,
  Utils,
  Version
}
import org.postgresql.fastpath.Fastpath
import org.postgresql.geometric.{
  PGbox,
  PGcircle,
  PGline,
  PGlseg,
  PGpath,
  PGpoint,
  PGpolygon
}
import org.postgresql.largeobject.LargeObjectManager
import org.postgresql.replication.{
  PGReplicationConnection,
  PGReplicationConnectionImpl
}
import org.postgresql.util.{
  DriverInfo,
  GT,
  HostSpec,
  LazyCleaner,
  LazyCleanerImpl,
  LruCache,
  PGInterval,
  PGmoney,
  PSQLException,
  PSQLState
}
import org.postgresql.xml.{
  DefaultPGXmlFactoryFactory,
  LegacyInsecurePGXmlFactoryFactory,
  PGXmlFactoryFactory
}

import java.io.IOException
import java.sql.{Connection, ResultSet, SQLException, SQLWarning, Types}
import java.util.{
  Collections,
  HashMap => JHashMap,
  HashSet => JHashSet,
  Locale,
  Map => JMap,
  NoSuchElementException,
  Properties,
  Set => JSet,
  StringTokenizer,
  Timer,
  TimerTask
}
import java.util.concurrent.locks.Condition
import java.util.logging.{Level, Logger}

object PgConnection {
  private val LOGGER: Logger =
    Logger.getLogger(classOf[PgConnection].getName)

  private val SUPPORTED_BINARY_OIDS: JSet[Integer] = {
    val s = new JHashSet[Integer]()
    s.add(Integer.valueOf(Oid.BYTEA))
    s.add(Integer.valueOf(Oid.INT2))
    s.add(Integer.valueOf(Oid.INT4))
    s.add(Integer.valueOf(Oid.INT8))
    s.add(Integer.valueOf(Oid.FLOAT4))
    s.add(Integer.valueOf(Oid.FLOAT8))
    s.add(Integer.valueOf(Oid.NUMERIC))
    s.add(Integer.valueOf(Oid.TIME))
    s.add(Integer.valueOf(Oid.DATE))
    s.add(Integer.valueOf(Oid.TIMETZ))
    s.add(Integer.valueOf(Oid.TIMESTAMP))
    s.add(Integer.valueOf(Oid.TIMESTAMPTZ))
    s.add(Integer.valueOf(Oid.BYTEA_ARRAY))
    s.add(Integer.valueOf(Oid.INT2_ARRAY))
    s.add(Integer.valueOf(Oid.INT4_ARRAY))
    s.add(Integer.valueOf(Oid.INT8_ARRAY))
    s.add(Integer.valueOf(Oid.OID_ARRAY))
    s.add(Integer.valueOf(Oid.FLOAT4_ARRAY))
    s.add(Integer.valueOf(Oid.FLOAT8_ARRAY))
    s.add(Integer.valueOf(Oid.VARCHAR_ARRAY))
    s.add(Integer.valueOf(Oid.TEXT_ARRAY))
    s.add(Integer.valueOf(Oid.POINT))
    s.add(Integer.valueOf(Oid.BOX))
    s.add(Integer.valueOf(Oid.UUID))
    s
  }

  private enum ReadOnlyBehavior extends java.lang.Enum[ReadOnlyBehavior] {
    case ignore, transaction, always
  }

  private def parseReadOnlyBehavior(property: String | Null): ReadOnlyBehavior =
    if (property == null) ReadOnlyBehavior.transaction
    else
      try ReadOnlyBehavior.valueOf(property)
      catch {
        case _: IllegalArgumentException =>
          try ReadOnlyBehavior.valueOf(property.nn.toLowerCase(Locale.US))
          catch {
            case _: IllegalArgumentException => ReadOnlyBehavior.transaction
          }
      }

  @throws[PSQLException]
  private def getBinaryEnabledOids(info: Properties): JSet[Integer] = {
    val binaryTransfer = PGProperty.BINARY_TRANSFER.getBoolean(info)
    val binaryOids = new JHashSet[Integer](32)
    if (binaryTransfer) {
      binaryOids.addAll(SUPPORTED_BINARY_OIDS)
    }
    val oids = PGProperty.BINARY_TRANSFER_ENABLE.getOrDefault(info)
    if (oids != null) {
      binaryOids.addAll(parseOidSet(oids.nn))
    }
    binaryOids
  }

  @throws[PSQLException]
  private def getBinaryDisabledOids(info: Properties): JSet[Integer] = {
    val oids = PGProperty.BINARY_TRANSFER_DISABLE.getOrDefault(info)
    if (oids == null) Collections.emptySet[Integer]()
    else parseOidSet(oids.nn)
  }

  @throws[PSQLException]
  private def parseOidSet(oidList: String): JSet[Integer] = {
    if (oidList.isEmpty()) return Collections.emptySet[Integer]()
    val oids = new JHashSet[Integer]()
    val tokenizer = new StringTokenizer(oidList, ",")
    while (tokenizer.hasMoreTokens()) {
      val oid = tokenizer.nextToken()
      oids.add(Integer.valueOf(Oid.valueOf(oid)))
    }
    oids
  }

  // Parse a "dirty" integer surrounded by non-numeric characters
  private def integerPart(dirtyString: String): Int = {
    var start = 0
    while (
      start < dirtyString.length && !Character.isDigit(
        dirtyString.charAt(start)
      )
    ) start += 1
    var end = start
    while (
      end < dirtyString.length && Character.isDigit(dirtyString.charAt(end))
    ) end += 1
    if (start == end) 0
    else Integer.parseInt(dirtyString.substring(start, end))
  }
}

/** PostgreSQL JDBC Connection implementation.
  *
  * Wave 5.7f Phase B: real implementation of the BaseConnection surface (ported
  * from
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/jdbc/PgConnection.java`).
  *
  * Remains `abstract` because Phase A deviation left the JDBC statement /
  * metadata / array / sqlxml skeletons as `abstract class`es — Phase C, D, E,
  * F, G will fill those in and also drop the `abstract` modifier here. The
  * abstract leftovers on this class are precisely the Connection methods that
  * need to construct those skeletons:
  *   - createStatement / prepareStatement / prepareCall overloads
  *   - getMetaData
  *   - createArrayOf / createBlob / createClob / createNClob / createSQLXML /
  *     createStruct
  *   - setSavepoint / rollback(Savepoint) / releaseSavepoint
  *   - abort(Executor) / setNetworkTimeout(Executor,int) / getNetworkTimeout
  *   - setSchema / getSchema
  *   - isValid
  *   - setClientInfo / getClientInfo
  * plus the catch-all java.sql.Connection surface that Scala Native javalib
  * provides (and which Phase A never stubbed because the minimal interface was
  * shadowed by the full javalib one — see Phase A deviation notes).
  *
  * Constructor mirrors vendor:
  * {{{
  * public PgConnection(HostSpec[] hostSpecs, Properties info, String url)
  * }}}
  */
class PgConnection(
    val hostSpecs: Array[HostSpec],
    val info: Properties,
    val creatingURL: String
) extends BaseConnection {
  import PgConnection.{LOGGER, ReadOnlyBehavior}

  //
  // Data initialized on construction.
  //
  private val lock = new ResourceLock()
  private val lockCondition: Condition = lock.newCondition()

  private val clientInfo = new Properties()

  private val readOnlyBehavior: ReadOnlyBehavior =
    PgConnection.parseReadOnlyBehavior(
      PGProperty.READ_ONLY_MODE.getOrDefault(info)
    )

  // Default statement prepare threshold.
  protected var prepareThreshold: Int = 0

  /** Default fetch size for statement. */
  protected var defaultFetchSize: Int = 0

  /** Query timeout for statement. */
  protected var queryTimeout: Int = 0

  // Default forcebinary option.
  protected var forcebinary: Boolean = false

  // set in the constructor body below
  private var _defaultFetchSizeSet: Boolean = false
  setDefaultFetchSize(PGProperty.DEFAULT_ROW_FETCH_SIZE.getInt(info))
  setQueryTimeout(PGProperty.QUERY_TIMEOUT.getInt(info))
  setPrepareThreshold(PGProperty.PREPARE_THRESHOLD.getInt(info))
  if (prepareThreshold == -1) {
    setForceBinary(true)
  }

  // Now make the initial connection and set up local state
  private val queryExecutor: QueryExecutor =
    ConnectionFactory.openConnection(hostSpecs, info)

  // WARNING for unsupported servers (9.0 and lower are not supported)
  if (
    LOGGER.isLoggable(Level.WARNING) && !haveMinimumServerVersion(
      ServerVersion.v9_1
    )
  ) {
    LOGGER.log(
      Level.WARNING,
      "Unsupported Server Version: {0}",
      queryExecutor.getServerVersion()
    )
  }

  private val setSessionReadOnly: CachedQuery = createQuery(
    "SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY",
    false,
    true
  )
  private val setSessionNotReadOnly: CachedQuery = createQuery(
    "SET SESSION CHARACTERISTICS AS TRANSACTION READ WRITE",
    false,
    true
  )

  // Set read-only early if requested
  if (PGProperty.READ_ONLY.getBoolean(info)) {
    setReadOnly(true)
  }

  private val hideUnprivilegedObjects: Boolean =
    PGProperty.HIDE_UNPRIVILEGED_OBJECTS.getBoolean(info)

  // get oids that support binary transfer
  private val initialBinaryOids: JSet[Integer] =
    PgConnection.getBinaryEnabledOids(info)
  // get oids that should be disabled from transfer
  private val binaryDisabledOids: JSet[Integer] =
    PgConnection.getBinaryDisabledOids(info)
  if (!binaryDisabledOids.isEmpty()) {
    initialBinaryOids.removeAll(binaryDisabledOids)
  }

  // split for receive and send for better control
  private val useBinarySendForOids: JSet[Integer] =
    new JHashSet[Integer](initialBinaryOids)
  private val useBinaryReceiveForOids: JSet[Integer] =
    new JHashSet[Integer](initialBinaryOids)

  // setDate unit tests expect millisecond accuracy; binary only has date accuracy.
  useBinarySendForOids.remove(Integer.valueOf(Oid.DATE))

  queryExecutor.setBinaryReceiveOids(useBinaryReceiveForOids)
  queryExecutor.setBinarySendOids(useBinarySendForOids)

  //
  // String -> text or unknown?
  //
  private val bindStringAsVarchar: Boolean = {
    val stringType = PGProperty.STRING_TYPE.getOrDefault(info)
    if (stringType != null) {
      if ("unspecified".equalsIgnoreCase(stringType.nn)) false
      else if ("varchar".equalsIgnoreCase(stringType.nn)) true
      else
        throw new PSQLException(
          GT.tr("Unsupported value for stringtype parameter: {0}", stringType),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    } else true
  }

  // Initialize timestamp stuff
  private val timestampUtils: TimestampUtils = new TimestampUtils()

  // Initialize common queries.
  private val commitQuery: Query = createQuery("COMMIT", false, true).query
  private val rollbackQuery: Query =
    createQuery("ROLLBACK", false, true).query

  private val unknownLength: Int = PGProperty.UNKNOWN_LENGTH.getInt(info)

  // Initialize object handling
  private val typeCache: TypeInfo = createTypeInfo(this, unknownLength)
  initObjectTypes(info)

  private val logServerErrorDetail: Boolean =
    PGProperty.LOG_SERVER_ERROR_DETAIL.getBoolean(info)
  private var _disableColumnSanitiser: Boolean =
    PGProperty.DISABLE_COLUMN_SANITISER.getBoolean(info)
  private val convertBooleanToNumeric: Boolean =
    PGProperty.CONVERT_BOOLEAN_TO_NUMERIC.getBoolean(info)

  if (haveMinimumServerVersion(ServerVersion.v8_3)) {
    typeCache.addCoreType(
      "uuid",
      Oid.UUID,
      Types.OTHER,
      "java.util.UUID",
      Oid.UUID_ARRAY
    )
    typeCache.addCoreType(
      "xml",
      Oid.XML,
      Types.SQLXML,
      "java.sql.SQLXML",
      Oid.XML_ARRAY
    )
  }

  if (haveMinimumServerVersion(ServerVersion.v9_0)) {
    val appName = PGProperty.APPLICATION_NAME.getOrDefault(info)
    clientInfo.put("ApplicationName", if (appName == null) "" else appName.nn)
  }

  private val fieldMetadataCache: LruCache[FieldMetadata.Key, FieldMetadata] =
    new LruCache[FieldMetadata.Key, FieldMetadata](
      Math.max(0, PGProperty.DATABASE_METADATA_CACHE_FIELDS.getInt(info)),
      Math.max(
        0L,
        PGProperty.DATABASE_METADATA_CACHE_FIELDS_MIB
          .getInt(info)
          .toLong * 1024L * 1024L
      ),
      false
    )

  private val replicationConnection: Boolean =
    PGProperty.REPLICATION.getOrDefault(info) != null

  private val xmlFactoryFactoryClass: String | Null =
    PGProperty.XML_FACTORY_FACTORY.getOrDefault(info)
  private var xmlFactoryFactory: PGXmlFactoryFactory | Null = null

  //
  // Mutable connection state.
  //
  private var rsHoldabilityState: Int = ResultSet.CLOSE_CURSORS_AT_COMMIT
  private var savepointId: Int = 0
  // Connection's autocommit state.
  private var autoCommitState: Boolean = true
  // Connection's readonly state.
  private var readOnlyState: Boolean = false

  // Current warnings; there might be more on queryExecutor too.
  private var firstWarning: SQLWarning | Null = null

  /** The current type mappings. */
  protected var typemap: JMap[String, Class[?]] =
    new JHashMap[String, Class[?]]()

  // This is a cache of the DatabaseMetaData instance for this connection.
  protected var metadata: java.sql.DatabaseMetaData | Null = null

  // Held singletons lazily created on first access.
  private var copyManager: CopyManager | Null = null
  private var fastpath: Fastpath | Null = null
  private var largeobject: LargeObjectManager | Null = null
  private var catalog: String | Null = null

  // Timer for query timeouts and other background tasks.
  // NOTE: Scala Native javalib only provides Timer(boolean) and Timer().
  // The named-thread overload is unavailable, so we drop the name.
  private val timer: Timer = new Timer(true)

  //
  // Internal helpers.
  //

  final def borrowQuery(sql: String): CachedQuery =
    queryExecutor.borrowQuery(sql)

  final def borrowCallableQuery(sql: String): CachedQuery =
    queryExecutor.borrowCallableQuery(sql)

  private def borrowReturningQuery(
      sql: String,
      columnNames: Array[String] | Null
  ): CachedQuery =
    queryExecutor.borrowReturningQuery(sql, columnNames)

  override def createQuery(
      sql: String,
      escapeProcessing: Boolean,
      isParameterized: Boolean,
      columnNames: String*
  ): CachedQuery =
    queryExecutor.createQuery(
      sql,
      escapeProcessing,
      isParameterized,
      columnNames*
    )

  def releaseQuery(cachedQuery: CachedQuery): Unit =
    queryExecutor.releaseQuery(cachedQuery)

  override def setFlushCacheOnDeallocate(
      flushCacheOnDeallocate: Boolean
  ): Unit = {
    queryExecutor.setFlushCacheOnDeallocate(flushCacheOnDeallocate)
    LOGGER.log(
      Level.FINE,
      "  setFlushCacheOnDeallocate = {0}",
      java.lang.Boolean.valueOf(flushCacheOnDeallocate)
    )
  }

  /** Obtain the connection lock and return it. Callers must use
    * try-with-resources to ensure unlock is performed.
    */
  final def obtainLock(): ResourceLock = lock.obtain()

  /** Return the lock condition for this connection. */
  final def connectionLockCondition(): Condition = lockCondition

  protected def createTypeInfo(
      conn: BaseConnection,
      unknownLength: Int
  ): TypeInfo = new TypeInfoCache(conn, unknownLength)

  override def getTypeInfo(): TypeInfo = typeCache

  override def getQueryExecutor(): QueryExecutor = queryExecutor

  override def getReplicationProtocol(): ReplicationProtocol =
    queryExecutor.getReplicationProtocol()

  /** This adds a warning to the warning chain. */
  def addWarning(warn: SQLWarning): Unit = {
    if (firstWarning != null) {
      firstWarning.nn.setNextWarning(warn)
    } else {
      firstWarning = warn
    }
  }

  @throws[SQLException]
  override def execSQLQuery(s: String): ResultSet =
    execSQLQuery(s, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)

  @throws[SQLException]
  override def execSQLQuery(
      s: String,
      resultSetType: Int,
      resultSetConcurrency: Int
  ): ResultSet = {
    val stat =
      createStatement(resultSetType, resultSetConcurrency)
        .asInstanceOf[BaseStatement]
    var hasResultSet =
      stat.executeWithFlags(s, QueryExecutor.QUERY_SUPPRESS_BEGIN)

    while (!hasResultSet && stat.getUpdateCount() != -1) {
      hasResultSet = stat.getMoreResults()
    }

    if (!hasResultSet) {
      throw new PSQLException(
        GT.tr("No results were returned by the query."),
        PSQLState.NO_DATA
      )
    }

    // Transfer warnings to the connection.
    val warnings = stat.getWarnings()
    if (warnings != null) {
      addWarning(warnings)
    }

    val rs = stat.getResultSet()
    if (rs == null)
      throw new PSQLException(
        GT.tr("No results were returned by the query."),
        PSQLState.NO_DATA
      )
    rs
  }

  @throws[SQLException]
  override def execSQLUpdate(s: String): Unit = {
    val stmt = createStatement().asInstanceOf[BaseStatement]
    try {
      if (
        stmt.executeWithFlags(
          s,
          QueryExecutor.QUERY_NO_METADATA | QueryExecutor.QUERY_NO_RESULTS | QueryExecutor.QUERY_SUPPRESS_BEGIN
        )
      ) {
        throw new PSQLException(
          GT.tr("A result was returned when none was expected."),
          PSQLState.TOO_MANY_RESULTS
        )
      }
      val warnings = stmt.getWarnings()
      if (warnings != null) addWarning(warnings)
    } finally {
      stmt.close()
    }
  }

  @throws[SQLException]
  def execSQLUpdate(query: CachedQuery): Unit = {
    val stmt = createStatement().asInstanceOf[BaseStatement]
    try {
      if (
        stmt.executeWithFlags(
          query,
          QueryExecutor.QUERY_NO_METADATA | QueryExecutor.QUERY_NO_RESULTS | QueryExecutor.QUERY_SUPPRESS_BEGIN
        )
      ) {
        throw new PSQLException(
          GT.tr("A result was returned when none was expected."),
          PSQLState.TOO_MANY_RESULTS
        )
      }
      val warnings = stmt.getWarnings()
      if (warnings != null) addWarning(warnings)
    } finally {
      stmt.close()
    }
  }

  /** getCursorName / setCursorName: we do not support positioned update/delete,
    * so these are no-ops.
    */
  @throws[SQLException]
  def setCursorName(cursor: String): Unit = checkClosed()

  @throws[SQLException]
  def getCursorName(): String | Null = {
    checkClosed()
    null
  }

  @throws[SQLException]
  def getURL(): String = creatingURL

  @throws[SQLException]
  def getUserName(): String = queryExecutor.getUser()

  @throws[SQLException]
  override def getFastpathAPI(): Fastpath = {
    checkClosed()
    if (fastpath == null) fastpath = new Fastpath(this)
    fastpath.nn
  }

  @throws[SQLException]
  override def getLargeObjectAPI(): LargeObjectManager = {
    checkClosed()
    if (largeobject == null) largeobject = new LargeObjectManager(this)
    largeobject.nn
  }

  @throws[SQLException]
  override def getObject(
      `type`: String,
      value: String | Null,
      byteValue: Array[Byte] | Null
  ): AnyRef = {
    if (typemap != null) {
      val c = typemap.get(`type`)
      if (c != null) {
        throw new PSQLException(
          GT.tr("Custom type maps are not supported."),
          PSQLState.NOT_IMPLEMENTED
        )
      }
    }
    // Simplified port: look up PG type class and instantiate via nullary ctor.
    // Most geometric types have a no-arg + setValue pattern — but reflection
    // isn't available on Scala Native, so hand off via a match.
    val obj = new org.postgresql.util.PGobject()
    obj.setType(`type`)
    if (value != null) obj.setValue(value)
    obj
  }

  @Deprecated
  def addDataType(`type`: String, name: String): Unit = {
    // Reflection-based registration from pgjdbc is not available on Scala
    // Native. Callers should use the Class-based overload.
    throw new UnsupportedOperationException(
      "addDataType(String, String) is not supported on Scala Native — use addDataType(String, Class) instead"
    )
  }

  @throws[SQLException]
  def addDataType(
      `type`: String,
      klass: Class[? <: org.postgresql.util.PGobject]
  ): Unit = {
    checkClosed()
    typeCache.addDataType(`type`, klass)
    // Note: PGBinaryObject binary-transfer enablement from pgjdbc is skipped;
    // it relies on reflective isAssignableFrom checks which are limited on
    // Scala Native. Phase C/D can revisit if tests require it.
  }

  // This initialises the object types hash map.
  @throws[SQLException]
  private def initObjectTypes(info: Properties): Unit = {
    addDataType("box", classOf[PGbox])
    addDataType("circle", classOf[PGcircle])
    addDataType("line", classOf[PGline])
    addDataType("lseg", classOf[PGlseg])
    addDataType("path", classOf[PGpath])
    addDataType("point", classOf[PGpoint])
    addDataType("polygon", classOf[PGpolygon])
    addDataType("money", classOf[PGmoney])
    addDataType("interval", classOf[PGInterval])

    val e = info.propertyNames()
    while (e.hasMoreElements()) {
      val propertyName = e.nextElement().asInstanceOf[String]
      if (propertyName != null && propertyName.startsWith("datatype.")) {
        // Reflection-based registration from pgjdbc datatype.* properties is
        // not supported on Scala Native.
        throw new PSQLException(
          GT.tr(
            "Custom datatype.* registration is not supported on Scala Native: {0}",
            propertyName
          ),
          PSQLState.NOT_IMPLEMENTED
        )
      }
    }
  }

  /** Close the connection. The spec says that calling close on a closed
    * connection is a no-op.
    */
  @throws[SQLException]
  override def close(): Unit = {
    if (queryExecutor == null) return
    try {
      queryExecutor.close()
    } catch {
      case e: Exception =>
        throw new PSQLException(
          GT.tr("Unable to close connection properly"),
          PSQLState.UNKNOWN_STATE,
          e
        )
    }
    timer.cancel()
  }

  @throws[SQLException]
  override def nativeSQL(sql: String): String = {
    checkClosed()
    val cachedQuery = queryExecutor.createQuery(sql, false, true)
    cachedQuery.query.getNativeSql()
  }

  @throws[SQLException]
  override def getWarnings(): SQLWarning | Null = {
    val ignore = lock.obtain()
    try {
      checkClosed()
      val newWarnings = queryExecutor.getWarnings() // NB: also clears them.
      if (firstWarning == null) {
        firstWarning = newWarnings
      } else if (newWarnings != null) {
        firstWarning.nn.setNextWarning(newWarnings)
      }
      firstWarning
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def clearWarnings(): Unit = {
    val ignore = lock.obtain()
    try {
      checkClosed()
      queryExecutor.getWarnings() // Clear and discard.
      firstWarning = null
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def setReadOnly(readOnly: Boolean): Unit = {
    checkClosed()
    if (queryExecutor.getTransactionState() != TransactionState.IDLE) {
      throw new PSQLException(
        GT.tr(
          "Cannot change transaction read-only property in the middle of a transaction."
        ),
        PSQLState.ACTIVE_SQL_TRANSACTION
      )
    }
    if (
      readOnly != this.readOnlyState && autoCommitState && readOnlyBehavior == ReadOnlyBehavior.always
    ) {
      execSQLUpdate(if (readOnly) setSessionReadOnly else setSessionNotReadOnly)
    }
    this.readOnlyState = readOnly
    LOGGER.log(
      Level.FINE,
      "  setReadOnly = {0}",
      java.lang.Boolean.valueOf(readOnly)
    )
  }

  @throws[SQLException]
  override def isReadOnly(): Boolean = {
    checkClosed()
    readOnlyState
  }

  override def hintReadOnly(): Boolean =
    readOnlyState && readOnlyBehavior != ReadOnlyBehavior.ignore

  @throws[SQLException]
  override def setAutoCommit(autoCommit: Boolean): Unit = {
    checkClosed()
    if (this.autoCommitState == autoCommit) return
    if (!this.autoCommitState) commit()

    // If the connection is read-only, keep session settings coherent on
    // autocommit flip.
    if (this.readOnlyState && readOnlyBehavior == ReadOnlyBehavior.always) {
      if (autoCommit) {
        this.autoCommitState = true
        execSQLUpdate(setSessionReadOnly)
      } else {
        execSQLUpdate(setSessionNotReadOnly)
      }
    }
    this.autoCommitState = autoCommit
    LOGGER.log(
      Level.FINE,
      "  setAutoCommit = {0}",
      java.lang.Boolean.valueOf(autoCommit)
    )
  }

  @throws[SQLException]
  override def getAutoCommit(): Boolean = {
    checkClosed()
    autoCommitState
  }

  @throws[SQLException]
  private def executeTransactionCommand(query: Query): Unit = {
    var flags =
      QueryExecutor.QUERY_NO_METADATA | QueryExecutor.QUERY_NO_RESULTS | QueryExecutor.QUERY_SUPPRESS_BEGIN
    if (prepareThreshold == 0) flags |= QueryExecutor.QUERY_ONESHOT

    try {
      getQueryExecutor().execute(
        query,
        null,
        new TransactionCommandHandler(),
        0,
        0,
        flags
      )
    } catch {
      case e: SQLException =>
        if (
          query.getSubqueries() != null || !queryExecutor.willHealOnRetry(e)
        ) {
          throw e
        }
        query.close()
        getQueryExecutor().execute(
          query,
          null,
          new TransactionCommandHandler(),
          0,
          0,
          flags
        )
    }
  }

  @throws[SQLException]
  override def commit(): Unit = {
    checkClosed()
    if (autoCommitState) {
      throw new PSQLException(
        GT.tr("Cannot commit when autoCommit is enabled."),
        PSQLState.NO_ACTIVE_SQL_TRANSACTION
      )
    }
    if (queryExecutor.getTransactionState() != TransactionState.IDLE) {
      executeTransactionCommand(commitQuery)
    }
  }

  @throws[SQLException]
  protected def checkClosed(): Unit = {
    if (isClosed()) {
      throw new PSQLException(
        GT.tr("This connection has been closed."),
        PSQLState.CONNECTION_DOES_NOT_EXIST
      )
    }
  }

  @throws[SQLException]
  override def rollback(): Unit = {
    checkClosed()
    if (autoCommitState) {
      throw new PSQLException(
        GT.tr("Cannot rollback when autoCommit is enabled."),
        PSQLState.NO_ACTIVE_SQL_TRANSACTION
      )
    }
    if (queryExecutor.getTransactionState() != TransactionState.IDLE) {
      executeTransactionCommand(rollbackQuery)
    } else {
      LOGGER.log(
        Level.FINE,
        "Rollback requested but no transaction in progress"
      )
    }
  }

  override def getTransactionState(): TransactionState =
    queryExecutor.getTransactionState()

  @throws[SQLException]
  override def getTransactionIsolation(): Int = {
    checkClosed()

    var level: String | Null = null
    val rs = execSQLQuery("SHOW TRANSACTION ISOLATION LEVEL")
    if (rs.next()) level = rs.getString(1)
    rs.close()

    if (level == null) return Connection.TRANSACTION_READ_COMMITTED
    val upper = level.nn.toUpperCase(Locale.US).nn
    if ("READ COMMITTED" == upper) Connection.TRANSACTION_READ_COMMITTED
    else if ("READ UNCOMMITTED" == upper)
      Connection.TRANSACTION_READ_UNCOMMITTED
    else if ("REPEATABLE READ" == upper) Connection.TRANSACTION_REPEATABLE_READ
    else if ("SERIALIZABLE" == upper) Connection.TRANSACTION_SERIALIZABLE
    else Connection.TRANSACTION_READ_COMMITTED
  }

  @throws[SQLException]
  override def setTransactionIsolation(level: Int): Unit = {
    checkClosed()
    if (queryExecutor.getTransactionState() != TransactionState.IDLE) {
      throw new PSQLException(
        GT.tr(
          "Cannot change transaction isolation level in the middle of a transaction."
        ),
        PSQLState.ACTIVE_SQL_TRANSACTION
      )
    }
    val isolationLevelName = getIsolationLevelName(level)
    if (isolationLevelName == null) {
      throw new PSQLException(
        GT.tr(
          "Transaction isolation level {0} not supported.",
          Integer.valueOf(level)
        ),
        PSQLState.NOT_IMPLEMENTED
      )
    }
    val isolationLevelSQL =
      "SET SESSION CHARACTERISTICS AS TRANSACTION ISOLATION LEVEL " + isolationLevelName
    execSQLUpdate(isolationLevelSQL)
    LOGGER.log(
      Level.FINE,
      "  setTransactionIsolation = {0}",
      isolationLevelName
    )
  }

  protected def getIsolationLevelName(level: Int): String | Null = level match {
    case Connection.TRANSACTION_READ_COMMITTED   => "READ COMMITTED"
    case Connection.TRANSACTION_SERIALIZABLE     => "SERIALIZABLE"
    case Connection.TRANSACTION_READ_UNCOMMITTED => "READ UNCOMMITTED"
    case Connection.TRANSACTION_REPEATABLE_READ  => "REPEATABLE READ"
    case _                                       => null
  }

  @throws[SQLException]
  override def setCatalog(catalog: String): Unit = checkClosed() // no-op

  @throws[SQLException]
  override def getCatalog(): String = {
    checkClosed()
    if (catalog == null) {
      val stmt = createStatement(
        ResultSet.TYPE_SCROLL_INSENSITIVE,
        ResultSet.CONCUR_READ_ONLY
      )
      try {
        val rs = stmt.executeQuery("select current_catalog")
        try {
          if (rs.next()) catalog = rs.getString(1)
        } finally rs.close()
      } finally stmt.close()
    }
    val result = catalog
    if (result == null) "" else result.nn
  }

  def getHideUnprivilegedObjects(): Boolean = hideUnprivilegedObjects

  /** Get server version number. */
  def getDBVersionNumber(): String = queryExecutor.getServerVersion()

  /** Get server major version. */
  def getServerMajorVersion(): Int =
    try {
      val versionTokens =
        new StringTokenizer(queryExecutor.getServerVersion(), ".")
      PgConnection.integerPart(versionTokens.nextToken())
    } catch {
      case _: NoSuchElementException => 0
    }

  /** Get server minor version. */
  def getServerMinorVersion(): Int =
    try {
      val versionTokens =
        new StringTokenizer(queryExecutor.getServerVersion(), ".")
      versionTokens.nextToken() // skip major
      PgConnection.integerPart(versionTokens.nextToken())
    } catch {
      case _: NoSuchElementException => 0
    }

  override def haveMinimumServerVersion(ver: Int): Boolean =
    queryExecutor.getServerVersionNum() >= ver

  override def haveMinimumServerVersion(ver: Version): Boolean =
    haveMinimumServerVersion(ver.getVersionNum())

  override def getEncoding(): Encoding = queryExecutor.getEncoding()

  @throws[SQLException]
  override def encodeString(str: String | Null): Array[Byte] | Null = {
    try {
      getEncoding().encode(str)
    } catch {
      case ioe: IOException =>
        throw new PSQLException(
          GT.tr("Unable to translate data into the desired encoding."),
          PSQLState.DATA_ERROR,
          ioe
        )
    }
  }

  @throws[SQLException]
  override def escapeString(str: String): String =
    Utils
      .escapeLiteral(null, str, queryExecutor.getStandardConformingStrings())
      .toString()

  override def getStandardConformingStrings(): Boolean =
    queryExecutor.getStandardConformingStrings()

  @throws[SQLException]
  override def isClosed(): Boolean = queryExecutor.isClosed()

  @throws[SQLException]
  override def cancelQuery(): Unit = {
    checkClosed()
    queryExecutor.sendQueryCancel()
  }

  @throws[SQLException]
  def getNotifications(): Array[PGNotification] = getNotifications(-1)

  @throws[SQLException]
  def getNotifications(timeoutMillis: Int): Array[PGNotification] = {
    checkClosed()
    getQueryExecutor().processNotifies(timeoutMillis)
    queryExecutor.getNotifications()
  }

  /** Handler for transaction queries (COMMIT/ROLLBACK). */
  private class TransactionCommandHandler extends ResultHandlerBase {
    @throws[SQLException]
    override def handleCompletion(): Unit = {
      val warning = getWarning()
      if (warning != null) PgConnection.this.addWarning(warning)
      super.handleCompletion()
    }
  }

  def getPrepareThreshold(): Int = prepareThreshold

  @throws[SQLException]
  def setDefaultFetchSize(fetchSize: Int): Unit = {
    if (fetchSize < 0) {
      throw new PSQLException(
        GT.tr("Fetch size must be a value greater than or equal to 0."),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    this.defaultFetchSize = fetchSize
    _defaultFetchSizeSet = true
    LOGGER.log(
      Level.FINE,
      "  setDefaultFetchSize = {0}",
      Integer.valueOf(fetchSize)
    )
  }

  def getDefaultFetchSize(): Int = defaultFetchSize

  @throws[SQLException]
  def setQueryTimeout(seconds: Int): Unit = {
    if (seconds < 0) {
      throw new PSQLException(
        GT.tr("Query timeout must be a value greater than or equal to 0."),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    this.queryTimeout = seconds
    LOGGER.log(Level.FINE, "  setQueryTimeout = {0}", Integer.valueOf(seconds))
  }

  def getQueryTimeout(): Int = queryTimeout

  def setPrepareThreshold(newThreshold: Int): Unit = {
    this.prepareThreshold = newThreshold
    LOGGER.log(
      Level.FINE,
      "  setPrepareThreshold = {0}",
      Integer.valueOf(newThreshold)
    )
  }

  def getForceBinary(): Boolean = forcebinary

  def setForceBinary(newValue: Boolean): Unit = {
    this.forcebinary = newValue
    LOGGER.log(
      Level.FINE,
      "  setForceBinary = {0}",
      java.lang.Boolean.valueOf(newValue)
    )
  }

  @throws[SQLException]
  def setTypeMapImpl(map: JMap[String, Class[?]]): Unit =
    typemap = map

  @throws[SQLException]
  override def getTypeMap(): JMap[String, Class[?]] = {
    checkClosed()
    typemap
  }

  override def getLogger(): Logger = LOGGER

  def getProtocolVersion(): ProtocolVersion = queryExecutor.getProtocolVersion()

  override def getStringVarcharFlag(): Boolean = bindStringAsVarchar

  @throws[SQLException]
  override def getCopyAPI(): CopyManager = {
    checkClosed()
    if (copyManager == null) copyManager = new CopyManager(this)
    copyManager.nn
  }

  override def binaryTransferSend(oid: Int): Boolean =
    queryExecutor.useBinaryForSend(oid)

  override def getBackendPID(): Int = queryExecutor.getBackendPID()

  override def isColumnSanitiserDisabled(): Boolean = _disableColumnSanitiser

  def setDisableColumnSanitiser(disableColumnSanitiser: Boolean): Unit = {
    this._disableColumnSanitiser = disableColumnSanitiser
    LOGGER.log(
      Level.FINE,
      "  setDisableColumnSanitiser = {0}",
      java.lang.Boolean.valueOf(disableColumnSanitiser)
    )
  }

  override def getPreferQueryMode(): org.postgresql.jdbc.PreferQueryMode =
    queryExecutor.getPreferQueryMode()

  def getAutosave(): org.postgresql.jdbc.AutoSave = queryExecutor.getAutoSave()

  def setAutosave(autoSave: org.postgresql.jdbc.AutoSave): Unit = {
    queryExecutor.setAutoSave(autoSave)
    LOGGER.log(Level.FINE, "  setAutosave = {0}", autoSave.value)
  }

  protected def abort(): Unit = queryExecutor.abort()

  private def getTimer(): Timer = timer

  override def addTimerTask(timerTask: TimerTask, milliSeconds: Long): Unit = {
    getTimer().schedule(timerTask, milliSeconds)
  }

  override def purgeTimerTasks(): Unit = {
    getTimer().purge()
  }

  @throws[SQLException]
  def escapeIdentifier(identifier: String): String =
    Utils.escapeIdentifier(null, identifier).toString()

  @throws[SQLException]
  def escapeLiteral(literal: String): String =
    Utils
      .escapeLiteral(
        null,
        literal,
        queryExecutor.getStandardConformingStrings()
      )
      .toString()

  override def getFieldMetadataCache()
      : LruCache[FieldMetadata.Key, FieldMetadata] =
    fieldMetadataCache

  def getReplicationAPI(): PGReplicationConnection =
    new PGReplicationConnectionImpl(this)

  @throws[SQLException]
  override def setHoldability(holdability: Int): Unit = {
    checkClosed()
    holdability match {
      case ResultSet.CLOSE_CURSORS_AT_COMMIT |
          ResultSet.HOLD_CURSORS_OVER_COMMIT =>
        rsHoldabilityState = holdability
      case _ =>
        throw new PSQLException(
          GT.tr(
            "Unknown ResultSet holdability setting: {0}.",
            Integer.valueOf(holdability)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    }
    LOGGER.log(
      Level.FINE,
      "  setHoldability = {0}",
      Integer.valueOf(holdability)
    )
  }

  @throws[SQLException]
  override def getHoldability(): Int = {
    checkClosed()
    rsHoldabilityState
  }

  def getParameterStatuses(): JMap[String, String] =
    queryExecutor.getParameterStatuses()

  def getParameterStatus(parameterName: String): String | Null =
    queryExecutor.getParameterStatus(parameterName)

  def getAdaptiveFetch(): Boolean = queryExecutor.getAdaptiveFetch()

  def setAdaptiveFetch(adaptiveFetch: Boolean): Unit =
    queryExecutor.setAdaptiveFetch(adaptiveFetch)

  @throws[SQLException]
  override def getXmlFactoryFactory(): PGXmlFactoryFactory = {
    val existing = xmlFactoryFactory
    if (existing != null) return existing.nn
    val factory: PGXmlFactoryFactory =
      if (xmlFactoryFactoryClass == null || xmlFactoryFactoryClass == "")
        DefaultPGXmlFactoryFactory.INSTANCE
      else if ("LEGACY_INSECURE" == xmlFactoryFactoryClass)
        LegacyInsecurePGXmlFactoryFactory.INSTANCE
      else {
        // Reflection-based loading is not available on Scala Native.
        throw new PSQLException(
          GT.tr(
            "Could not instantiate xmlFactoryFactory: {0} — reflective loading is unavailable on Scala Native",
            xmlFactoryFactoryClass
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    xmlFactoryFactory = factory
    factory
  }

  override def getLogServerErrorDetail(): Boolean = logServerErrorDetail

  override def getConvertBooleanToNumeric(): Boolean = convertBooleanToNumeric

  @Deprecated
  override def getTimestampUtils(): TimestampUtils = timestampUtils

  // ========================================================================
  // java.sql.Connection method overloads — Wave 5.7f Phase C.5 port of the
  // portions of vendor PgConnection.java that create statements, savepoints,
  // LOB/XML/array factory objects, manage client info, schemas, network
  // timeouts, and wrapper-type unwrapping.
  // ========================================================================

  @throws[SQLException]
  override def createStatement(): java.sql.Statement = {
    createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)
  }

  @throws[SQLException]
  override def createStatement(
      resultSetType: Int,
      resultSetConcurrency: Int
  ): java.sql.Statement = {
    checkClosed()
    createStatement(resultSetType, resultSetConcurrency, getHoldability())
  }

  @throws[SQLException]
  override def createStatement(
      resultSetType: Int,
      resultSetConcurrency: Int,
      resultSetHoldability: Int
  ): java.sql.Statement = {
    checkClosed()
    new PgStatement(
      this,
      resultSetType,
      resultSetConcurrency,
      resultSetHoldability
    )
  }

  @throws[SQLException]
  override def prepareStatement(sql: String): java.sql.PreparedStatement = {
    prepareStatement(
      sql,
      ResultSet.TYPE_FORWARD_ONLY,
      ResultSet.CONCUR_READ_ONLY
    )
  }

  @throws[SQLException]
  override def prepareStatement(
      sql: String,
      resultSetType: Int,
      resultSetConcurrency: Int
  ): java.sql.PreparedStatement = {
    checkClosed()
    prepareStatement(
      sql,
      resultSetType,
      resultSetConcurrency,
      getHoldability()
    )
  }

  @throws[SQLException]
  override def prepareStatement(
      sql: String,
      resultSetType: Int,
      resultSetConcurrency: Int,
      resultSetHoldability: Int
  ): java.sql.PreparedStatement = {
    checkClosed()
    throw org.postgresql.Driver.notImplemented(
      getClass(),
      "prepareStatement(String,int,int,int)"
    )
  }

  @throws[SQLException]
  override def prepareStatement(
      sql: String,
      autoGeneratedKeys: Int
  ): java.sql.PreparedStatement = {
    if (autoGeneratedKeys != java.sql.Statement.RETURN_GENERATED_KEYS) {
      prepareStatement(sql)
    } else {
      prepareStatement(sql, null.asInstanceOf[Array[String]])
    }
  }

  @throws[SQLException]
  override def prepareStatement(
      sql: String,
      columnIndexes: Array[Int]
  ): java.sql.PreparedStatement = {
    if (columnIndexes != null && columnIndexes.length == 0) {
      return prepareStatement(sql)
    }
    checkClosed()
    throw new PSQLException(
      GT.tr("Returning autogenerated keys is not supported."),
      PSQLState.NOT_IMPLEMENTED
    )
  }

  @throws[SQLException]
  override def prepareStatement(
      sql: String,
      columnNames: Array[String]
  ): java.sql.PreparedStatement = {
    if (columnNames != null && columnNames.length == 0) {
      return prepareStatement(sql)
    }
    checkClosed()
    throw org.postgresql.Driver.notImplemented(
      getClass(),
      "prepareStatement(String,String[])"
    )
  }

  @throws[SQLException]
  override def prepareCall(sql: String): java.sql.CallableStatement = {
    prepareCall(sql, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)
  }

  @throws[SQLException]
  override def prepareCall(
      sql: String,
      resultSetType: Int,
      resultSetConcurrency: Int
  ): java.sql.CallableStatement = {
    checkClosed()
    prepareCall(sql, resultSetType, resultSetConcurrency, getHoldability())
  }

  @throws[SQLException]
  override def prepareCall(
      sql: String,
      resultSetType: Int,
      resultSetConcurrency: Int,
      resultSetHoldability: Int
  ): java.sql.CallableStatement = {
    checkClosed()
    throw org.postgresql.Driver.notImplemented(
      getClass(),
      "prepareCall(String,int,int,int)"
    )
  }

  @throws[SQLException]
  override def getMetaData(): java.sql.DatabaseMetaData = {
    checkClosed()
    if (metadata == null) {
      throw org.postgresql.Driver.notImplemented(
        getClass(),
        "getMetaData() — PgDatabaseMetaData not yet ported"
      )
    }
    metadata.nn
  }

  @throws[SQLException]
  override def setTypeMap(map: JMap[String, Class[?]]): Unit = {
    setTypeMapImpl(map)
    LOGGER.log(Level.FINE, "  setTypeMap = {0}", map)
  }

  @throws[SQLException]
  override def createClob(): java.sql.Clob = {
    checkClosed()
    throw org.postgresql.Driver.notImplemented(getClass(), "createClob()")
  }

  @throws[SQLException]
  override def createBlob(): java.sql.Blob = {
    checkClosed()
    throw org.postgresql.Driver.notImplemented(getClass(), "createBlob()")
  }

  @throws[SQLException]
  override def createNClob(): java.sql.NClob = {
    checkClosed()
    throw org.postgresql.Driver.notImplemented(getClass(), "createNClob()")
  }

  @throws[SQLException]
  override def createSQLXML(): java.sql.SQLXML = {
    checkClosed()
    throw org.postgresql.Driver.notImplemented(getClass(), "createSQLXML()")
  }

  @throws[SQLException]
  override def createStruct(
      typeName: String,
      attributes: Array[Object]
  ): java.sql.Struct = {
    checkClosed()
    throw org.postgresql.Driver.notImplemented(
      getClass(),
      "createStruct(String,Object[])"
    )
  }

  @throws[SQLException]
  override def createArrayOf(
      typeName: String,
      elements: Array[Object]
  ): java.sql.Array = {
    checkClosed()
    throw org.postgresql.Driver.notImplemented(
      getClass(),
      "createArrayOf(String,Object[])"
    )
  }

  @throws[SQLException]
  override def isValid(timeout: Int): Boolean = {
    if (timeout < 0) {
      throw new PSQLException(
        GT.tr("Invalid timeout ({0}<0).", Integer.valueOf(timeout)),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    if (isClosed()) {
      return false
    }
    try {
      val stmt = createStatement().asInstanceOf[BaseStatement]
      try {
        stmt.executeWithFlags("", QueryExecutor.QUERY_EXECUTE_AS_SIMPLE)
      } finally {
        stmt.close()
      }
      true
    } catch {
      case e: SQLException =>
        if (
          PSQLState.IN_FAILED_SQL_TRANSACTION
            .getState() == e.getSQLState()
        ) {
          true
        } else {
          LOGGER.log(Level.FINE, GT.tr("Validating connection."), e)
          false
        }
    }
  }

  @throws[SQLException]
  override def setClientInfo(name: String, value: String): Unit = {
    addWarning(
      new SQLWarning(
        GT.tr("ClientInfo property not supported."),
        PSQLState.NOT_IMPLEMENTED.getState()
      )
    )
    clientInfo.put(name, if (value == null) "" else value)
  }

  @throws[SQLException]
  override def setClientInfo(properties: Properties): Unit = {
    checkClosed()
    if (properties != null) {
      clientInfo.putAll(properties)
    }
  }

  @throws[SQLException]
  override def getClientInfo(name: String): String = {
    checkClosed()
    clientInfo.getProperty(name)
  }

  @throws[SQLException]
  override def getClientInfo(): Properties = {
    checkClosed()
    clientInfo
  }

  @throws[SQLException]
  override def isWrapperFor(iface: Class[?]): Boolean = {
    checkClosed()
    iface.isAssignableFrom(getClass())
  }

  @throws[SQLException]
  override def unwrap[T](iface: Class[T]): T = {
    checkClosed()
    if (iface.isAssignableFrom(getClass())) {
      iface.cast(this).asInstanceOf[T]
    } else {
      throw new SQLException("Cannot unwrap to " + iface.getName())
    }
  }

  @throws[SQLException]
  override def getSchema(): String = {
    checkClosed()
    val stmt = createStatement()
    try {
      val rs = stmt.executeQuery("select current_schema()")
      try {
        if (!rs.next()) {
          null.asInstanceOf[String]
        } else {
          rs.getString(1)
        }
      } finally {
        rs.close()
      }
    } finally {
      stmt.close()
    }
  }

  @throws[SQLException]
  override def setSchema(schema: String): Unit = {
    checkClosed()
    val stmt = createStatement()
    try {
      if (schema == null) {
        stmt.executeUpdate("SET SESSION search_path TO DEFAULT")
      } else {
        val sb = new StringBuilder()
        sb.append("SET SESSION search_path TO '")
        Utils.escapeLiteral(sb, schema, getStandardConformingStrings())
        sb.append("'")
        stmt.executeUpdate(sb.toString())
        LOGGER.log(Level.FINE, "  setSchema = {0}", schema)
      }
    } finally {
      stmt.close()
    }
  }

  @throws[SQLException]
  override def abort(executor: java.util.concurrent.Executor): Unit = {
    if (executor == null) {
      throw new SQLException("executor is null")
    }
    if (isClosed()) {
      return
    }
    executor.execute(new Runnable {
      override def run(): Unit = abort()
    })
  }

  @throws[SQLException]
  override def setNetworkTimeout(
      executor: java.util.concurrent.Executor,
      milliseconds: Int
  ): Unit = {
    checkClosed()
    if (milliseconds < 0) {
      throw new PSQLException(
        GT.tr(
          "Network timeout must be a value greater than or equal to 0."
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    try {
      queryExecutor.setNetworkTimeout(milliseconds)
    } catch {
      case ioe: IOException =>
        throw new PSQLException(
          GT.tr("Unable to set network timeout."),
          PSQLState.COMMUNICATION_ERROR,
          ioe
        )
    }
  }

  @throws[SQLException]
  override def getNetworkTimeout(): Int = {
    checkClosed()
    try {
      queryExecutor.getNetworkTimeout()
    } catch {
      case ioe: IOException =>
        throw new PSQLException(
          GT.tr("Unable to get network timeout."),
          PSQLState.COMMUNICATION_ERROR,
          ioe
        )
    }
  }

  @throws[SQLException]
  override def setSavepoint(): java.sql.Savepoint = {
    checkClosed()
    if (getAutoCommit()) {
      throw new PSQLException(
        GT.tr("Cannot establish a savepoint in auto-commit mode."),
        PSQLState.NO_ACTIVE_SQL_TRANSACTION
      )
    }
    val savepoint = new PSQLSavepoint(savepointId)
    savepointId += 1
    val pgName = savepoint.getPGName()
    val stmt = createStatement()
    try {
      stmt.executeUpdate("SAVEPOINT " + pgName)
    } finally {
      stmt.close()
    }
    savepoint
  }

  @throws[SQLException]
  override def setSavepoint(name: String): java.sql.Savepoint = {
    checkClosed()
    if (getAutoCommit()) {
      throw new PSQLException(
        GT.tr("Cannot establish a savepoint in auto-commit mode."),
        PSQLState.NO_ACTIVE_SQL_TRANSACTION
      )
    }
    val savepoint = new PSQLSavepoint(name)
    val stmt = createStatement()
    try {
      stmt.executeUpdate("SAVEPOINT " + savepoint.getPGName())
    } finally {
      stmt.close()
    }
    savepoint
  }

  @throws[SQLException]
  override def rollback(savepoint: java.sql.Savepoint): Unit = {
    checkClosed()
    val pgSavepoint = savepoint.asInstanceOf[PSQLSavepoint]
    execSQLUpdate("ROLLBACK TO SAVEPOINT " + pgSavepoint.getPGName())
  }

  @throws[SQLException]
  override def releaseSavepoint(savepoint: java.sql.Savepoint): Unit = {
    checkClosed()
    val pgSavepoint = savepoint.asInstanceOf[PSQLSavepoint]
    execSQLUpdate("RELEASE SAVEPOINT " + pgSavepoint.getPGName())
    pgSavepoint.invalidate()
  }
}
