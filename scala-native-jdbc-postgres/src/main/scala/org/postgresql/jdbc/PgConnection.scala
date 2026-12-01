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
import org.postgresql.PGNotification
import org.postgresql.PGProperty
import org.postgresql.copy.CopyManager
import org.postgresql.core.BaseConnection
import org.postgresql.core.BaseStatement
import org.postgresql.core.CachedQuery
import org.postgresql.core.ConnectionFactory
import org.postgresql.core.Encoding
import org.postgresql.core.Oid
import org.postgresql.core.ProtocolVersion
import org.postgresql.core.Query
import org.postgresql.core.QueryExecutor
import org.postgresql.core.ReplicationProtocol
import org.postgresql.core.ResultHandlerBase
import org.postgresql.core.ServerVersion
import org.postgresql.core.TransactionState
import org.postgresql.core.TypeInfo
import org.postgresql.core.Utils
import org.postgresql.core.Version
import org.postgresql.fastpath.Fastpath
import org.postgresql.geometric.PGbox
import org.postgresql.geometric.PGcircle
import org.postgresql.geometric.PGline
import org.postgresql.geometric.PGlseg
import org.postgresql.geometric.PGpath
import org.postgresql.geometric.PGpoint
import org.postgresql.geometric.PGpolygon
import org.postgresql.largeobject.LargeObjectManager
import org.postgresql.replication.PGReplicationConnection
import org.postgresql.replication.PGReplicationConnectionImpl
import org.postgresql.util.ClassUtils
import org.postgresql.util.DriverInfo
import org.postgresql.util.GT
import org.postgresql.util.HostSpec
import org.postgresql.util.LazyCleaner
import org.postgresql.util.LazyCleanerImpl
import org.postgresql.util.LruCache
import org.postgresql.util.PGBinaryObject
import org.postgresql.util.PGInterval
import org.postgresql.util.PGmoney
import org.postgresql.util.PGobject
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState
import org.postgresql.xml.DefaultPGXmlFactoryFactory
import org.postgresql.xml.LegacyInsecurePGXmlFactoryFactory
import org.postgresql.xml.PGXmlFactoryFactory

import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.sql.{Array => SqlArray}
import java.sql.Blob
import java.sql.CallableStatement
import java.sql.ClientInfoStatus
import java.sql.Clob
import java.sql.Connection
import java.sql.DatabaseMetaData
import java.sql.NClob
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLClientInfoException
import java.sql.SQLException
import java.sql.SQLWarning
import java.sql.SQLXML
import java.sql.Savepoint
import java.sql.Statement
import java.sql.Struct
import java.sql.Types
import java.util.Collections
import java.util.{HashMap => JHashMap}
import java.util.{HashSet => JHashSet}
import java.util.Locale
import java.util.{Map => JMap}
import java.util.NoSuchElementException
import java.util.Properties
import java.util.{Set => JSet}
import java.util.StringTokenizer
import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.Executor
import java.util.concurrent.locks.Condition
import java.util.logging.Level
import java.util.logging.Logger

import scala.scalanative.reflect.Reflect
import scala.util.Using
import scala.util.boundary
import scala.util.boundary.break

object PgConnection {

  private val LOGGER: Logger = Logger.getLogger(classOf[PgConnection].getName)
  private val SUPPORTED_BINARY_OIDS: JSet[Integer] = getSupportedBinaryOids()
  // Scala Native: java.sql.SQLPermission / java.security.Permission do not exist. The permissions are
  // kept by name; they are only ever handed to checkPermission, see there.
  private val SQL_PERMISSION_ABORT: String = "callAbort"
  private val SQL_PERMISSION_NETWORK_TIMEOUT: String = "setNetworkTimeout"

  // Scala Native: there is no java.lang.SecurityManager and no java.lang.invoke. pgjdbc's static
  // initializer looks both up reflectively and, when Class.forName("java.lang.SecurityManager")
  // fails, ignores the error ("Ignore if the security manager is not available") and leaves both
  // handles null. That is the state on Scala Native.
  private val SYSTEM_GET_SECURITY_MANAGER: AnyRef | Null = null
  private val SECURITY_MANAGER_CHECK_PERMISSION: AnyRef | Null = null

  private enum ReadOnlyBehavior extends java.lang.Enum[ReadOnlyBehavior] {
    case ignore, transaction, always
  }

  private def getReadOnlyBehavior(property: String | Null): ReadOnlyBehavior = {
    if (property == null) {
      return ReadOnlyBehavior.transaction
    }
    try {
      ReadOnlyBehavior.valueOf(property)
    } catch {
      case e: IllegalArgumentException =>
        try {
          ReadOnlyBehavior.valueOf(property.toLowerCase(Locale.US))
        } catch {
          case e2: IllegalArgumentException =>
            ReadOnlyBehavior.transaction
        }
    }
  }

  private def getSupportedBinaryOids(): JSet[Integer] = {
    new JHashSet[Integer](
      java.util.Arrays.asList[Integer](
        Oid.BYTEA,
        Oid.INT2,
        Oid.INT4,
        Oid.INT8,
        Oid.FLOAT4,
        Oid.FLOAT8,
        Oid.NUMERIC,
        Oid.TIME,
        Oid.DATE,
        Oid.TIMETZ,
        Oid.TIMESTAMP,
        Oid.TIMESTAMPTZ,
        Oid.BYTEA_ARRAY,
        Oid.INT2_ARRAY,
        Oid.INT4_ARRAY,
        Oid.INT8_ARRAY,
        Oid.OID_ARRAY,
        Oid.FLOAT4_ARRAY,
        Oid.FLOAT8_ARRAY,
        Oid.VARCHAR_ARRAY,
        Oid.TEXT_ARRAY,
        Oid.POINT,
        Oid.BOX,
        Oid.UUID
      )
    )
  }

  /** Gets all oids for which binary transfer can be enabled.
    *
    * @param info
    *   properties
    * @return
    *   oids for which binary transfer can be enabled
    * @throws PSQLException
    *   if any oid is not valid
    */
  @throws[PSQLException]
  private def getBinaryEnabledOids(info: Properties): JSet[Integer] = {
    // check if binary transfer should be enabled for built-in types
    val binaryTransfer = PGProperty.BINARY_TRANSFER.getBoolean(info)
    // get formats that currently have binary protocol support
    val binaryOids = new JHashSet[Integer](32)
    if (binaryTransfer) {
      binaryOids.addAll(SUPPORTED_BINARY_OIDS)
    }
    // add all oids which are enabled for binary transfer by the creator of the connection
    val oids = PGProperty.BINARY_TRANSFER_ENABLE.getOrDefault(info)
    if (oids != null) {
      binaryOids.addAll(getOidSet(oids))
    }
    binaryOids
  }

  /** Gets all oids for which binary transfer should be disabled.
    *
    * @param info
    *   properties
    * @return
    *   oids for which binary transfer should be disabled
    * @throws PSQLException
    *   if any oid is not valid
    */
  @throws[PSQLException]
  private def getBinaryDisabledOids(info: Properties): JSet[? <: Integer] = {
    // check for oids that should explicitly be disabled
    val oids = PGProperty.BINARY_TRANSFER_DISABLE.getOrDefault(info)
    if (oids == null) {
      return Collections.emptySet[Integer]()
    }
    getOidSet(oids)
  }

  @throws[PSQLException]
  private def getOidSet(oidList: String): JSet[? <: Integer] = {
    if (oidList.isEmpty()) {
      return Collections.emptySet[Integer]()
    }
    val oids = new JHashSet[Integer]()
    val tokenizer = new StringTokenizer(oidList, ",")
    while (tokenizer.hasMoreTokens()) {
      val oid = tokenizer.nextToken()
      oids.add(Oid.valueOf(oid))
    }
    oids
  }

  private def oidsToString(oids: JSet[Integer]): String = {
    val sb = new StringBuilder()
    val it = oids.iterator()
    while (it.hasNext()) {
      val oid = it.next()
      sb.append(Oid.toString(oid))
      sb.append(',')
    }
    if (sb.length() > 0) {
      sb.setLength(sb.length() - 1)
    } else {
      sb.append(" <none>")
    }
    sb.toString()
  }

  // Parse a "dirty" integer surrounded by non-numeric characters
  private def integerPart(dirtyString: String): Int = {
    var start = 0

    while (start < dirtyString.length() && !Character.isDigit(dirtyString.charAt(start))) {
      start += 1
    }

    var end = start
    while (end < dirtyString.length() && Character.isDigit(dirtyString.charAt(end))) {
      end += 1
    }

    if (start == end) {
      return 0
    }

    Integer.parseInt(dirtyString.substring(start, end))
  }

  private def checkPermission(sqlPermissionNetworkTimeout: String): Unit = {
    if (SYSTEM_GET_SECURITY_MANAGER != null && SECURITY_MANAGER_CHECK_PERMISSION != null) {
      // Scala Native: unreachable, both handles are always null (no SecurityManager, see above).
      // pgjdbc here invokes System.getSecurityManager() and, if non-null,
      // securityManager.checkPermission(sqlPermission), wrapping any Throwable in a RuntimeException.
    }
  }

  // Scala Native: replaces klass.getDeclaredConstructor().newInstance(), which Scala Native lacks.
  // The no-arg constructor is found through the reflective-instantiation registry; the exceptions
  // follow the JDK: NoSuchMethodException when there is no such constructor, and
  // InvocationTargetException wrapping whatever the constructor throws.
  @throws[Exception]
  private def newInstance[T](klass: Class[? <: T]): T = {
    val name = klass.getName()
    val cls = Reflect
      .lookupInstantiatableClass(name)
      .getOrElse(throw new NoSuchMethodException(name + ".<init>()"))
    val ctor = cls
      .getConstructor()
      .getOrElse(throw new NoSuchMethodException(name + ".<init>()"))
    try {
      ctor.newInstance().asInstanceOf[T]
    } catch {
      case t: Throwable => throw new InvocationTargetException(t)
    }
  }
}

class PgConnection @throws[SQLException] (
    hostSpecs: Array[HostSpec],
    info: Properties,
    url: String
) extends BaseConnection {
  import PgConnection.*

  // Scala: Java runs all field initializers before the constructor body. Every field that has an
  // initializer (or a default value read during construction) is therefore declared first, so the
  // constructor flow below observes and keeps the same values as pgjdbc.

  private val lock: ResourceLock = new ResourceLock()
  // Scala: a field and a method cannot share the name `lockCondition` (see lockCondition()).
  private val lockConditionField: Condition = lock.newCondition()

  private var openStackTrace: Throwable | Null = null

  // Scala Native: not `private`. LazyCleaner treats this object as collectable once nothing
  // references it, and a private field that is written but never read is eliminated (by scalac or
  // by the Scala Native optimizer), which let the GC collect the handle while the owner was alive
  // and run the leak action on a live object (closing a connection in use). A non-private field
  // is kept, so the handle lives exactly as long as its owner, as in pgjdbc.
  // TODO: fix upstream when proven correct
  private[jdbc] val leakHandle: AnyRef = new Object()

  private var disableColumnSanitiser: Boolean = false

  // Default statement prepare threshold.
  protected[jdbc] var prepareThreshold: Int = 0

  /** Default fetch size for statement.
    *
    * @see
    *   PGProperty#DEFAULT_ROW_FETCH_SIZE
    */
  protected[jdbc] var defaultFetchSize: Int = 0

  /** Query timeout for statement.
    *
    * @see
    *   PGProperty#QUERY_TIMEOUT
    */
  protected[jdbc] var queryTimeout: Int = 0

  // Default forcebinary option.
  protected[jdbc] var forcebinary: Boolean = false

  private var rsHoldability: Int = ResultSet.CLOSE_CURSORS_AT_COMMIT
  private var savepointId: Int = 0
  // Connection's autocommit state.
  private var autoCommit: Boolean = true
  // Connection's readonly state.
  private var readOnly: Boolean = false

  // Current warnings; there might be more on queryExecutor too.
  private var firstWarning: SQLWarning | Null = null

  private var xmlFactoryFactory: PGXmlFactoryFactory | Null = null
  /* this is actually the database we are connected to */
  private var catalog: String | Null = null

  // This holds a reference to the Fastpath API if already open
  private var fastpath: Fastpath | Null = null

  // This holds a reference to the LargeObject API if already open
  private var largeobject: LargeObjectManager | Null = null

  /** The current type mappings. */
  protected[jdbc] var typemap: JMap[String, Class[?]] = new JHashMap[String, Class[?]]()

  // This is a cache of the DatabaseMetaData instance for this connection
  protected[jdbc] var metadata: DatabaseMetaData | Null = null

  private var copyManager: CopyManager | Null = null

  //
  // Ctor.
  //

  // Print out the driver version number
  LOGGER.log(Level.FINE, DriverInfo.DRIVER_FULL_NAME)

  /* URL we were created via */
  private val creatingURL: String = url

  private val readOnlyBehavior: ReadOnlyBehavior =
    getReadOnlyBehavior(PGProperty.READ_ONLY_MODE.getOrDefault(info))

  setDefaultFetchSize(PGProperty.DEFAULT_ROW_FETCH_SIZE.getInt(info))

  setQueryTimeout(PGProperty.QUERY_TIMEOUT.getInt(info))

  setPrepareThreshold(PGProperty.PREPARE_THRESHOLD.getInt(info))
  if (prepareThreshold == -1) {
    setForceBinary(true)
  }

  // Now make the initial connection and set up local state
  /* Actual network handler */
  private val queryExecutor: QueryExecutor = ConnectionFactory.openConnection(hostSpecs, info)

  // WARNING for unsupported servers (9.0 and lower are not supported)
  if (LOGGER.isLoggable(Level.WARNING) && !haveMinimumServerVersion(ServerVersion.v9_1)) {
    LOGGER.log(Level.WARNING, "Unsupported Server Version: {0}", queryExecutor.getServerVersion())
  }

  private val setSessionReadOnly: CachedQuery =
    createQuery("SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY", false, true)
  private val setSessionNotReadOnly: CachedQuery =
    createQuery("SET SESSION CHARACTERISTICS AS TRANSACTION READ WRITE", false, true)

  // Set read-only early if requested
  if (PGProperty.READ_ONLY.getBoolean(info)) {
    setReadOnly(true)
  }

  // Filter out database objects for which the current user has no privileges granted from the DatabaseMetaData
  private val hideUnprivilegedObjects: Boolean = PGProperty.HIDE_UNPRIVILEGED_OBJECTS.getBoolean(info)

  /** Oids for which binary transfer should be disabled. */
  private val binaryDisabledOids: JSet[? <: Integer] = {
    // get oids that support binary transfer
    val binaryOids: JSet[Integer] = getBinaryEnabledOids(info)
    // get oids that should be disabled from transfer
    val binaryDisabledOids = getBinaryDisabledOids(info)
    // if there are any, remove them from the enabled ones
    if (!binaryDisabledOids.isEmpty()) {
      binaryOids.removeAll(binaryDisabledOids)
    }

    // split for receive and send for better control
    val useBinarySendForOids: JSet[Integer] = new JHashSet[Integer](binaryOids)

    val useBinaryReceiveForOids: JSet[Integer] = new JHashSet[Integer](binaryOids)

    /*
     * Does not pass unit tests because unit tests expect setDate to have millisecond accuracy
     * whereas the binary transfer only supports date accuracy.
     */
    useBinarySendForOids.remove(Integer.valueOf(Oid.DATE))

    queryExecutor.setBinaryReceiveOids(useBinaryReceiveForOids)
    queryExecutor.setBinarySendOids(useBinarySendForOids)

    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(Level.FINEST, "    types using binary send = {0}", oidsToString(useBinarySendForOids))
      LOGGER.log(Level.FINEST, "    types using binary receive = {0}", oidsToString(useBinaryReceiveForOids))
      LOGGER.log(
        Level.FINEST,
        "    integer date/time = {0}",
        java.lang.Boolean.valueOf(queryExecutor.getIntegerDateTimes())
      )
    }
    binaryDisabledOids
  }

  //
  // String -> text or unknown?
  //

  // Bind String to UNSPECIFIED or VARCHAR?
  private val bindStringAsVarchar: Boolean = {
    val stringType = PGProperty.STRING_TYPE.getOrDefault(info)
    if (stringType != null) {
      if ("unspecified".equalsIgnoreCase(stringType)) {
        false
      } else if ("varchar".equalsIgnoreCase(stringType)) {
        true
      } else {
        throw new PSQLException(
          GT.tr("Unsupported value for stringtype parameter: {0}", stringType),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
    } else {
      true
    }
  }

  // Initialize timestamp stuff
  private val timestampUtils: TimestampUtils =
    new TimestampUtils(!queryExecutor.getIntegerDateTimes(), new QueryExecutorTimeZoneProvider(queryExecutor))

  // Initialize common queries.
  // isParameterized==true so full parse is performed and the engine knows the query
  // is not a compound query with ; inside, so it could use parse/bind/exec messages
  /* Query that runs COMMIT */
  private val commitQuery: Query = createQuery("COMMIT", false, true).query
  /* Query that runs ROLLBACK */
  private val rollbackQuery: Query = createQuery("ROLLBACK", false, true).query

  private val typeCache: TypeInfo = {
    val unknownLength = PGProperty.UNKNOWN_LENGTH.getInt(info)

    // Initialize object handling
    val typeCache = createTypeInfo(this, unknownLength)
    typeCache
  }
  initObjectTypes(info)

  if (PGProperty.LOG_UNCLOSED_CONNECTIONS.getBoolean(info)) {
    openStackTrace = new Throwable("Connection was created at this point:")
  }

  /** This field keeps finalize action alive, so its .finalize() method is called only when the
    * connection itself becomes unreachable. Moving .finalize() to a different object allows JVM to
    * release all the other objects referenced in PgConnection early.
    */
  private val finalizeAction: PgConnectionCleaningAction =
    new PgConnectionCleaningAction(lock, openStackTrace, queryExecutor.getCloseAction())
  // Whether to include error details in logging and exceptions
  private val logServerErrorDetail: Boolean = PGProperty.LOG_SERVER_ERROR_DETAIL.getBoolean(info)
  this.disableColumnSanitiser = PGProperty.DISABLE_COLUMN_SANITISER.getBoolean(info)
  // Convert boolean values to numeric types?
  private val convertBooleanToNumeric: Boolean = PGProperty.CONVERT_BOOLEAN_TO_NUMERIC.getBoolean(info)

  if (haveMinimumServerVersion(ServerVersion.v8_3)) {
    typeCache.addCoreType("uuid", Oid.UUID, Types.OTHER, "java.util.UUID", Oid.UUID_ARRAY)
    typeCache.addCoreType("xml", Oid.XML, Types.SQLXML, "java.sql.SQLXML", Oid.XML_ARRAY)
  }

  private val clientInfo: Properties = new Properties()
  if (haveMinimumServerVersion(ServerVersion.v9_0)) {
    var appName = PGProperty.APPLICATION_NAME.getOrDefault(info)
    if (appName == null) {
      appName = ""
    }
    this.clientInfo.put("ApplicationName", appName)
  }

  private val fieldMetadataCache: LruCache[FieldMetadata.Key, FieldMetadata] =
    new LruCache[FieldMetadata.Key, FieldMetadata](
      Math.max(0, PGProperty.DATABASE_METADATA_CACHE_FIELDS.getInt(info)),
      Math.max(0L, PGProperty.DATABASE_METADATA_CACHE_FIELDS_MIB.getInt(info) * 1024L * 1024L),
      false
    )

  /** Replication protocol in current version postgresql(10devel) supports a limited number of
    * commands.
    */
  private val replicationConnection: Boolean = PGProperty.REPLICATION.getOrDefault(info) != null

  private val xmlFactoryFactoryClass: String | Null = PGProperty.XML_FACTORY_FACTORY.getOrDefault(info)
  private val cleanable: LazyCleaner.Cleanable[IOException] =
    LazyCleanerImpl.getInstance().register(leakHandle, finalizeAction)

  @throws[SQLException]
  private[jdbc] final def borrowQuery(sql: String): CachedQuery =
    queryExecutor.borrowQuery(sql)

  @throws[SQLException]
  private[jdbc] final def borrowCallableQuery(sql: String): CachedQuery =
    queryExecutor.borrowCallableQuery(sql)

  @throws[SQLException]
  private def borrowReturningQuery(sql: String, columnNames: Array[String] | Null): CachedQuery =
    queryExecutor.borrowReturningQuery(sql, columnNames)

  @throws[SQLException]
  override def createQuery(
      sql: String,
      escapeProcessing: Boolean,
      isParameterized: Boolean,
      columnNames: String*
  ): CachedQuery =
    queryExecutor.createQuery(sql, escapeProcessing, isParameterized, columnNames*)

  private[jdbc] def releaseQuery(cachedQuery: CachedQuery): Unit =
    queryExecutor.releaseQuery(cachedQuery)

  override def setFlushCacheOnDeallocate(flushCacheOnDeallocate: Boolean): Unit = {
    queryExecutor.setFlushCacheOnDeallocate(flushCacheOnDeallocate)
    LOGGER.log(Level.FINE, "  setFlushCacheOnDeallocate = {0}", java.lang.Boolean.valueOf(flushCacheOnDeallocate))
  }

  @Deprecated
  override def getTimestampUtils(): TimestampUtils = timestampUtils

  /** Obtain the connection lock and return it. Callers must use try-with-resources to ensure that
    * unlock() is performed on the lock.
    */
  private[jdbc] final def obtainLock(): ResourceLock = lock.obtain()

  /** Return the lock condition for this connection. */
  private[jdbc] final def lockCondition(): Condition = lockConditionField

  @throws[SQLException]
  override def createStatement(): Statement = {
    // We now follow the spec and default to TYPE_FORWARD_ONLY.
    createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)
  }

  @throws[SQLException]
  override def prepareStatement(sql: String): PreparedStatement =
    prepareStatement(sql, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)

  @throws[SQLException]
  override def prepareCall(sql: String): CallableStatement =
    prepareCall(sql, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)

  @throws[SQLException]
  override def getTypeMap(): JMap[String, Class[?]] = {
    checkClosed()
    typemap
  }

  override def getQueryExecutor(): QueryExecutor = queryExecutor

  override def getReplicationProtocol(): ReplicationProtocol =
    queryExecutor.getReplicationProtocol()

  /** This adds a warning to the warning chain.
    *
    * @param warn
    *   warning to add
    */
  def addWarning(warn: SQLWarning): Unit = {
    // Add the warning to the chain
    val firstWarning = this.firstWarning
    if (firstWarning != null) {
      firstWarning.setNextWarning(warn)
    } else {
      this.firstWarning = warn
    }
  }

  @throws[SQLException]
  override def execSQLQuery(s: String): ResultSet =
    execSQLQuery(s, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)

  @throws[SQLException]
  override def execSQLQuery(s: String, resultSetType: Int, resultSetConcurrency: Int): ResultSet = {
    val stat = createStatement(resultSetType, resultSetConcurrency).asInstanceOf[BaseStatement]
    var hasResultSet = stat.executeWithFlags(s, QueryExecutor.QUERY_SUPPRESS_BEGIN)

    while (!hasResultSet && stat.getUpdateCount() != -1) {
      hasResultSet = stat.getMoreResults()
    }

    if (!hasResultSet) {
      throw new PSQLException(GT.tr("No results were returned by the query."), PSQLState.NO_DATA)
    }

    // Transfer warnings to the connection, since the user never
    // has a chance to see the statement itself.
    val warnings = stat.getWarnings()
    if (warnings != null) {
      addWarning(warnings)
    }

    castNonNull(stat.getResultSet(), "hasResultSet==true, yet getResultSet()==null")
  }

  @throws[SQLException]
  override def execSQLUpdate(s: String): Unit = {
    Using.resource(createStatement().asInstanceOf[BaseStatement]) { stmt =>
      if (
        stmt.executeWithFlags(
          s,
          QueryExecutor.QUERY_NO_METADATA | QueryExecutor.QUERY_NO_RESULTS
            | QueryExecutor.QUERY_SUPPRESS_BEGIN
        )
      ) {
        throw new PSQLException(
          GT.tr("A result was returned when none was expected."),
          PSQLState.TOO_MANY_RESULTS
        )
      }

      // Transfer warnings to the connection, since the user never
      // has a chance to see the statement itself.
      val warnings = stmt.getWarnings()
      if (warnings != null) {
        addWarning(warnings)
      }
    }
  }

  @throws[SQLException]
  private[jdbc] def execSQLUpdate(query: CachedQuery): Unit = {
    Using.resource(createStatement().asInstanceOf[BaseStatement]) { stmt =>
      if (
        stmt.executeWithFlags(
          query,
          QueryExecutor.QUERY_NO_METADATA | QueryExecutor.QUERY_NO_RESULTS
            | QueryExecutor.QUERY_SUPPRESS_BEGIN
        )
      ) {
        throw new PSQLException(
          GT.tr("A result was returned when none was expected."),
          PSQLState.TOO_MANY_RESULTS
        )
      }

      // Transfer warnings to the connection, since the user never
      // has a chance to see the statement itself.
      val warnings = stmt.getWarnings()
      if (warnings != null) {
        addWarning(warnings)
      }
    }
  }

  /** In SQL, a result table can be retrieved through a cursor that is named. The current row of a
    * result can be updated or deleted using a positioned update/delete statement that references the
    * cursor name.
    *
    * <p>We do not support positioned update/delete, so this is a no-op.</p>
    *
    * @param cursor
    *   the cursor name
    * @throws SQLException
    *   if a database access error occurs
    */
  @throws[SQLException]
  def setCursorName(cursor: String): Unit = {
    checkClosed()
    // No-op.
  }

  /** getCursorName gets the cursor name.
    *
    * @return
    *   the current cursor name
    * @throws SQLException
    *   if a database access error occurs
    */
  @throws[SQLException]
  def getCursorName(): String | Null = {
    checkClosed()
    null
  }

  /** We are required to bring back certain information by the DatabaseMetaData class. These
    * functions do that.
    *
    * <p>Method getURL() brings back the URL (good job we saved it)</p>
    *
    * @return
    *   the url
    * @throws SQLException
    *   just in case...
    */
  @throws[SQLException]
  def getURL(): String = creatingURL

  /** Method getUserName() brings back the User Name (again, we saved it).
    *
    * @return
    *   the user name
    * @throws SQLException
    *   just in case...
    */
  @throws[SQLException]
  def getUserName(): String = queryExecutor.getUser()

  @throws[SQLException]
  override def getFastpathAPI(): Fastpath = {
    checkClosed()
    if (fastpath == null) {
      fastpath = new Fastpath(this)
    }
    fastpath.asInstanceOf[Fastpath]
  }

  @throws[SQLException]
  override def getLargeObjectAPI(): LargeObjectManager = {
    checkClosed()
    if (largeobject == null) {
      largeobject = new LargeObjectManager(this)
    }
    largeobject.asInstanceOf[LargeObjectManager]
  }

  /** This method is used internally to return an object based around org.postgresql's more unique
    * data types.
    *
    * <p>It uses an internal HashMap to get the handling class. If the type is not supported, then an
    * instance of org.postgresql.util.PGobject is returned.
    *
    * <p>You can use the getValue() or setValue() methods to handle the returned object. Custom
    * objects can have their own methods.
    *
    * @return
    *   PGobject for this type, and set to value
    *
    * @exception SQLException
    *   if value is not correct for this type
    */
  @throws[SQLException]
  override def getObject(`type`: String, value: String | Null, byteValue: Array[Byte] | Null): AnyRef = {
    if (typemap != null) {
      val c = typemap.get(`type`)
      if (c != null) {
        // Handle the type (requires SQLInput & SQLOutput classes to be implemented)
        throw new PSQLException(GT.tr("Custom type maps are not supported."), PSQLState.NOT_IMPLEMENTED)
      }
    }

    var obj: PGobject | Null = null

    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(
        Level.FINEST,
        "Constructing object from type={0} value=<{1}>",
        Array[AnyRef](`type`, value.asInstanceOf[AnyRef])
      )
    }

    try {
      val klass = typeCache.getPGobject(`type`)

      // If className is not null, then try to instantiate it,
      // It must be basetype PGobject

      // This is used to implement the org.postgresql unique types (like lseg,
      // point, etc).

      if (klass != null) {
        val o: PGobject = newInstance[PGobject](klass)
        obj = o
        o.setType(`type`)
        if (byteValue != null && o.isInstanceOf[PGBinaryObject]) {
          val binObj = o.asInstanceOf[PGBinaryObject]
          binObj.setByteValue(byteValue, 0)
        } else {
          o.setValue(value)
        }
      } else {
        // If className is null, then the type is unknown.
        // so return a PGobject with the type set, and the value set
        val o = new PGobject()
        obj = o
        o.setType(`type`)
        o.setValue(value)
      }

      obj.asInstanceOf[PGobject]
    } catch {
      case sx: SQLException =>
        // rethrow the exception. Done because we capture any others next
        throw sx
      case ex: Exception =>
        throw new PSQLException(
          GT.tr("Failed to create object for: {0}.", `type`),
          PSQLState.CONNECTION_FAILURE,
          ex
        )
    }
  }

  protected[jdbc] def createTypeInfo(conn: BaseConnection, unknownLength: Int): TypeInfo =
    new TypeInfoCache(conn, unknownLength)

  override def getTypeInfo(): TypeInfo = typeCache

  @Deprecated
  override def addDataType(`type`: String, name: String): Unit = {
    try {
      // Scala Native: Class.getClassLoader does not exist; ClassUtils.forName ignores the loader.
      addDataType(`type`, ClassUtils.forName(name, classOf[PGobject], null))
    } catch {
      case e: Exception =>
        throw new RuntimeException("Cannot register new type " + `type`, e)
    }
  }

  @throws[SQLException]
  override def addDataType(`type`: String, klass: Class[? <: PGobject]): Unit = {
    checkClosed()
    // first add the data type to the type cache
    typeCache.addDataType(`type`, klass)
    // then check if this type supports binary transfer
    if (classOf[PGBinaryObject].isAssignableFrom(klass) && getPreferQueryMode() != PreferQueryMode.SIMPLE) {
      // try to get an oid for this type (will return 0 if the type does not exist in the database)
      val oid = typeCache.getPGType(`type`)
      // check if oid is there and if it is not disabled for binary transfer
      if (oid > 0 && !binaryDisabledOids.contains(Integer.valueOf(oid))) {
        // allow using binary transfer for receiving and sending of this type
        queryExecutor.addBinaryReceiveOid(oid)
        queryExecutor.addBinarySendOid(oid)
      }
    }
  }

  // This initialises the objectTypes hash map
  @throws[SQLException]
  private def initObjectTypes(info: Properties): Unit = {
    // Add in the types that come packaged with the driver.
    // These can be overridden later if desired.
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
        val typeName = propertyName.substring(9)
        val className = castNonNull(info.getProperty(propertyName))
        val klass: Class[?] =
          try {
            // Scala Native: Class.getClassLoader does not exist; ClassUtils.forName ignores the loader.
            ClassUtils.forName(className, classOf[PGobject], null)
          } catch {
            case cnfe: ClassNotFoundException =>
              throw new PSQLException(
                GT.tr("Unable to load the class {0} responsible for the datatype {1}", className, typeName),
                PSQLState.SYSTEM_ERROR,
                cnfe
              )
          }

        // Scala Native: Class.asSubclass is missing from javalib; ClassUtils.asSubclass has the same contract.
        addDataType(typeName, ClassUtils.asSubclass(klass, classOf[PGobject]))
      }
    }
  }

  /** <B>Note:</B> even though {@code Statement} is automatically closed when it is garbage
    * collected, it is better to close it explicitly to lower resource consumption. The spec says
    * that calling close on a closed connection is a no-op. {@inheritDoc}
    */
  @throws[SQLException]
  override def close(): Unit = {
    if (queryExecutor == null) {
      // This might happen in case constructor throws an exception (e.g. host being not available).
      // When that happens the connection is still registered in the finalizer queue, so it gets finalized
      return
    }
    openStackTrace = null
    try {
      cleanable.clean()
    } catch {
      case e: IOException =>
        throw new PSQLException(GT.tr("Unable to close connection properly"), PSQLState.UNKNOWN_STATE, e)
    }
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
      val firstWarning = this.firstWarning
      if (firstWarning == null) {
        this.firstWarning = newWarnings
      } else if (newWarnings != null) {
        firstWarning.setNextWarning(newWarnings) // Chain them on.
      }

      this.firstWarning
    } finally {
      ignore.close()
    }
  }

  @throws[SQLException]
  override def clearWarnings(): Unit = {
    val ignore = lock.obtain()
    try {
      checkClosed()
      // noinspection ThrowableNotThrown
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
        GT.tr("Cannot change transaction read-only property in the middle of a transaction."),
        PSQLState.ACTIVE_SQL_TRANSACTION
      )
    }

    if (readOnly != this.readOnly && autoCommit && this.readOnlyBehavior == ReadOnlyBehavior.always) {
      execSQLUpdate(if (readOnly) setSessionReadOnly else setSessionNotReadOnly)
    }

    this.readOnly = readOnly
    LOGGER.log(Level.FINE, "  setReadOnly = {0}", java.lang.Boolean.valueOf(readOnly))
  }

  @throws[SQLException]
  override def isReadOnly(): Boolean = {
    checkClosed()
    readOnly
  }

  override def hintReadOnly(): Boolean =
    readOnly && readOnlyBehavior != ReadOnlyBehavior.ignore

  @throws[SQLException]
  override def setAutoCommit(autoCommit: Boolean): Unit = {
    checkClosed()

    if (this.autoCommit == autoCommit) {
      return
    }

    if (!this.autoCommit) {
      commit()
    }

    // if the connection is read only, we need to make sure session settings are
    // correct when autocommit status changed
    if (this.readOnly && readOnlyBehavior == ReadOnlyBehavior.always) {
      // if we are turning on autocommit, we need to set session
      // to read only
      if (autoCommit) {
        this.autoCommit = true
        execSQLUpdate(setSessionReadOnly)
      } else {
        // if we are turning auto commit off, we need to
        // disable session
        execSQLUpdate(setSessionNotReadOnly)
      }
    }

    this.autoCommit = autoCommit
    LOGGER.log(Level.FINE, "  setAutoCommit = {0}", java.lang.Boolean.valueOf(autoCommit))
  }

  @throws[SQLException]
  override def getAutoCommit(): Boolean = {
    checkClosed()
    this.autoCommit
  }

  @throws[SQLException]
  private def executeTransactionCommand(query: Query): Unit = {
    var flags = QueryExecutor.QUERY_NO_METADATA | QueryExecutor.QUERY_NO_RESULTS |
      QueryExecutor.QUERY_SUPPRESS_BEGIN
    if (prepareThreshold == 0) {
      flags |= QueryExecutor.QUERY_ONESHOT
    }

    try {
      getQueryExecutor().execute(query, null, new TransactionCommandHandler(), 0, 0, flags)
    } catch {
      case e: SQLException =>
        // Don't retry composite queries as it might get partially executed
        if (query.getSubqueries() != null || !queryExecutor.willHealOnRetry(e)) {
          throw e
        }
        query.close()
        // retry
        getQueryExecutor().execute(query, null, new TransactionCommandHandler(), 0, 0, flags)
    }
  }

  @throws[SQLException]
  override def commit(): Unit = {
    checkClosed()

    if (autoCommit) {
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
  protected[jdbc] def checkClosed(): Unit = {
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

    if (autoCommit) {
      throw new PSQLException(
        GT.tr("Cannot rollback when autoCommit is enabled."),
        PSQLState.NO_ACTIVE_SQL_TRANSACTION
      )
    }

    if (queryExecutor.getTransactionState() != TransactionState.IDLE) {
      executeTransactionCommand(rollbackQuery)
    } else {
      // just log for debugging
      LOGGER.log(Level.FINE, "Rollback requested but no transaction in progress")
    }
  }

  override def getTransactionState(): TransactionState =
    queryExecutor.getTransactionState()

  @throws[SQLException]
  override def getTransactionIsolation(): Int = {
    checkClosed()

    var level: String | Null = null
    val rs = execSQLQuery("SHOW TRANSACTION ISOLATION LEVEL") // nb: no BEGIN triggered
    if (rs.next()) {
      level = rs.getString(1)
    }
    rs.close()

    // TODO revisit: throw exception instead of silently eating the error in unknown cases?
    if (level == null) {
      return Connection.TRANSACTION_READ_COMMITTED // Best guess.
    }

    level = level.toUpperCase(Locale.US)
    if ("READ COMMITTED".equals(level)) {
      return Connection.TRANSACTION_READ_COMMITTED
    }
    if ("READ UNCOMMITTED".equals(level)) {
      return Connection.TRANSACTION_READ_UNCOMMITTED
    }
    if ("REPEATABLE READ".equals(level)) {
      return Connection.TRANSACTION_REPEATABLE_READ
    }
    if ("SERIALIZABLE".equals(level)) {
      return Connection.TRANSACTION_SERIALIZABLE
    }

    Connection.TRANSACTION_READ_COMMITTED // Best guess.
  }

  @throws[SQLException]
  override def setTransactionIsolation(level: Int): Unit = {
    checkClosed()

    if (queryExecutor.getTransactionState() != TransactionState.IDLE) {
      throw new PSQLException(
        GT.tr("Cannot change transaction isolation level in the middle of a transaction."),
        PSQLState.ACTIVE_SQL_TRANSACTION
      )
    }

    val isolationLevelName = getIsolationLevelName(level)
    if (isolationLevelName == null) {
      throw new PSQLException(
        GT.tr("Transaction isolation level {0} not supported.", Integer.valueOf(level)),
        PSQLState.NOT_IMPLEMENTED
      )
    }

    val isolationLevelSQL =
      "SET SESSION CHARACTERISTICS AS TRANSACTION ISOLATION LEVEL " + isolationLevelName
    execSQLUpdate(isolationLevelSQL) // nb: no BEGIN triggered
    LOGGER.log(Level.FINE, "  setTransactionIsolation = {0}", isolationLevelName)
  }

  protected[jdbc] def getIsolationLevelName(level: Int): String | Null = {
    level match {
      case Connection.TRANSACTION_READ_COMMITTED =>
        "READ COMMITTED"
      case Connection.TRANSACTION_SERIALIZABLE =>
        "SERIALIZABLE"
      case Connection.TRANSACTION_READ_UNCOMMITTED =>
        "READ UNCOMMITTED"
      case Connection.TRANSACTION_REPEATABLE_READ =>
        "REPEATABLE READ"
      case _ =>
        null
    }
  }

  @throws[SQLException]
  override def setCatalog(catalog: String): Unit = {
    checkClosed()
    // no-op
  }

  @throws[SQLException]
  override def getCatalog(): String = {
    checkClosed()
    var catalog = this.catalog
    if (catalog == null) {
      Using.resource(createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)) { stmt =>
        Using.resource(stmt.executeQuery("select current_catalog")) { rs =>
          if (rs.next()) {
            catalog = rs.getString(1)
            this.catalog = catalog
          }
        }
      }
    }
    castNonNull(catalog).asInstanceOf[String]
  }

  def getHideUnprivilegedObjects(): Boolean = hideUnprivilegedObjects

  /** Get server version number.
    *
    * @return
    *   server version number
    */
  def getDBVersionNumber(): String = queryExecutor.getServerVersion()

  /** Get server major version.
    *
    * @return
    *   server major version
    */
  def getServerMajorVersion(): Int = {
    try {
      val versionTokens = new StringTokenizer(queryExecutor.getServerVersion(), ".") // aaXbb.ccYdd
      integerPart(versionTokens.nextToken()) // return X
    } catch {
      case e: NoSuchElementException =>
        0
    }
  }

  /** Get server minor version.
    *
    * @return
    *   server minor version
    */
  def getServerMinorVersion(): Int = {
    try {
      val versionTokens = new StringTokenizer(queryExecutor.getServerVersion(), ".") // aaXbb.ccYdd
      versionTokens.nextToken() // Skip aaXbb
      integerPart(versionTokens.nextToken()) // return Y
    } catch {
      case e: NoSuchElementException =>
        0
    }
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
    Utils.escapeLiteral(null, str, queryExecutor.getStandardConformingStrings()).toString()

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
  override def getNotifications(): Array[PGNotification] = getNotifications(-1)

  @throws[SQLException]
  override def getNotifications(timeoutMillis: Int): Array[PGNotification] = {
    checkClosed()
    getQueryExecutor().processNotifies(timeoutMillis)
    // Backwards-compatibility hand-holding.
    val notifications = queryExecutor.getNotifications()
    notifications
  }

  /** Handler for transaction queries. */
  private class TransactionCommandHandler extends ResultHandlerBase {
    @throws[SQLException]
    override def handleCompletion(): Unit = {
      val warning = getWarning()
      if (warning != null) {
        PgConnection.this.addWarning(warning)
      }
      super.handleCompletion()
    }
  }

  override def getPrepareThreshold(): Int = prepareThreshold

  @throws[SQLException]
  override def setDefaultFetchSize(fetchSize: Int): Unit = {
    if (fetchSize < 0) {
      throw new PSQLException(
        GT.tr("Fetch size must be a value greater than or equal to 0."),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    this.defaultFetchSize = fetchSize
    LOGGER.log(Level.FINE, "  setDefaultFetchSize = {0}", Integer.valueOf(fetchSize))
  }

  override def getDefaultFetchSize(): Int = defaultFetchSize

  @throws[SQLException]
  override def setQueryTimeout(seconds: Int): Unit = {
    if (seconds < 0) {
      throw new PSQLException(
        GT.tr("Query timeout must be a value greater than or equal to 0."),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    this.queryTimeout = seconds
    LOGGER.log(Level.FINE, "  setQueryTimeout = {0}", Integer.valueOf(seconds))
  }

  override def getQueryTimeout(): Int = queryTimeout

  override def setPrepareThreshold(newThreshold: Int): Unit = {
    this.prepareThreshold = newThreshold
    LOGGER.log(Level.FINE, "  setPrepareThreshold = {0}", Integer.valueOf(newThreshold))
  }

  def getForceBinary(): Boolean = forcebinary

  def setForceBinary(newValue: Boolean): Unit = {
    this.forcebinary = newValue
    LOGGER.log(Level.FINE, "  setForceBinary = {0}", java.lang.Boolean.valueOf(newValue))
  }

  @throws[SQLException]
  def setTypeMapImpl(map: JMap[String, Class[?]]): Unit = {
    typemap = map
  }

  override def getLogger(): Logger = LOGGER

  def getProtocolVersion(): ProtocolVersion = queryExecutor.getProtocolVersion()

  override def getStringVarcharFlag(): Boolean = bindStringAsVarchar

  @throws[SQLException]
  override def getCopyAPI(): CopyManager = {
    checkClosed()
    if (copyManager == null) {
      copyManager = new CopyManager(this)
    }
    copyManager.asInstanceOf[CopyManager]
  }

  override def binaryTransferSend(oid: Int): Boolean = queryExecutor.useBinaryForSend(oid)

  override def getBackendPID(): Int = queryExecutor.getBackendPID()

  override def isColumnSanitiserDisabled(): Boolean = this.disableColumnSanitiser

  def setDisableColumnSanitiser(disableColumnSanitiser: Boolean): Unit = {
    this.disableColumnSanitiser = disableColumnSanitiser
    LOGGER.log(Level.FINE, "  setDisableColumnSanitiser = {0}", java.lang.Boolean.valueOf(disableColumnSanitiser))
  }

  override def getPreferQueryMode(): PreferQueryMode = queryExecutor.getPreferQueryMode()

  override def getAutosave(): AutoSave = queryExecutor.getAutoSave()

  override def setAutosave(autoSave: AutoSave): Unit = {
    queryExecutor.setAutoSave(autoSave)
    LOGGER.log(Level.FINE, "  setAutosave = {0}", autoSave.value())
  }

  protected[jdbc] def abort(): Unit = {
    queryExecutor.abort()
  }

  private def getTimer(): Timer = finalizeAction.getTimer()

  override def addTimerTask(timerTask: TimerTask, milliSeconds: Long): Unit = {
    val timer = getTimer()
    timer.schedule(timerTask, milliSeconds)
  }

  override def purgeTimerTasks(): Unit = {
    finalizeAction.purgeTimerTasks()
  }

  @throws[SQLException]
  override def escapeIdentifier(identifier: String): String =
    Utils.escapeIdentifier(null, identifier).toString()

  @throws[SQLException]
  override def escapeLiteral(literal: String): String =
    Utils.escapeLiteral(null, literal, queryExecutor.getStandardConformingStrings()).toString()

  override def getFieldMetadataCache(): LruCache[FieldMetadata.Key, FieldMetadata] =
    fieldMetadataCache

  override def getReplicationAPI(): PGReplicationConnection =
    new PGReplicationConnectionImpl(this)

  @throws[SQLException]
  override def createStatement(
      resultSetType: Int,
      resultSetConcurrency: Int,
      resultSetHoldability: Int
  ): Statement = {
    checkClosed()
    new PgStatement(this, resultSetType, resultSetConcurrency, resultSetHoldability)
  }

  @throws[SQLException]
  override def prepareStatement(
      sql: String,
      resultSetType: Int,
      resultSetConcurrency: Int,
      resultSetHoldability: Int
  ): PreparedStatement = {
    checkClosed()
    new PgPreparedStatement(this, sql, resultSetType, resultSetConcurrency, resultSetHoldability)
  }

  @throws[SQLException]
  override def prepareCall(
      sql: String,
      resultSetType: Int,
      resultSetConcurrency: Int,
      resultSetHoldability: Int
  ): CallableStatement = {
    checkClosed()
    new PgCallableStatement(this, sql, resultSetType, resultSetConcurrency, resultSetHoldability)
  }

  @throws[SQLException]
  override def getMetaData(): DatabaseMetaData = {
    checkClosed()
    if (metadata == null) {
      metadata = new PgDatabaseMetaData(this)
    }
    metadata.asInstanceOf[DatabaseMetaData]
  }

  @throws[SQLException]
  override def setTypeMap(map: JMap[String, Class[?]]): Unit = {
    setTypeMapImpl(map)
    LOGGER.log(Level.FINE, "  setTypeMap = {0}", map)
  }

  @throws[SQLException]
  protected[jdbc] def makeArray(oid: Int, fieldString: String | Null): SqlArray =
    new PgArray(this, oid, fieldString)

  @throws[SQLException]
  protected[jdbc] def makeBlob(oid: Long): Blob =
    new PgBlob(this, oid)

  @throws[SQLException]
  protected[jdbc] def makeClob(oid: Long): Clob =
    new PgClob(this, oid)

  @throws[SQLException]
  protected[jdbc] def makeSQLXML(): SQLXML = {
    // pgjdbc: return new PgSQLXML(this);
    // TODO(slice: XML): PgSQLXML is still an abstract skeleton and cannot be instantiated; restore the
    // line above once it is ported. Tracked as slice blocker ISS-243 (left open on purpose).
    throw Driver.notImplemented(this.getClass(), "makeSQLXML()")
  }

  @throws[SQLException]
  override def createClob(): Clob = {
    checkClosed()
    throw Driver.notImplemented(this.getClass(), "createClob()")
  }

  @throws[SQLException]
  override def createBlob(): Blob = {
    checkClosed()
    throw Driver.notImplemented(this.getClass(), "createBlob()")
  }

  @throws[SQLException]
  override def createNClob(): NClob = {
    checkClosed()
    throw Driver.notImplemented(this.getClass(), "createNClob()")
  }

  @throws[SQLException]
  override def createSQLXML(): SQLXML = {
    checkClosed()
    makeSQLXML()
  }

  @throws[SQLException]
  override def createStruct(typeName: String, attributes: Array[Object]): Struct = {
    checkClosed()
    throw Driver.notImplemented(this.getClass(), "createStruct(String, Object[])")
  }

  @throws[SQLException]
  override def createArrayOf(typeName: String, elements: Object | Null): SqlArray = {
    checkClosed()

    val typeInfo = getTypeInfo()

    val oid = typeInfo.getPGArrayType(typeName)
    val delim = typeInfo.getArrayDelimiter(oid)

    if (oid == Oid.UNSPECIFIED) {
      throw new PSQLException(
        GT.tr("Unable to find server array type for provided name {0}.", typeName),
        PSQLState.INVALID_NAME
      )
    }

    if (elements == null) {
      return makeArray(oid, null: String | Null)
    }

    val arraySupport = ArrayEncoding.getArrayEncoder(elements)
    if (arraySupport.supportBinaryRepresentation(oid) && getPreferQueryMode() != PreferQueryMode.SIMPLE) {
      return new PgArray(this, oid, arraySupport.toBinaryRepresentation(this, elements, oid))
    }

    // Scala Native: a reference array with zero elements in total (`T[1][0]`, `{{}}`) has no element
    // information, so it gets the text-only OBJECT_ARRAY encoder, and PostgreSQL rejects its text form
    // `{{}}`. On the JVM, pgjdbc's typed binary encoders turn such an array into an empty array. Send
    // `{}`, the value they produce. This applies only when reference-array types are erased, so the JVM
    // path is unchanged. See docs/ARRAYS.md 6.5.
    val arrayString =
      if (ArrayEncoding.referenceArrayTypesErased && ArrayEncoding.countArrayLeaves(elements) == 0) "{}"
      else arraySupport.toArrayString(delim, elements)
    makeArray(oid, arrayString)
  }

  @throws[SQLException]
  override def createArrayOf(typeName: String, elements: Array[Object] | Null): SqlArray =
    createArrayOf(typeName, elements: Object | Null)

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
    var changedNetworkTimeout = false
    try {
      val oldNetworkTimeout = getNetworkTimeout()
      val newNetworkTimeout = Math.min(timeout * 1000L, Integer.MAX_VALUE.toLong).toInt
      try {
        // change network timeout only if the new value is less than the current
        // (zero means infinite timeout)
        if (newNetworkTimeout != 0 && (oldNetworkTimeout == 0 || newNetworkTimeout < oldNetworkTimeout)) {
          changedNetworkTimeout = true
          setNetworkTimeout(null, newNetworkTimeout)
        }
        if (replicationConnection) {
          Using.resource(createStatement()) { statement =>
            statement.execute("IDENTIFY_SYSTEM")
          }
        } else {
          Using.resource(createStatement()) { checkConnectionQuery =>
            checkConnectionQuery
              .asInstanceOf[PgStatement]
              .executeWithFlags("", QueryExecutor.QUERY_EXECUTE_AS_SIMPLE)
          }
        }
        true
      } finally {
        if (changedNetworkTimeout) {
          setNetworkTimeout(null, oldNetworkTimeout)
        }
      }
    } catch {
      case e: SQLException =>
        if (PSQLState.IN_FAILED_SQL_TRANSACTION.getState().equals(e.getSQLState())) {
          // "current transaction aborted", assume the connection is up and running
          true
        } else {
          LOGGER.log(Level.FINE, GT.tr("Validating connection."), e)
          false
        }
    }
  }

  @throws[SQLClientInfoException]
  override def setClientInfo(name: String, value: String | Null): Unit = boundary {
    try {
      checkClosed()
    } catch {
      case cause: SQLException =>
        val failures = new JHashMap[String, ClientInfoStatus]()
        failures.put(name, ClientInfoStatus.REASON_UNKNOWN)
        throw new SQLClientInfoException(GT.tr("This connection has been closed."), failures, cause)
    }

    if (haveMinimumServerVersion(ServerVersion.v9_0) && "ApplicationName".equals(name)) {
      var v: String | Null = value
      if (v == null) {
        v = ""
      }
      val oldValue = queryExecutor.getApplicationName()
      if (v.equals(oldValue)) {
        break()
      }

      try {
        val sql = new java.lang.StringBuilder("SET application_name = '")
        Utils.escapeLiteral(sql, v, getStandardConformingStrings())
        sql.append("'")
        execSQLUpdate(sql.toString())
      } catch {
        case sqle: SQLException =>
          val failures = new JHashMap[String, ClientInfoStatus]()
          failures.put(name, ClientInfoStatus.REASON_UNKNOWN)
          throw new SQLClientInfoException(
            GT.tr("Failed to set ClientInfo property: {0}", "ApplicationName"),
            sqle.getSQLState(),
            failures,
            sqle
          )
      }
      if (LOGGER.isLoggable(Level.FINE)) {
        LOGGER.log(Level.FINE, "  setClientInfo = {0} {1}", Array[AnyRef](name, v))
      }
      clientInfo.put(name, v)
      break()
    }

    addWarning(new SQLWarning(GT.tr("ClientInfo property not supported."), PSQLState.NOT_IMPLEMENTED.getState()))
  }

  @throws[SQLClientInfoException]
  override def setClientInfo(properties: Properties): Unit = {
    try {
      checkClosed()
    } catch {
      case cause: SQLException =>
        val failures = new JHashMap[String, ClientInfoStatus]()
        val it = properties.entrySet().iterator()
        while (it.hasNext()) {
          val e = it.next()
          failures.put(e.getKey().asInstanceOf[String], ClientInfoStatus.REASON_UNKNOWN)
        }
        throw new SQLClientInfoException(GT.tr("This connection has been closed."), failures, cause)
    }

    val failures = new JHashMap[String, ClientInfoStatus]()
    for (name <- Array[String]("ApplicationName")) {
      try {
        setClientInfo(name, properties.getProperty(name, null))
      } catch {
        case e: SQLClientInfoException =>
          failures.putAll(e.getFailedProperties())
      }
    }

    if (!failures.isEmpty()) {
      throw new SQLClientInfoException(
        GT.tr("One or more ClientInfo failed."),
        PSQLState.NOT_IMPLEMENTED.getState(),
        failures
      )
    }
  }

  @throws[SQLException]
  override def getClientInfo(name: String): String | Null = {
    checkClosed()
    clientInfo.put("ApplicationName", queryExecutor.getApplicationName())
    clientInfo.getProperty(name)
  }

  @throws[SQLException]
  override def getClientInfo(): Properties = {
    checkClosed()
    clientInfo.put("ApplicationName", queryExecutor.getApplicationName())
    clientInfo
  }

  @throws[SQLException]
  def createQueryObject[T](ifc: Class[T]): T = {
    checkClosed()
    throw Driver.notImplemented(this.getClass(), "createQueryObject(Class<T>)")
  }

  override def getLogServerErrorDetail(): Boolean = logServerErrorDetail

  override def getConvertBooleanToNumeric(): Boolean = convertBooleanToNumeric

  @throws[SQLException]
  override def isWrapperFor(iface: Class[?]): Boolean = {
    checkClosed()
    iface.isAssignableFrom(getClass())
  }

  @throws[SQLException]
  override def unwrap[T](iface: Class[T]): T = {
    checkClosed()
    if (iface.isAssignableFrom(getClass())) {
      return iface.cast(this)
    }
    throw new SQLException("Cannot unwrap to " + iface.getName())
  }

  @throws[SQLException]
  override def getSchema(): String | Null = {
    checkClosed()
    Using.resource(createStatement()) { stmt =>
      Using.resource(stmt.executeQuery("select current_schema()")) { rs =>
        if (!rs.next()) {
          null // Is it ever possible?
        } else {
          rs.getString(1)
        }
      }
    }
  }

  @throws[SQLException]
  override def setSchema(schema: String | Null): Unit = {
    checkClosed()
    Using.resource(createStatement()) { stmt =>
      if (schema == null) {
        stmt.executeUpdate("SET SESSION search_path TO DEFAULT")
      } else {
        val sb = new java.lang.StringBuilder()
        sb.append("SET SESSION search_path TO '")
        Utils.escapeLiteral(sb, schema, getStandardConformingStrings())
        sb.append("'")
        stmt.executeUpdate(sb.toString())
        LOGGER.log(Level.FINE, "  setSchema = {0}", schema)
      }
    }
  }

  class AbortCommand extends Runnable {
    override def run(): Unit = {
      abort()
    }
  }

  @throws[SQLException]
  override def abort(executor: Executor): Unit = {
    if (executor == null) {
      throw new SQLException("executor is null")
    }
    if (isClosed()) {
      return
    }

    checkPermission(SQL_PERMISSION_ABORT)

    val command = new AbortCommand()
    executor.execute(command)
  }

  @throws[SQLException]
  override def setNetworkTimeout(executor: Executor | Null /*not used*/, milliseconds: Int): Unit = {
    checkClosed()

    if (milliseconds < 0) {
      throw new PSQLException(
        GT.tr("Network timeout must be a value greater than or equal to 0."),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    checkPermission(SQL_PERMISSION_NETWORK_TIMEOUT)

    try {
      queryExecutor.setNetworkTimeout(milliseconds)
    } catch {
      case ioe: IOException =>
        throw new PSQLException(GT.tr("Unable to set network timeout."), PSQLState.COMMUNICATION_ERROR, ioe)
    }
  }

  @throws[SQLException]
  override def getNetworkTimeout(): Int = {
    checkClosed()

    try {
      queryExecutor.getNetworkTimeout()
    } catch {
      case ioe: IOException =>
        throw new PSQLException(GT.tr("Unable to get network timeout."), PSQLState.COMMUNICATION_ERROR, ioe)
    }
  }

  @throws[SQLException]
  override def setHoldability(holdability: Int): Unit = {
    checkClosed()

    holdability match {
      case ResultSet.CLOSE_CURSORS_AT_COMMIT | ResultSet.HOLD_CURSORS_OVER_COMMIT =>
        rsHoldability = holdability
      case _ =>
        throw new PSQLException(
          GT.tr("Unknown ResultSet holdability setting: {0}.", Integer.valueOf(holdability)),
          PSQLState.INVALID_PARAMETER_VALUE
        )
    }
    LOGGER.log(Level.FINE, "  setHoldability = {0}", Integer.valueOf(holdability))
  }

  @throws[SQLException]
  override def getHoldability(): Int = {
    checkClosed()
    rsHoldability
  }

  @throws[SQLException]
  override def setSavepoint(): Savepoint = {
    checkClosed()

    var pgName: String = null
    if (getAutoCommit()) {
      throw new PSQLException(
        GT.tr("Cannot establish a savepoint in auto-commit mode."),
        PSQLState.NO_ACTIVE_SQL_TRANSACTION
      )
    }

    val savepoint = new PSQLSavepoint(savepointId)
    savepointId += 1
    pgName = savepoint.getPGName()

    // Note we can't use execSQLUpdate because we don't want
    // to suppress BEGIN.
    val stmt = createStatement()
    stmt.executeUpdate("SAVEPOINT " + pgName)
    stmt.close()

    savepoint
  }

  @throws[SQLException]
  override def setSavepoint(name: String): Savepoint = {
    checkClosed()

    if (getAutoCommit()) {
      throw new PSQLException(
        GT.tr("Cannot establish a savepoint in auto-commit mode."),
        PSQLState.NO_ACTIVE_SQL_TRANSACTION
      )
    }

    val savepoint = new PSQLSavepoint(name)

    // Note we can't use execSQLUpdate because we don't want
    // to suppress BEGIN.
    val stmt = createStatement()
    stmt.executeUpdate("SAVEPOINT " + savepoint.getPGName())
    stmt.close()

    savepoint
  }

  @throws[SQLException]
  override def rollback(savepoint: Savepoint): Unit = {
    checkClosed()

    val pgSavepoint = savepoint.asInstanceOf[PSQLSavepoint]
    execSQLUpdate("ROLLBACK TO SAVEPOINT " + pgSavepoint.getPGName())
  }

  @throws[SQLException]
  override def releaseSavepoint(savepoint: Savepoint): Unit = {
    checkClosed()

    val pgSavepoint = savepoint.asInstanceOf[PSQLSavepoint]
    execSQLUpdate("RELEASE SAVEPOINT " + pgSavepoint.getPGName())
    pgSavepoint.invalidate()
  }

  @throws[SQLException]
  override def createStatement(resultSetType: Int, resultSetConcurrency: Int): Statement = {
    checkClosed()
    createStatement(resultSetType, resultSetConcurrency, getHoldability())
  }

  @throws[SQLException]
  override def prepareStatement(sql: String, resultSetType: Int, resultSetConcurrency: Int): PreparedStatement = {
    checkClosed()
    prepareStatement(sql, resultSetType, resultSetConcurrency, getHoldability())
  }

  @throws[SQLException]
  override def prepareCall(sql: String, resultSetType: Int, resultSetConcurrency: Int): CallableStatement = {
    checkClosed()
    prepareCall(sql, resultSetType, resultSetConcurrency, getHoldability())
  }

  @throws[SQLException]
  override def prepareStatement(sql: String, autoGeneratedKeys: Int): PreparedStatement = {
    if (autoGeneratedKeys != Statement.RETURN_GENERATED_KEYS) {
      return prepareStatement(sql)
    }

    prepareStatement(sql, (null: Array[String] | Null))
  }

  @throws[SQLException]
  override def prepareStatement(sql: String, columnIndexes: Array[Int] | Null): PreparedStatement = {
    if (columnIndexes != null && columnIndexes.length == 0) {
      return prepareStatement(sql)
    }

    checkClosed()
    throw new PSQLException(GT.tr("Returning autogenerated keys is not supported."), PSQLState.NOT_IMPLEMENTED)
  }

  @throws[SQLException]
  override def prepareStatement(sql: String, columnNames: Array[String] | Null): PreparedStatement = {
    if (columnNames != null && columnNames.length == 0) {
      return prepareStatement(sql)
    }

    val cachedQuery = borrowReturningQuery(sql, columnNames)
    val ps =
      new PgPreparedStatement(
        this,
        cachedQuery,
        ResultSet.TYPE_FORWARD_ONLY,
        ResultSet.CONCUR_READ_ONLY,
        getHoldability()
      )
    val query = cachedQuery.query
    val sqlCommand = query.getSqlCommand()
    if (sqlCommand != null) {
      ps.wantsGeneratedKeysAlways = sqlCommand.isReturningKeywordPresent()
    } else {
      // If composite query is given, just ignore "generated keys" arguments
    }
    ps
  }

  override final def getParameterStatuses(): JMap[String, String] =
    queryExecutor.getParameterStatuses()

  override final def getParameterStatus(parameterName: String): String | Null =
    queryExecutor.getParameterStatus(parameterName)

  override def getAdaptiveFetch(): Boolean = queryExecutor.getAdaptiveFetch()

  override def setAdaptiveFetch(adaptiveFetch: Boolean): Unit = {
    queryExecutor.setAdaptiveFetch(adaptiveFetch)
  }

  @throws[SQLException]
  override def getXmlFactoryFactory(): PGXmlFactoryFactory = {
    var xmlFactoryFactory = this.xmlFactoryFactory
    if (xmlFactoryFactory != null) {
      return xmlFactoryFactory
    }
    if (xmlFactoryFactoryClass == null || "".equals(xmlFactoryFactoryClass)) {
      xmlFactoryFactory = DefaultPGXmlFactoryFactory.INSTANCE
    } else if ("LEGACY_INSECURE".equals(xmlFactoryFactoryClass)) {
      xmlFactoryFactory = LegacyInsecurePGXmlFactoryFactory.INSTANCE
    } else {
      val className: String = xmlFactoryFactoryClass
      val clazz: Class[? <: PGXmlFactoryFactory] =
        try {
          // Scala Native: Class.getClassLoader does not exist; ClassUtils.forName ignores the loader.
          ClassUtils.forName(className, classOf[PGXmlFactoryFactory], null)
        } catch {
          case ex: ClassNotFoundException =>
            throw new PSQLException(
              GT.tr("Could not instantiate xmlFactoryFactory: {0}", xmlFactoryFactoryClass),
              PSQLState.INVALID_PARAMETER_VALUE,
              ex
            )
        }
      try {
        // Scala Native: Class.asSubclass is missing from javalib; ClassUtils.asSubclass has the same contract.
        xmlFactoryFactory = newInstance[PGXmlFactoryFactory](ClassUtils.asSubclass(clazz, classOf[PGXmlFactoryFactory]))
      } catch {
        case ex: Exception =>
          throw new PSQLException(
            GT.tr("Could not instantiate xmlFactoryFactory: {0}", xmlFactoryFactoryClass),
            PSQLState.INVALID_PARAMETER_VALUE,
            ex
          )
      }
    }
    this.xmlFactoryFactory = xmlFactoryFactory
    xmlFactoryFactory.asInstanceOf[PGXmlFactoryFactory]
  }
}
