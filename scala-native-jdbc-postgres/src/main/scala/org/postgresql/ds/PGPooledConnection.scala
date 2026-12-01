/*
 * Copyright (c) 2004, PostgreSQL Global Development Group.
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ds

import org.postgresql.{PGConnection, PGNotification, PGStatement}
import org.postgresql.copy.CopyManager
import org.postgresql.fastpath.Fastpath
import org.postgresql.jdbc.{AutoSave, PreferQueryMode}
import org.postgresql.largeobject.LargeObjectManager
import org.postgresql.replication.PGReplicationConnection
import org.postgresql.util.{GT, PGobject, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.io.{InputStream, Reader}
import java.lang.reflect.UndeclaredThrowableException
import java.math.BigDecimal
import java.net.URL
import java.sql.{Array => SqlArray, *}
import java.util.{ArrayList, Calendar, List => JList, Map => JMap, Properties}
import java.util.concurrent.Executor
import javax.sql.{
  ConnectionEvent,
  ConnectionEventListener,
  PooledConnection,
  StatementEventListener
}

/** PostgreSQL implementation of the PooledConnection interface. This shouldn't
  * be used directly, as the pooling client should just interact with the
  * ConnectionPool instead.
  *
  * @author
  *   Aaron Mulder (ammulder@chariotsolutions.com)
  * @author
  *   Csaba Nagy (ncsaba@yahoo.com)
  * @see
  *   org.postgresql.ds.PGConnectionPoolDataSource
  *
  * @constructor
  *   Creates a new PooledConnection representing the specified physical
  *   connection.
  * @param con
  *   connection
  * @param autoCommit
  *   whether to autocommit
  * @param isXA
  *   whether connection is a XA connection
  */
class PGPooledConnection(
    private var con: Connection | Null,
    private val autoCommit: Boolean,
    private val isXA: Boolean
) extends PooledConnection {
  import PGPooledConnection.*

  private val listeners: JList[ConnectionEventListener] =
    new ArrayList[ConnectionEventListener]()
  private var last: ConnectionHandler | Null = null

  def this(con: Connection, autoCommit: Boolean) = this(con, autoCommit, false)

  /** Adds a listener for close or fatal error events on the connection handed
    * out to a client.
    */
  override def addConnectionEventListener(
      connectionEventListener: ConnectionEventListener
  ): Unit = {
    listeners.add(connectionEventListener)
    ()
  }

  /** Removes a listener for close or fatal error events on the connection
    * handed out to a client.
    */
  override def removeConnectionEventListener(
      connectionEventListener: ConnectionEventListener
  ): Unit = {
    listeners.remove(connectionEventListener)
    ()
  }

  /** Closes the physical database connection represented by this
    * PooledConnection. If any client has a connection based on this
    * PooledConnection, it is forcibly closed as well.
    */
  @throws[SQLException]
  override def close(): Unit = {
    val con = this.con
    val last = this.last
    if (last != null) {
      last.close()
      if (con != null && !con.isClosed()) {
        if (!con.getAutoCommit()) {
          try {
            con.rollback()
          } catch {
            case ignored: SQLException =>
            // TODO: should we rethrow it?
          }
        }
      }
    }
    // Java: if (con == null) { return; }
    if (con != null) {
      try {
        con.close()
      } finally {
        this.con = null
      }
    }
  }

  /** Gets a handle for a client to use. This is a wrapper around the physical
    * connection, so the client can call close and it will just return the
    * connection to the pool without really closing the physical connection.
    *
    * <p> According to the JDBC 2.0 Optional Package spec (6.2.3), only one
    * client may have an active handle to the connection at a time, so if there
    * is a previous handle active when this is called, the previous one is
    * forcibly closed and its work rolled back. </p>
    */
  @throws[SQLException]
  override def getConnection(): Connection = {
    val con = this.con
    if (con == null) {
      // Before throwing the exception, let's notify the registered listeners about the error
      val sqlException =
        new PSQLException(
          GT.tr("This PooledConnection has already been closed."),
          PSQLState.CONNECTION_DOES_NOT_EXIST
        )
      fireConnectionFatalError(sqlException)
      throw sqlException
    }
    // If any error occurs while opening a new connection, the listeners
    // have to be notified. This gives a chance to connection pools to
    // eliminate bad pooled connections.
    try {
      // Only one connection can be open at a time from this PooledConnection. See JDBC 2.0 Optional
      // Package spec section 6.2.3
      val last = this.last
      if (last != null) {
        last.close()
        if (con != null) {
          if (!con.getAutoCommit()) {
            try {
              con.rollback()
            } catch {
              case ignored: SQLException =>
              // TODO: should we rethrow it?
            }
          }
          con.clearWarnings()
        }
      }
      /*
       * In XA-mode, autocommit is handled in PGXAConnection, because it depends on whether an
       * XA-transaction is open or not
       */
      if (!isXA && con != null) {
        con.setAutoCommit(autoCommit)
      }
    } catch {
      case sqlException: SQLException =>
        fireConnectionFatalError(sqlException)
        throw sqlException.fillInStackTrace().asInstanceOf[SQLException]
    }
    val handler = new ConnectionHandler(castNonNull(con))
    last = handler

    // Scala Native: no java.lang.reflect.Proxy. pgjdbc builds
    // Proxy.newProxyInstance(getClass().getClassLoader(),
    //   new Class[]{Connection.class, PGConnection.class}, handler);
    // ConnectionProxy is the hand-written equivalent of that proxy class.
    val proxyCon: Connection = new ConnectionProxy(handler)
    handler.setProxy(proxyCon)
    proxyCon
  }

  /** Used to fire a connection closed event to all listeners.
    */
  private[ds] def fireConnectionClosed(): Unit = {
    var evt: ConnectionEvent | Null = null
    // Copy the listener list so the listener can remove itself during this method call
    val local: Array[ConnectionEventListener] =
      listeners.toArray(new Array[ConnectionEventListener](0))
    for (listener <- local) {
      if (evt == null) {
        evt = createConnectionEvent(null)
      }
      listener.connectionClosed(evt)
    }
  }

  /** Used to fire a connection error event to all listeners.
    */
  private[ds] def fireConnectionFatalError(e: SQLException): Unit = {
    var evt: ConnectionEvent | Null = null
    // Copy the listener list so the listener can remove itself during this method call
    val local: Array[ConnectionEventListener] =
      listeners.toArray(new Array[ConnectionEventListener](0))
    for (listener <- local) {
      if (evt == null) {
        evt = createConnectionEvent(e)
      }
      listener.connectionErrorOccurred(evt)
    }
  }

  protected def createConnectionEvent(e: SQLException | Null): ConnectionEvent =
    if (e == null) new ConnectionEvent(this) else new ConnectionEvent(this, e)

  /** Fires a connection error event, but only if we think the exception is
    * fatal.
    *
    * @param e
    *   the SQLException to consider
    */
  private def fireConnectionError(e: SQLException): Unit = {
    if (isFatalState(e.getSQLState())) {
      fireConnectionFatalError(e)
    }
    // Java: if (!isFatalState(e.getSQLState())) { return; } fireConnectionFatalError(e);
  }

  /** Instead of declaring a class implementing Connection, which would have to
    * be updated for every JDK rev, use a dynamic proxy to handle all calls
    * through the Connection interface. This is the part that requires JDK 1.3
    * or higher, though JDK 1.2 could be supported with a 3rd-party proxy
    * package.
    *
    * Scala Native: there is no `java.lang.reflect.Proxy`/`InvocationHandler`,
    * so the single `invoke(Object proxy, Method method, Object[] args)` of
    * pgjdbc is split into one method per branch (`proxyToString`,
    * `proxyIsClosed`, `proxyClose`, `invoke*` for "check closed, then
    * method.invoke(con, args), firing fatal errors"), and the proxy class
    * itself is the hand-written [[ConnectionProxy]], which implements every
    * method of `Connection` and `PGConnection` by routing it to the branch
    * pgjdbc's `invoke` would take for it.
    */
  private class ConnectionHandler(private var con: Connection | Null) {
    // the Connection the client is currently using, which is a proxy
    private var proxy: Connection | Null = null
    private var automatic: Boolean = false

    // ---- invoke(): "From Object" branch ----

    // "toString"
    def proxyToString(): String =
      "Pooled connection wrapping physical connection " + con

    // "equals" (proxy == args[0]) and "hashCode" (System.identityHashCode(proxy))
    // only need the proxy itself and are implemented in ConnectionProxy.
    // Any other Object method: try { method.invoke(con, args) } catch
    // (InvocationTargetException e) { throw e.getTargetException(); }
    // A JVM proxy only dispatches toString/equals/hashCode of Object to its
    // InvocationHandler, so that fallback is unreachable and has no
    // counterpart here.

    // ---- invoke(): "All the rest is from the Connection or PGConnection interface" ----

    // "isClosed"
    def proxyIsClosed(): Boolean = {
      val con = this.con
      con == null || con.isClosed()
    }

    // "close"
    def proxyClose(): Unit = {
      val con = this.con
      // we are already closed and a double close
      // is not an error.
      if (con != null) {
        var ex: SQLException | Null = null
        if (!con.isClosed()) {
          if (!isXA && !con.getAutoCommit()) {
            try {
              con.rollback()
            } catch {
              case e: SQLException =>
                ex = e
            }
          }
          con.clearWarnings()
        }
        this.con = null
        this.proxy = null
        last = null
        fireConnectionClosed()
        if (ex != null) {
          throw ex
        }
      }
    }

    private def checkOpen(): Connection = {
      val con = this.con
      if (con == null || con.isClosed()) {
        throw new PSQLException(
          if (automatic)
            GT.tr(
              "Connection has been closed automatically because a new connection was opened for the same PooledConnection or the PooledConnection has been closed."
            )
          else GT.tr("Connection has been closed."),
          PSQLState.CONNECTION_DOES_NOT_EXIST
        )
      }
      con
    }

    // From here on in, we invoke via reflection, catch exceptions,
    // and check if they're fatal before rethrowing.
    private def invokeChecked[T](method: Connection => T): T = {
      val con = checkOpen()
      try {
        method(con)
      } catch {
        case te: SQLException =>
          fireConnectionError(
            te
          ) // Tell listeners about exception if it's fatal
          throw te
      }
    }

    /** Any `java.sql.Connection` method (they all declare
      * `throws SQLException`).
      */
    def invoke[T](method: Connection => T): T =
      declaresSQLException(invokeChecked(method))

    /** `Connection.setClientInfo`, which declares only
      * `throws SQLClientInfoException`.
      */
    def invokeClientInfo[T](method: Connection => T): T =
      declaresSQLClientInfoException(invokeChecked(method))

    // Scala Native: method.invoke(con, args) of a PGConnection method on a
    // physical connection that is not a PGConnection fails with
    // IllegalArgumentException; the cast below fails with ClassCastException.
    // pgjdbc only ever wraps its own PgConnection, so both are unreachable.

    /** A `PGConnection` method declaring `throws SQLException`. */
    def invokePG[T](method: PGConnection => T): T =
      declaresSQLException(
        invokeChecked(c => method(c.asInstanceOf[PGConnection]))
      )

    /** A `PGConnection` method declaring no checked exception. */
    def invokePGUndeclared[T](method: PGConnection => T): T =
      declaresNothing(invokeChecked(c => method(c.asInstanceOf[PGConnection])))

    // "createStatement" / "prepareCall" / "prepareStatement": the physical
    // statement is wrapped in a statement proxy.
    def invokeCreateStatement(method: Connection => Statement): Statement =
      invoke { con =>
        val st = castNonNull(method(con))
        new StatementProxy(new StatementHandler(this, st)): Statement
      }

    def invokePrepareCall(
        method: Connection => CallableStatement
    ): CallableStatement =
      invoke { con =>
        val st = castNonNull(method(con))
        new CallableStatementProxy(
          new StatementHandler(this, st)
        ): CallableStatement
      }

    def invokePrepareStatement(
        method: Connection => PreparedStatement
    ): PreparedStatement =
      invoke { con =>
        val st = castNonNull(method(con))
        new PreparedStatementProxy(
          new StatementHandler(this, st)
        ): PreparedStatement
      }

    // ---- end of invoke() ----

    def getProxy(): Connection = castNonNull(proxy)

    def setProxy(proxy: Connection): Unit = {
      this.proxy = proxy
    }

    def close(): Unit = {
      if (con != null) {
        automatic = true
      }
      con = null
      proxy = null
      // No close event fired here: see JDBC 2.0 Optional Package spec section 6.3
    }

    // Java: @SuppressWarnings("UnusedMethod")
    def isClosed(): Boolean = con == null
  }

  /** Scala Native: hand-written stand-in for the `Proxy.newProxyInstance(...,
    * new Class[]{Connection.class, PGConnection.class}, handler)` instance of
    * pgjdbc. Every method of both interfaces, including the JDK `default`
    * methods of `Connection` and the `default` `PGConnection.alterUserPassword`
    * (a JVM proxy routes default methods through `invoke` as well, where they
    * reach `method.invoke(con, args)` after the closed check), is routed to the
    * [[ConnectionHandler]] branch pgjdbc's `invoke` takes for it. A JVM proxy
    * also rethrows a checked exception that the interface method does not
    * declare wrapped in `UndeclaredThrowableException`; the `invoke*` variants
    * reproduce that per method.
    */
  private final class ConnectionProxy(handler: ConnectionHandler)
      extends Connection
      with PGConnection {

    // ---- From Object ----

    override def toString(): String = handler.proxyToString()

    override def equals(obj: Any): Boolean = this eq obj.asInstanceOf[AnyRef]

    override def hashCode(): Int = System.identityHashCode(this)

    // ---- Special cases of invoke() ----

    @throws[SQLException]
    override def isClosed(): Boolean =
      declaresSQLException(handler.proxyIsClosed())

    @throws[SQLException]
    override def close(): Unit =
      declaresSQLException(handler.proxyClose())

    @throws[SQLException]
    override def createStatement(): Statement =
      handler.invokeCreateStatement(_.createStatement())
    @throws[SQLException]
    override def createStatement(
        resultSetType: Int,
        resultSetConcurrency: Int
    ): Statement =
      handler.invokeCreateStatement(
        _.createStatement(resultSetType, resultSetConcurrency)
      )
    @throws[SQLException]
    override def createStatement(
        resultSetType: Int,
        resultSetConcurrency: Int,
        resultSetHoldability: Int
    ): Statement =
      handler.invokeCreateStatement(
        _.createStatement(
          resultSetType,
          resultSetConcurrency,
          resultSetHoldability
        )
      )

    @throws[SQLException]
    override def prepareCall(sql: String): CallableStatement =
      handler.invokePrepareCall(_.prepareCall(sql))
    @throws[SQLException]
    override def prepareCall(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int
    ): CallableStatement =
      handler.invokePrepareCall(
        _.prepareCall(sql, resultSetType, resultSetConcurrency)
      )
    @throws[SQLException]
    override def prepareCall(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int,
        resultSetHoldability: Int
    ): CallableStatement =
      handler.invokePrepareCall(
        _.prepareCall(
          sql,
          resultSetType,
          resultSetConcurrency,
          resultSetHoldability
        )
      )

    @throws[SQLException]
    override def prepareStatement(sql: String): PreparedStatement =
      handler.invokePrepareStatement(_.prepareStatement(sql))
    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int
    ): PreparedStatement =
      handler.invokePrepareStatement(
        _.prepareStatement(sql, resultSetType, resultSetConcurrency)
      )
    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int,
        resultSetHoldability: Int
    ): PreparedStatement =
      handler.invokePrepareStatement(
        _.prepareStatement(
          sql,
          resultSetType,
          resultSetConcurrency,
          resultSetHoldability
        )
      )
    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        autoGeneratedKeys: Int
    ): PreparedStatement =
      handler.invokePrepareStatement(_.prepareStatement(sql, autoGeneratedKeys))
    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        columnIndexes: Array[Int]
    ): PreparedStatement =
      handler.invokePrepareStatement(_.prepareStatement(sql, columnIndexes))
    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        columnNames: Array[String]
    ): PreparedStatement =
      handler.invokePrepareStatement(_.prepareStatement(sql, columnNames))

    // ---- java.sql.Wrapper: method.invoke(con, args) ----

    @throws[SQLException]
    override def unwrap[T](iface: Class[T]): T =
      handler.invoke(_.unwrap[T](iface))
    @throws[SQLException]
    override def isWrapperFor(iface: Class[?]): Boolean =
      handler.invoke(_.isWrapperFor(iface))

    // ---- java.sql.Connection: method.invoke(con, args) ----

    @throws[SQLException]
    override def nativeSQL(sql: String): String =
      handler.invoke(_.nativeSQL(sql))
    @throws[SQLException]
    override def setAutoCommit(autoCommit: Boolean): Unit =
      handler.invoke(_.setAutoCommit(autoCommit))
    @throws[SQLException]
    override def getAutoCommit(): Boolean =
      handler.invoke(_.getAutoCommit())
    @throws[SQLException]
    override def commit(): Unit =
      handler.invoke(_.commit())
    @throws[SQLException]
    override def rollback(): Unit =
      handler.invoke(_.rollback())
    @throws[SQLException]
    override def getMetaData(): DatabaseMetaData =
      handler.invoke(_.getMetaData())
    @throws[SQLException]
    override def setReadOnly(readOnly: Boolean): Unit =
      handler.invoke(_.setReadOnly(readOnly))
    @throws[SQLException]
    override def isReadOnly(): Boolean =
      handler.invoke(_.isReadOnly())
    @throws[SQLException]
    override def setCatalog(catalog: String): Unit =
      handler.invoke(_.setCatalog(catalog))
    @throws[SQLException]
    override def getCatalog(): String =
      handler.invoke(_.getCatalog())
    @throws[SQLException]
    override def setTransactionIsolation(level: Int): Unit =
      handler.invoke(_.setTransactionIsolation(level))
    @throws[SQLException]
    override def getTransactionIsolation(): Int =
      handler.invoke(_.getTransactionIsolation())
    @throws[SQLException]
    override def getWarnings(): SQLWarning =
      handler.invoke(_.getWarnings())
    @throws[SQLException]
    override def clearWarnings(): Unit =
      handler.invoke(_.clearWarnings())
    @throws[SQLException]
    override def getTypeMap(): JMap[String, Class[?]] =
      handler.invoke(_.getTypeMap())
    @throws[SQLException]
    override def setTypeMap(map: JMap[String, Class[?]]): Unit =
      handler.invoke(_.setTypeMap(map))
    @throws[SQLException]
    override def setHoldability(holdability: Int): Unit =
      handler.invoke(_.setHoldability(holdability))
    @throws[SQLException]
    override def getHoldability(): Int =
      handler.invoke(_.getHoldability())
    @throws[SQLException]
    override def setSavepoint(): Savepoint =
      handler.invoke(_.setSavepoint())
    @throws[SQLException]
    override def setSavepoint(name: String): Savepoint =
      handler.invoke(_.setSavepoint(name))
    @throws[SQLException]
    override def rollback(savepoint: Savepoint): Unit =
      handler.invoke(_.rollback(savepoint))
    @throws[SQLException]
    override def releaseSavepoint(savepoint: Savepoint): Unit =
      handler.invoke(_.releaseSavepoint(savepoint))
    @throws[SQLException]
    override def createClob(): Clob =
      handler.invoke(_.createClob())
    @throws[SQLException]
    override def createBlob(): Blob =
      handler.invoke(_.createBlob())
    @throws[SQLException]
    override def createNClob(): NClob =
      handler.invoke(_.createNClob())
    @throws[SQLException]
    override def createSQLXML(): SQLXML =
      handler.invoke(_.createSQLXML())
    @throws[SQLException]
    override def isValid(timeout: Int): Boolean =
      handler.invoke(_.isValid(timeout))
    @throws[SQLClientInfoException]
    override def setClientInfo(name: String, value: String): Unit =
      handler.invokeClientInfo(_.setClientInfo(name, value))
    @throws[SQLClientInfoException]
    override def setClientInfo(properties: Properties): Unit =
      handler.invokeClientInfo(_.setClientInfo(properties))
    @throws[SQLException]
    override def getClientInfo(name: String): String =
      handler.invoke(_.getClientInfo(name))
    @throws[SQLException]
    override def getClientInfo(): Properties =
      handler.invoke(_.getClientInfo())
    @throws[SQLException]
    override def createArrayOf(
        typeName: String,
        elements: Array[Object]
    ): SqlArray =
      handler.invoke(_.createArrayOf(typeName, elements))
    @throws[SQLException]
    override def createStruct(
        typeName: String,
        attributes: Array[Object]
    ): Struct =
      handler.invoke(_.createStruct(typeName, attributes))
    @throws[SQLException]
    override def setSchema(schema: String): Unit =
      handler.invoke(_.setSchema(schema))
    @throws[SQLException]
    override def getSchema(): String =
      handler.invoke(_.getSchema())
    @throws[SQLException]
    override def abort(executor: Executor): Unit =
      handler.invoke(_.abort(executor))
    @throws[SQLException]
    override def setNetworkTimeout(
        executor: Executor,
        milliseconds: Int
    ): Unit =
      handler.invoke(_.setNetworkTimeout(executor, milliseconds))
    @throws[SQLException]
    override def getNetworkTimeout(): Int =
      handler.invoke(_.getNetworkTimeout())

    // JDK default methods: a JVM proxy routes them through invoke() too, so they get the
    // closed check and reach the physical object's implementation via method.invoke.
    // Scala Native: PgConnection does not override beginRequest, endRequest,
    // setShardingKeyIfValid and setShardingKey, and the Native java.sql.Connection
    // shim carries no JDK default bodies: the physical connection has no
    // implementation of them on Native, so reaching these delegations fails
    // exactly like calling the methods on PgConnection directly.
    @throws[SQLException]
    override def beginRequest(): Unit =
      handler.invoke(_.beginRequest())
    @throws[SQLException]
    override def endRequest(): Unit =
      handler.invoke(_.endRequest())
    @throws[SQLException]
    override def setShardingKeyIfValid(
        shardingKey: ShardingKey,
        superShardingKey: ShardingKey,
        timeout: Int
    ): Boolean =
      handler.invoke(
        _.setShardingKeyIfValid(shardingKey, superShardingKey, timeout)
      )
    @throws[SQLException]
    override def setShardingKeyIfValid(
        shardingKey: ShardingKey,
        timeout: Int
    ): Boolean =
      handler.invoke(_.setShardingKeyIfValid(shardingKey, timeout))
    @throws[SQLException]
    override def setShardingKey(
        shardingKey: ShardingKey,
        superShardingKey: ShardingKey
    ): Unit =
      handler.invoke(_.setShardingKey(shardingKey, superShardingKey))
    @throws[SQLException]
    override def setShardingKey(shardingKey: ShardingKey): Unit =
      handler.invoke(_.setShardingKey(shardingKey))

    // ---- org.postgresql.PGConnection: method.invoke(con, args) ----

    @throws[SQLException]
    override def createArrayOf(
        typeName: String,
        elements: Object | Null
    ): SqlArray =
      handler.invokePG(_.createArrayOf(typeName, elements))
    @throws[SQLException]
    override def getNotifications(): Array[PGNotification] =
      handler.invokePG(_.getNotifications())
    @throws[SQLException]
    override def getNotifications(timeoutMillis: Int): Array[PGNotification] =
      handler.invokePG(_.getNotifications(timeoutMillis))
    @throws[SQLException]
    override def getCopyAPI(): CopyManager =
      handler.invokePG(_.getCopyAPI())
    @throws[SQLException]
    override def getLargeObjectAPI(): LargeObjectManager =
      handler.invokePG(_.getLargeObjectAPI())
    @throws[SQLException]
    override def getFastpathAPI(): Fastpath =
      handler.invokePG(_.getFastpathAPI())
    @Deprecated override def addDataType(
        `type`: String,
        className: String
    ): Unit =
      handler.invokePGUndeclared(_.addDataType(`type`, className))
    @throws[SQLException]
    override def addDataType(
        `type`: String,
        klass: Class[? <: PGobject]
    ): Unit =
      handler.invokePG(_.addDataType(`type`, klass))
    override def setPrepareThreshold(threshold: Int): Unit =
      handler.invokePGUndeclared(_.setPrepareThreshold(threshold))
    override def getPrepareThreshold(): Int =
      handler.invokePGUndeclared(_.getPrepareThreshold())
    @throws[SQLException]
    override def setDefaultFetchSize(fetchSize: Int): Unit =
      handler.invokePG(_.setDefaultFetchSize(fetchSize))
    override def getDefaultFetchSize(): Int =
      handler.invokePGUndeclared(_.getDefaultFetchSize())
    @throws[SQLException]
    override def setQueryTimeout(seconds: Int): Unit =
      handler.invokePG(_.setQueryTimeout(seconds))
    override def getQueryTimeout(): Int =
      handler.invokePGUndeclared(_.getQueryTimeout())
    override def getBackendPID(): Int =
      handler.invokePGUndeclared(_.getBackendPID())
    @throws[SQLException]
    override def cancelQuery(): Unit =
      handler.invokePG(_.cancelQuery())
    @throws[SQLException]
    override def escapeIdentifier(identifier: String): String =
      handler.invokePG(_.escapeIdentifier(identifier))
    @throws[SQLException]
    override def escapeLiteral(literal: String): String =
      handler.invokePG(_.escapeLiteral(literal))
    override def getPreferQueryMode(): PreferQueryMode =
      handler.invokePGUndeclared(_.getPreferQueryMode())
    override def getAutosave(): AutoSave =
      handler.invokePGUndeclared(_.getAutosave())
    override def setAutosave(autoSave: AutoSave): Unit =
      handler.invokePGUndeclared(_.setAutosave(autoSave))
    override def getReplicationAPI(): PGReplicationConnection =
      handler.invokePGUndeclared(_.getReplicationAPI())
    // default method: method.invoke(con, args) runs it on the physical connection
    @throws[SQLException]
    override def alterUserPassword(
        user: String,
        newPassword: Array[Char],
        encryptionType: String | Null
    ): Unit =
      handler.invokePG(_.alterUserPassword(user, newPassword, encryptionType))
    override def getParameterStatuses(): JMap[String, String] =
      handler.invokePGUndeclared(_.getParameterStatuses())
    override def getParameterStatus(parameterName: String): String | Null =
      handler.invokePGUndeclared(_.getParameterStatus(parameterName))
    override def setAdaptiveFetch(adaptiveFetch: Boolean): Unit =
      handler.invokePGUndeclared(_.setAdaptiveFetch(adaptiveFetch))
    override def getAdaptiveFetch(): Boolean =
      handler.invokePGUndeclared(_.getAdaptiveFetch())
  }

  /** Instead of declaring classes implementing Statement, PreparedStatement,
    * and CallableStatement, which would have to be updated for every JDK rev,
    * use a dynamic proxy to handle all calls through the Statement interfaces.
    * This is the part that requires JDK 1.3 or higher, though JDK 1.2 could be
    * supported with a 3rd-party proxy package.
    *
    * <p>The StatementHandler is required in order to return the proper
    * Connection proxy for the getConnection method.</p>
    *
    * Scala Native: as for [[ConnectionHandler]], `invoke` is split into one
    * method per branch and the proxies are the hand-written [[StatementProxy]]
    * / [[PreparedStatementProxy]] / [[CallableStatementProxy]].
    */
  private class StatementHandler(
      private var con: ConnectionHandler | Null,
      private var st: Statement | Null
  ) {

    // ---- invoke(): "From Object" branch ----

    // "toString"
    def proxyToString(): String =
      "Pooled statement wrapping physical statement " + st

    // "hashCode" (System.identityHashCode(proxy)) and "equals" (proxy == args[0])
    // only need the proxy itself and are implemented in StatementProxy.
    // Any other Object method: return method.invoke(st, args); unreachable,
    // a JVM proxy only dispatches toString/equals/hashCode of Object to its
    // InvocationHandler.

    // ---- invoke(): "All the rest is from the Statement interface" ----

    // "isClosed"
    def proxyIsClosed(): Boolean = {
      val st = this.st
      st == null || st.isClosed()
    }

    // "close"
    def proxyClose(): Unit = {
      val st = this.st
      if (!(st == null || st.isClosed())) {
        con = null
        this.st = null
        st.close()
      }
    }

    private def checkOpen(): Statement = {
      val st = this.st
      if (st == null || st.isClosed()) {
        throw new PSQLException(
          GT.tr("Statement has been closed."),
          PSQLState.OBJECT_NOT_IN_STATE
        )
      }
      st
    }

    // "getConnection"
    def proxyGetConnection(): Connection = {
      checkOpen()
      castNonNull(con)
        .getProxy() // the proxied connection, not a physical connection
    }

    // Delegate the call to the proxied Statement.
    private def invokeChecked[T](method: Statement => T): T = {
      val st = checkOpen()
      try {
        method(st)
      } catch {
        case te: SQLException =>
          fireConnectionError(
            te
          ) // Tell listeners about exception if it's fatal
          throw te
      }
    }

    // Scala Native: the casts below stand for method.invoke(st, args) with a
    // Method of PreparedStatement / CallableStatement / PGStatement; the proxy
    // only exposes the interfaces the physical statement was created with, so
    // they cannot fail for statements created by pgjdbc.

    /** A `Statement` method (they all declare `throws SQLException`). */
    def invoke[T](method: Statement => T): T =
      declaresSQLException(invokeChecked(method))

    /** A `PreparedStatement` method. */
    def invokePrepared[T](method: PreparedStatement => T): T =
      declaresSQLException(
        invokeChecked(st => method(st.asInstanceOf[PreparedStatement]))
      )

    /** A `CallableStatement` method. */
    def invokeCallable[T](method: CallableStatement => T): T =
      declaresSQLException(
        invokeChecked(st => method(st.asInstanceOf[CallableStatement]))
      )

    /** A `PGStatement` method declaring `throws SQLException`. */
    def invokePG[T](method: PGStatement => T): T =
      declaresSQLException(
        invokeChecked(st => method(st.asInstanceOf[PGStatement]))
      )

    /** A `PGStatement` method declaring no checked exception. */
    def invokePGUndeclared[T](method: PGStatement => T): T =
      declaresNothing(invokeChecked(st => method(st.asInstanceOf[PGStatement])))
  }

  /** Scala Native: hand-written stand-in for the `Proxy.newProxyInstance(...,
    * new Class[]{Statement.class, PGStatement.class}, new
    * StatementHandler(this, st))` instance returned by `createStatement`. Every
    * method of both interfaces, including the JDK `default` methods, is routed
    * to the [[StatementHandler]] branch pgjdbc's `invoke` takes for it.
    */
  private class StatementProxy(protected val handler: StatementHandler)
      extends Statement
      with PGStatement {

    // ---- From Object ----

    override def toString(): String = handler.proxyToString()

    override def hashCode(): Int = System.identityHashCode(this)

    override def equals(obj: Any): Boolean = this eq obj.asInstanceOf[AnyRef]

    // ---- Special cases of invoke() ----

    @throws[SQLException]
    override def isClosed(): Boolean =
      declaresSQLException(handler.proxyIsClosed())

    @throws[SQLException]
    override def close(): Unit =
      declaresSQLException(handler.proxyClose())

    @throws[SQLException]
    override def getConnection(): Connection =
      declaresSQLException(handler.proxyGetConnection())

    // ---- java.sql.Wrapper: method.invoke(st, args) ----

    @throws[SQLException]
    override def unwrap[T](iface: Class[T]): T =
      handler.invoke(_.unwrap[T](iface))
    @throws[SQLException]
    override def isWrapperFor(iface: Class[?]): Boolean =
      handler.invoke(_.isWrapperFor(iface))

    // ---- java.sql.Statement: method.invoke(st, args) ----

    @throws[SQLException]
    override def executeQuery(sql: String): ResultSet =
      handler.invoke(_.executeQuery(sql))
    @throws[SQLException]
    override def executeUpdate(sql: String): Int =
      handler.invoke(_.executeUpdate(sql))
    @throws[SQLException]
    override def getMaxFieldSize(): Int =
      handler.invoke(_.getMaxFieldSize())
    @throws[SQLException]
    override def setMaxFieldSize(max: Int): Unit =
      handler.invoke(_.setMaxFieldSize(max))
    @throws[SQLException]
    override def getMaxRows(): Int =
      handler.invoke(_.getMaxRows())
    @throws[SQLException]
    override def setMaxRows(max: Int): Unit =
      handler.invoke(_.setMaxRows(max))
    @throws[SQLException]
    override def setEscapeProcessing(enable: Boolean): Unit =
      handler.invoke(_.setEscapeProcessing(enable))
    @throws[SQLException]
    override def getQueryTimeout(): Int =
      handler.invoke(_.getQueryTimeout())
    @throws[SQLException]
    override def setQueryTimeout(seconds: Int): Unit =
      handler.invoke(_.setQueryTimeout(seconds))
    @throws[SQLException]
    override def cancel(): Unit =
      handler.invoke(_.cancel())
    @throws[SQLException]
    override def getWarnings(): SQLWarning =
      handler.invoke(_.getWarnings())
    @throws[SQLException]
    override def clearWarnings(): Unit =
      handler.invoke(_.clearWarnings())
    @throws[SQLException]
    override def setCursorName(name: String): Unit =
      handler.invoke(_.setCursorName(name))
    @throws[SQLException]
    override def execute(sql: String): Boolean =
      handler.invoke(_.execute(sql))
    @throws[SQLException]
    override def getResultSet(): ResultSet =
      handler.invoke(_.getResultSet())
    @throws[SQLException]
    override def getUpdateCount(): Int =
      handler.invoke(_.getUpdateCount())
    @throws[SQLException]
    override def getMoreResults(): Boolean =
      handler.invoke(_.getMoreResults())
    @throws[SQLException]
    override def setFetchDirection(direction: Int): Unit =
      handler.invoke(_.setFetchDirection(direction))
    @throws[SQLException]
    override def getFetchDirection(): Int =
      handler.invoke(_.getFetchDirection())
    @throws[SQLException]
    override def setFetchSize(rows: Int): Unit =
      handler.invoke(_.setFetchSize(rows))
    @throws[SQLException]
    override def getFetchSize(): Int =
      handler.invoke(_.getFetchSize())
    @throws[SQLException]
    override def getResultSetConcurrency(): Int =
      handler.invoke(_.getResultSetConcurrency())
    @throws[SQLException]
    override def getResultSetType(): Int =
      handler.invoke(_.getResultSetType())
    @throws[SQLException]
    override def addBatch(sql: String): Unit =
      handler.invoke(_.addBatch(sql))
    @throws[SQLException]
    override def clearBatch(): Unit =
      handler.invoke(_.clearBatch())
    @throws[SQLException]
    override def executeBatch(): Array[Int] =
      handler.invoke(_.executeBatch())
    @throws[SQLException]
    override def getMoreResults(current: Int): Boolean =
      handler.invoke(_.getMoreResults(current))
    @throws[SQLException]
    override def getGeneratedKeys(): ResultSet =
      handler.invoke(_.getGeneratedKeys())
    @throws[SQLException]
    override def executeUpdate(sql: String, autoGeneratedKeys: Int): Int =
      handler.invoke(_.executeUpdate(sql, autoGeneratedKeys))
    @throws[SQLException]
    override def executeUpdate(sql: String, columnIndexes: Array[Int]): Int =
      handler.invoke(_.executeUpdate(sql, columnIndexes))
    @throws[SQLException]
    override def executeUpdate(sql: String, columnNames: Array[String]): Int =
      handler.invoke(_.executeUpdate(sql, columnNames))
    @throws[SQLException]
    override def execute(sql: String, autoGeneratedKeys: Int): Boolean =
      handler.invoke(_.execute(sql, autoGeneratedKeys))
    @throws[SQLException]
    override def execute(sql: String, columnIndexes: Array[Int]): Boolean =
      handler.invoke(_.execute(sql, columnIndexes))
    @throws[SQLException]
    override def execute(sql: String, columnNames: Array[String]): Boolean =
      handler.invoke(_.execute(sql, columnNames))
    @throws[SQLException]
    override def getResultSetHoldability(): Int =
      handler.invoke(_.getResultSetHoldability())
    @throws[SQLException]
    override def setPoolable(poolable: Boolean): Unit =
      handler.invoke(_.setPoolable(poolable))
    @throws[SQLException]
    override def isPoolable(): Boolean =
      handler.invoke(_.isPoolable())
    @throws[SQLException]
    override def closeOnCompletion(): Unit =
      handler.invoke(_.closeOnCompletion())
    @throws[SQLException]
    override def isCloseOnCompletion(): Boolean =
      handler.invoke(_.isCloseOnCompletion())

    // JDK default methods: a JVM proxy routes them through invoke() too, so they get the
    // closed check and reach the physical object's implementation via method.invoke.
    // Scala Native: PgStatement does not override enquoteLiteral,
    // enquoteIdentifier, isSimpleIdentifier and enquoteNCharLiteral, and the
    // Native java.sql.Statement shim carries no JDK default bodies: the physical
    // statement has no implementation of them on Native, so reaching these
    // delegations fails exactly like calling the methods on PgStatement directly.
    @throws[SQLException]
    override def getLargeUpdateCount(): Long =
      handler.invoke(_.getLargeUpdateCount())
    @throws[SQLException]
    override def setLargeMaxRows(max: Long): Unit =
      handler.invoke(_.setLargeMaxRows(max))
    @throws[SQLException]
    override def getLargeMaxRows(): Long =
      handler.invoke(_.getLargeMaxRows())
    @throws[SQLException]
    override def executeLargeBatch(): Array[Long] =
      handler.invoke(_.executeLargeBatch())
    @throws[SQLException]
    override def executeLargeUpdate(sql: String): Long =
      handler.invoke(_.executeLargeUpdate(sql))
    @throws[SQLException]
    override def executeLargeUpdate(sql: String, autoGeneratedKeys: Int): Long =
      handler.invoke(_.executeLargeUpdate(sql, autoGeneratedKeys))
    @throws[SQLException]
    override def executeLargeUpdate(
        sql: String,
        columnIndexes: Array[Int]
    ): Long =
      handler.invoke(_.executeLargeUpdate(sql, columnIndexes))
    @throws[SQLException]
    override def executeLargeUpdate(
        sql: String,
        columnNames: Array[String]
    ): Long =
      handler.invoke(_.executeLargeUpdate(sql, columnNames))
    @throws[SQLException]
    override def enquoteLiteral(`val`: String): String =
      handler.invoke(_.enquoteLiteral(`val`))
    @throws[SQLException]
    override def enquoteIdentifier(
        identifier: String,
        alwaysQuote: Boolean
    ): String =
      handler.invoke(_.enquoteIdentifier(identifier, alwaysQuote))
    @throws[SQLException]
    override def isSimpleIdentifier(identifier: String): Boolean =
      handler.invoke(_.isSimpleIdentifier(identifier))
    @throws[SQLException]
    override def enquoteNCharLiteral(`val`: String): String =
      handler.invoke(_.enquoteNCharLiteral(`val`))

    // ---- org.postgresql.PGStatement: method.invoke(st, args) ----

    @throws[SQLException]
    override def getLastOID(): Long =
      handler.invokePG(_.getLastOID())
    @deprecated("As of build 302, replaced by setPrepareThreshold(int)", "7.3")
    @throws[SQLException]
    override def setUseServerPrepare(flag: Boolean): Unit =
      handler.invokePG(_.setUseServerPrepare(flag))
    override def isUseServerPrepare(): Boolean =
      handler.invokePGUndeclared(_.isUseServerPrepare())
    @throws[SQLException]
    override def setPrepareThreshold(threshold: Int): Unit =
      handler.invokePG(_.setPrepareThreshold(threshold))
    override def getPrepareThreshold(): Int =
      handler.invokePGUndeclared(_.getPrepareThreshold())
    override def setAdaptiveFetch(adaptiveFetch: Boolean): Unit =
      handler.invokePGUndeclared(_.setAdaptiveFetch(adaptiveFetch))
    override def getAdaptiveFetch(): Boolean =
      handler.invokePGUndeclared(_.getAdaptiveFetch())
  }

  /** Scala Native: hand-written stand-in for the proxy implementing
    * `PreparedStatement` and `PGStatement` returned by `prepareStatement`.
    */
  private class PreparedStatementProxy(handler: StatementHandler)
      extends StatementProxy(handler)
      with PreparedStatement {

    // ---- java.sql.PreparedStatement: method.invoke(st, args) ----

    @throws[SQLException]
    override def executeQuery(): ResultSet =
      handler.invokePrepared(_.executeQuery())
    @throws[SQLException]
    override def executeUpdate(): Int =
      handler.invokePrepared(_.executeUpdate())
    @throws[SQLException]
    override def setNull(parameterIndex: Int, sqlType: Int): Unit =
      handler.invokePrepared(_.setNull(parameterIndex, sqlType))
    @throws[SQLException]
    override def setBoolean(parameterIndex: Int, x: Boolean): Unit =
      handler.invokePrepared(_.setBoolean(parameterIndex, x))
    @throws[SQLException]
    override def setByte(parameterIndex: Int, x: Byte): Unit =
      handler.invokePrepared(_.setByte(parameterIndex, x))
    @throws[SQLException]
    override def setShort(parameterIndex: Int, x: Short): Unit =
      handler.invokePrepared(_.setShort(parameterIndex, x))
    @throws[SQLException]
    override def setInt(parameterIndex: Int, x: Int): Unit =
      handler.invokePrepared(_.setInt(parameterIndex, x))
    @throws[SQLException]
    override def setLong(parameterIndex: Int, x: Long): Unit =
      handler.invokePrepared(_.setLong(parameterIndex, x))
    @throws[SQLException]
    override def setFloat(parameterIndex: Int, x: Float): Unit =
      handler.invokePrepared(_.setFloat(parameterIndex, x))
    @throws[SQLException]
    override def setDouble(parameterIndex: Int, x: Double): Unit =
      handler.invokePrepared(_.setDouble(parameterIndex, x))
    @throws[SQLException]
    override def setBigDecimal(parameterIndex: Int, x: BigDecimal): Unit =
      handler.invokePrepared(_.setBigDecimal(parameterIndex, x))
    @throws[SQLException]
    override def setString(parameterIndex: Int, x: String): Unit =
      handler.invokePrepared(_.setString(parameterIndex, x))
    @throws[SQLException]
    override def setBytes(parameterIndex: Int, x: Array[Byte]): Unit =
      handler.invokePrepared(_.setBytes(parameterIndex, x))
    @throws[SQLException]
    override def setDate(parameterIndex: Int, x: Date): Unit =
      handler.invokePrepared(_.setDate(parameterIndex, x))
    @throws[SQLException]
    override def setTime(parameterIndex: Int, x: Time): Unit =
      handler.invokePrepared(_.setTime(parameterIndex, x))
    @throws[SQLException]
    override def setTimestamp(parameterIndex: Int, x: Timestamp): Unit =
      handler.invokePrepared(_.setTimestamp(parameterIndex, x))
    @throws[SQLException]
    override def setAsciiStream(
        parameterIndex: Int,
        x: InputStream,
        length: Int
    ): Unit =
      handler.invokePrepared(_.setAsciiStream(parameterIndex, x, length))
    @throws[SQLException]
    override def setUnicodeStream(
        parameterIndex: Int,
        x: InputStream,
        length: Int
    ): Unit =
      handler.invokePrepared(_.setUnicodeStream(parameterIndex, x, length))
    @throws[SQLException]
    override def setBinaryStream(
        parameterIndex: Int,
        x: InputStream,
        length: Int
    ): Unit =
      handler.invokePrepared(_.setBinaryStream(parameterIndex, x, length))
    @throws[SQLException]
    override def clearParameters(): Unit =
      handler.invokePrepared(_.clearParameters())
    @throws[SQLException]
    override def setObject(
        parameterIndex: Int,
        x: Object,
        targetSqlType: Int
    ): Unit =
      handler.invokePrepared(_.setObject(parameterIndex, x, targetSqlType))
    @throws[SQLException]
    override def setObject(parameterIndex: Int, x: Object): Unit =
      handler.invokePrepared(_.setObject(parameterIndex, x))
    @throws[SQLException]
    override def execute(): Boolean =
      handler.invokePrepared(_.execute())
    @throws[SQLException]
    override def addBatch(): Unit =
      handler.invokePrepared(_.addBatch())
    @throws[SQLException]
    override def setCharacterStream(
        parameterIndex: Int,
        reader: Reader,
        length: Int
    ): Unit =
      handler.invokePrepared(
        _.setCharacterStream(parameterIndex, reader, length)
      )
    @throws[SQLException]
    override def setRef(parameterIndex: Int, x: Ref): Unit =
      handler.invokePrepared(_.setRef(parameterIndex, x))
    @throws[SQLException]
    override def setBlob(parameterIndex: Int, x: Blob): Unit =
      handler.invokePrepared(_.setBlob(parameterIndex, x))
    @throws[SQLException]
    override def setClob(parameterIndex: Int, x: Clob): Unit =
      handler.invokePrepared(_.setClob(parameterIndex, x))
    @throws[SQLException]
    override def setArray(parameterIndex: Int, x: SqlArray): Unit =
      handler.invokePrepared(_.setArray(parameterIndex, x))
    @throws[SQLException]
    override def getMetaData(): ResultSetMetaData =
      handler.invokePrepared(_.getMetaData())
    @throws[SQLException]
    override def setDate(parameterIndex: Int, x: Date, cal: Calendar): Unit =
      handler.invokePrepared(_.setDate(parameterIndex, x, cal))
    @throws[SQLException]
    override def setTime(parameterIndex: Int, x: Time, cal: Calendar): Unit =
      handler.invokePrepared(_.setTime(parameterIndex, x, cal))
    @throws[SQLException]
    override def setTimestamp(
        parameterIndex: Int,
        x: Timestamp,
        cal: Calendar
    ): Unit =
      handler.invokePrepared(_.setTimestamp(parameterIndex, x, cal))
    @throws[SQLException]
    override def setNull(
        parameterIndex: Int,
        sqlType: Int,
        typeName: String
    ): Unit =
      handler.invokePrepared(_.setNull(parameterIndex, sqlType, typeName))
    @throws[SQLException]
    override def setURL(parameterIndex: Int, x: URL): Unit =
      handler.invokePrepared(_.setURL(parameterIndex, x))
    @throws[SQLException]
    override def getParameterMetaData(): ParameterMetaData =
      handler.invokePrepared(_.getParameterMetaData())
    @throws[SQLException]
    override def setRowId(parameterIndex: Int, x: RowId): Unit =
      handler.invokePrepared(_.setRowId(parameterIndex, x))
    @throws[SQLException]
    override def setNString(parameterIndex: Int, value: String): Unit =
      handler.invokePrepared(_.setNString(parameterIndex, value))
    @throws[SQLException]
    override def setNCharacterStream(
        parameterIndex: Int,
        value: Reader,
        length: Long
    ): Unit =
      handler.invokePrepared(
        _.setNCharacterStream(parameterIndex, value, length)
      )
    @throws[SQLException]
    override def setNClob(parameterIndex: Int, value: NClob): Unit =
      handler.invokePrepared(_.setNClob(parameterIndex, value))
    @throws[SQLException]
    override def setClob(
        parameterIndex: Int,
        reader: Reader,
        length: Long
    ): Unit =
      handler.invokePrepared(_.setClob(parameterIndex, reader, length))
    @throws[SQLException]
    override def setBlob(
        parameterIndex: Int,
        inputStream: InputStream,
        length: Long
    ): Unit =
      handler.invokePrepared(_.setBlob(parameterIndex, inputStream, length))
    @throws[SQLException]
    override def setNClob(
        parameterIndex: Int,
        reader: Reader,
        length: Long
    ): Unit =
      handler.invokePrepared(_.setNClob(parameterIndex, reader, length))
    @throws[SQLException]
    override def setSQLXML(parameterIndex: Int, xmlObject: SQLXML): Unit =
      handler.invokePrepared(_.setSQLXML(parameterIndex, xmlObject))
    @throws[SQLException]
    override def setObject(
        parameterIndex: Int,
        x: Object,
        targetSqlType: Int,
        scaleOrLength: Int
    ): Unit =
      handler.invokePrepared(
        _.setObject(parameterIndex, x, targetSqlType, scaleOrLength)
      )
    @throws[SQLException]
    override def setAsciiStream(
        parameterIndex: Int,
        x: InputStream,
        length: Long
    ): Unit =
      handler.invokePrepared(_.setAsciiStream(parameterIndex, x, length))
    @throws[SQLException]
    override def setBinaryStream(
        parameterIndex: Int,
        x: InputStream,
        length: Long
    ): Unit =
      handler.invokePrepared(_.setBinaryStream(parameterIndex, x, length))
    @throws[SQLException]
    override def setCharacterStream(
        parameterIndex: Int,
        reader: Reader,
        length: Long
    ): Unit =
      handler.invokePrepared(
        _.setCharacterStream(parameterIndex, reader, length)
      )
    @throws[SQLException]
    override def setAsciiStream(parameterIndex: Int, x: InputStream): Unit =
      handler.invokePrepared(_.setAsciiStream(parameterIndex, x))
    @throws[SQLException]
    override def setBinaryStream(parameterIndex: Int, x: InputStream): Unit =
      handler.invokePrepared(_.setBinaryStream(parameterIndex, x))
    @throws[SQLException]
    override def setCharacterStream(parameterIndex: Int, reader: Reader): Unit =
      handler.invokePrepared(_.setCharacterStream(parameterIndex, reader))
    @throws[SQLException]
    override def setNCharacterStream(parameterIndex: Int, value: Reader): Unit =
      handler.invokePrepared(_.setNCharacterStream(parameterIndex, value))
    @throws[SQLException]
    override def setClob(parameterIndex: Int, reader: Reader): Unit =
      handler.invokePrepared(_.setClob(parameterIndex, reader))
    @throws[SQLException]
    override def setBlob(parameterIndex: Int, inputStream: InputStream): Unit =
      handler.invokePrepared(_.setBlob(parameterIndex, inputStream))
    @throws[SQLException]
    override def setNClob(parameterIndex: Int, reader: Reader): Unit =
      handler.invokePrepared(_.setNClob(parameterIndex, reader))

    // JDK default methods: a JVM proxy routes them through invoke() too, so they get the
    // closed check and reach the physical object's implementation via method.invoke.
    @throws[SQLException]
    override def setObject(
        parameterIndex: Int,
        x: Object,
        targetSqlType: SQLType,
        scaleOrLength: Int
    ): Unit =
      handler.invokePrepared(
        _.setObject(parameterIndex, x, targetSqlType, scaleOrLength)
      )
    @throws[SQLException]
    override def setObject(
        parameterIndex: Int,
        x: Object,
        targetSqlType: SQLType
    ): Unit =
      handler.invokePrepared(_.setObject(parameterIndex, x, targetSqlType))
    @throws[SQLException]
    override def executeLargeUpdate(): Long =
      handler.invokePrepared(_.executeLargeUpdate())
  }

  /** Scala Native: hand-written stand-in for the proxy implementing
    * `CallableStatement` and `PGStatement` returned by `prepareCall`.
    */
  private final class CallableStatementProxy(handler: StatementHandler)
      extends PreparedStatementProxy(handler)
      with CallableStatement {

    // ---- java.sql.CallableStatement: method.invoke(st, args) ----

    @throws[SQLException]
    override def registerOutParameter(parameterIndex: Int, sqlType: Int): Unit =
      handler.invokeCallable(_.registerOutParameter(parameterIndex, sqlType))
    @throws[SQLException]
    override def registerOutParameter(
        parameterIndex: Int,
        sqlType: Int,
        scale: Int
    ): Unit =
      handler.invokeCallable(
        _.registerOutParameter(parameterIndex, sqlType, scale)
      )
    @throws[SQLException]
    override def wasNull(): Boolean =
      handler.invokeCallable(_.wasNull())
    @throws[SQLException]
    override def getString(parameterIndex: Int): String =
      handler.invokeCallable(_.getString(parameterIndex))
    @throws[SQLException]
    override def getBoolean(parameterIndex: Int): Boolean =
      handler.invokeCallable(_.getBoolean(parameterIndex))
    @throws[SQLException]
    override def getByte(parameterIndex: Int): Byte =
      handler.invokeCallable(_.getByte(parameterIndex))
    @throws[SQLException]
    override def getShort(parameterIndex: Int): Short =
      handler.invokeCallable(_.getShort(parameterIndex))
    @throws[SQLException]
    override def getInt(parameterIndex: Int): Int =
      handler.invokeCallable(_.getInt(parameterIndex))
    @throws[SQLException]
    override def getLong(parameterIndex: Int): Long =
      handler.invokeCallable(_.getLong(parameterIndex))
    @throws[SQLException]
    override def getFloat(parameterIndex: Int): Float =
      handler.invokeCallable(_.getFloat(parameterIndex))
    @throws[SQLException]
    override def getDouble(parameterIndex: Int): Double =
      handler.invokeCallable(_.getDouble(parameterIndex))
    @throws[SQLException]
    override def getBigDecimal(parameterIndex: Int, scale: Int): BigDecimal =
      handler.invokeCallable(_.getBigDecimal(parameterIndex, scale))
    @throws[SQLException]
    override def getBytes(parameterIndex: Int): Array[Byte] =
      handler.invokeCallable(_.getBytes(parameterIndex))
    @throws[SQLException]
    override def getDate(parameterIndex: Int): Date =
      handler.invokeCallable(_.getDate(parameterIndex))
    @throws[SQLException]
    override def getTime(parameterIndex: Int): Time =
      handler.invokeCallable(_.getTime(parameterIndex))
    @throws[SQLException]
    override def getTimestamp(parameterIndex: Int): Timestamp =
      handler.invokeCallable(_.getTimestamp(parameterIndex))
    @throws[SQLException]
    override def getObject(parameterIndex: Int): Object =
      handler.invokeCallable(_.getObject(parameterIndex))
    @throws[SQLException]
    override def getBigDecimal(parameterIndex: Int): BigDecimal =
      handler.invokeCallable(_.getBigDecimal(parameterIndex))
    @throws[SQLException]
    override def getObject(
        parameterIndex: Int,
        map: JMap[String, Class[?]]
    ): Object =
      handler.invokeCallable(_.getObject(parameterIndex, map))
    @throws[SQLException]
    override def getRef(parameterIndex: Int): Ref =
      handler.invokeCallable(_.getRef(parameterIndex))
    @throws[SQLException]
    override def getBlob(parameterIndex: Int): Blob =
      handler.invokeCallable(_.getBlob(parameterIndex))
    @throws[SQLException]
    override def getClob(parameterIndex: Int): Clob =
      handler.invokeCallable(_.getClob(parameterIndex))
    @throws[SQLException]
    override def getArray(parameterIndex: Int): SqlArray =
      handler.invokeCallable(_.getArray(parameterIndex))
    @throws[SQLException]
    override def getDate(parameterIndex: Int, cal: Calendar): Date =
      handler.invokeCallable(_.getDate(parameterIndex, cal))
    @throws[SQLException]
    override def getTime(parameterIndex: Int, cal: Calendar): Time =
      handler.invokeCallable(_.getTime(parameterIndex, cal))
    @throws[SQLException]
    override def getTimestamp(parameterIndex: Int, cal: Calendar): Timestamp =
      handler.invokeCallable(_.getTimestamp(parameterIndex, cal))
    @throws[SQLException]
    override def registerOutParameter(
        parameterIndex: Int,
        sqlType: Int,
        typeName: String
    ): Unit =
      handler.invokeCallable(
        _.registerOutParameter(parameterIndex, sqlType, typeName)
      )
    @throws[SQLException]
    override def registerOutParameter(
        parameterName: String,
        sqlType: Int
    ): Unit =
      handler.invokeCallable(_.registerOutParameter(parameterName, sqlType))
    @throws[SQLException]
    override def registerOutParameter(
        parameterName: String,
        sqlType: Int,
        scale: Int
    ): Unit =
      handler.invokeCallable(
        _.registerOutParameter(parameterName, sqlType, scale)
      )
    @throws[SQLException]
    override def registerOutParameter(
        parameterName: String,
        sqlType: Int,
        typeName: String
    ): Unit =
      handler.invokeCallable(
        _.registerOutParameter(parameterName, sqlType, typeName)
      )
    @throws[SQLException]
    override def getURL(parameterIndex: Int): URL =
      handler.invokeCallable(_.getURL(parameterIndex))
    @throws[SQLException]
    override def setURL(parameterName: String, `val`: URL): Unit =
      handler.invokeCallable(_.setURL(parameterName, `val`))
    @throws[SQLException]
    override def setNull(parameterName: String, sqlType: Int): Unit =
      handler.invokeCallable(_.setNull(parameterName, sqlType))
    @throws[SQLException]
    override def setBoolean(parameterName: String, x: Boolean): Unit =
      handler.invokeCallable(_.setBoolean(parameterName, x))
    @throws[SQLException]
    override def setByte(parameterName: String, x: Byte): Unit =
      handler.invokeCallable(_.setByte(parameterName, x))
    @throws[SQLException]
    override def setShort(parameterName: String, x: Short): Unit =
      handler.invokeCallable(_.setShort(parameterName, x))
    @throws[SQLException]
    override def setInt(parameterName: String, x: Int): Unit =
      handler.invokeCallable(_.setInt(parameterName, x))
    @throws[SQLException]
    override def setLong(parameterName: String, x: Long): Unit =
      handler.invokeCallable(_.setLong(parameterName, x))
    @throws[SQLException]
    override def setFloat(parameterName: String, x: Float): Unit =
      handler.invokeCallable(_.setFloat(parameterName, x))
    @throws[SQLException]
    override def setDouble(parameterName: String, x: Double): Unit =
      handler.invokeCallable(_.setDouble(parameterName, x))
    @throws[SQLException]
    override def setBigDecimal(parameterName: String, x: BigDecimal): Unit =
      handler.invokeCallable(_.setBigDecimal(parameterName, x))
    @throws[SQLException]
    override def setString(parameterName: String, x: String): Unit =
      handler.invokeCallable(_.setString(parameterName, x))
    @throws[SQLException]
    override def setBytes(parameterName: String, x: Array[Byte]): Unit =
      handler.invokeCallable(_.setBytes(parameterName, x))
    @throws[SQLException]
    override def setDate(parameterName: String, x: Date): Unit =
      handler.invokeCallable(_.setDate(parameterName, x))
    @throws[SQLException]
    override def setTime(parameterName: String, x: Time): Unit =
      handler.invokeCallable(_.setTime(parameterName, x))
    @throws[SQLException]
    override def setTimestamp(parameterName: String, x: Timestamp): Unit =
      handler.invokeCallable(_.setTimestamp(parameterName, x))
    @throws[SQLException]
    override def setAsciiStream(
        parameterName: String,
        x: InputStream,
        length: Int
    ): Unit =
      handler.invokeCallable(_.setAsciiStream(parameterName, x, length))
    @throws[SQLException]
    override def setBinaryStream(
        parameterName: String,
        x: InputStream,
        length: Int
    ): Unit =
      handler.invokeCallable(_.setBinaryStream(parameterName, x, length))
    @throws[SQLException]
    override def setObject(
        parameterName: String,
        x: Object,
        targetSqlType: Int,
        scale: Int
    ): Unit =
      handler.invokeCallable(
        _.setObject(parameterName, x, targetSqlType, scale)
      )
    @throws[SQLException]
    override def setObject(
        parameterName: String,
        x: Object,
        targetSqlType: Int
    ): Unit =
      handler.invokeCallable(_.setObject(parameterName, x, targetSqlType))
    @throws[SQLException]
    override def setObject(parameterName: String, x: Object): Unit =
      handler.invokeCallable(_.setObject(parameterName, x))
    @throws[SQLException]
    override def setCharacterStream(
        parameterName: String,
        reader: Reader,
        length: Int
    ): Unit =
      handler.invokeCallable(
        _.setCharacterStream(parameterName, reader, length)
      )
    @throws[SQLException]
    override def setDate(parameterName: String, x: Date, cal: Calendar): Unit =
      handler.invokeCallable(_.setDate(parameterName, x, cal))
    @throws[SQLException]
    override def setTime(parameterName: String, x: Time, cal: Calendar): Unit =
      handler.invokeCallable(_.setTime(parameterName, x, cal))
    @throws[SQLException]
    override def setTimestamp(
        parameterName: String,
        x: Timestamp,
        cal: Calendar
    ): Unit =
      handler.invokeCallable(_.setTimestamp(parameterName, x, cal))
    @throws[SQLException]
    override def setNull(
        parameterName: String,
        sqlType: Int,
        typeName: String
    ): Unit =
      handler.invokeCallable(_.setNull(parameterName, sqlType, typeName))
    @throws[SQLException]
    override def getString(parameterName: String): String =
      handler.invokeCallable(_.getString(parameterName))
    @throws[SQLException]
    override def getBoolean(parameterName: String): Boolean =
      handler.invokeCallable(_.getBoolean(parameterName))
    @throws[SQLException]
    override def getByte(parameterName: String): Byte =
      handler.invokeCallable(_.getByte(parameterName))
    @throws[SQLException]
    override def getShort(parameterName: String): Short =
      handler.invokeCallable(_.getShort(parameterName))
    @throws[SQLException]
    override def getInt(parameterName: String): Int =
      handler.invokeCallable(_.getInt(parameterName))
    @throws[SQLException]
    override def getLong(parameterName: String): Long =
      handler.invokeCallable(_.getLong(parameterName))
    @throws[SQLException]
    override def getFloat(parameterName: String): Float =
      handler.invokeCallable(_.getFloat(parameterName))
    @throws[SQLException]
    override def getDouble(parameterName: String): Double =
      handler.invokeCallable(_.getDouble(parameterName))
    @throws[SQLException]
    override def getBytes(parameterName: String): Array[Byte] =
      handler.invokeCallable(_.getBytes(parameterName))
    @throws[SQLException]
    override def getDate(parameterName: String): Date =
      handler.invokeCallable(_.getDate(parameterName))
    @throws[SQLException]
    override def getTime(parameterName: String): Time =
      handler.invokeCallable(_.getTime(parameterName))
    @throws[SQLException]
    override def getTimestamp(parameterName: String): Timestamp =
      handler.invokeCallable(_.getTimestamp(parameterName))
    @throws[SQLException]
    override def getObject(parameterName: String): Object =
      handler.invokeCallable(_.getObject(parameterName))
    @throws[SQLException]
    override def getBigDecimal(parameterName: String): BigDecimal =
      handler.invokeCallable(_.getBigDecimal(parameterName))
    @throws[SQLException]
    override def getObject(
        parameterName: String,
        map: JMap[String, Class[?]]
    ): Object =
      handler.invokeCallable(_.getObject(parameterName, map))
    @throws[SQLException]
    override def getRef(parameterName: String): Ref =
      handler.invokeCallable(_.getRef(parameterName))
    @throws[SQLException]
    override def getBlob(parameterName: String): Blob =
      handler.invokeCallable(_.getBlob(parameterName))
    @throws[SQLException]
    override def getClob(parameterName: String): Clob =
      handler.invokeCallable(_.getClob(parameterName))
    @throws[SQLException]
    override def getArray(parameterName: String): SqlArray =
      handler.invokeCallable(_.getArray(parameterName))
    @throws[SQLException]
    override def getDate(parameterName: String, cal: Calendar): Date =
      handler.invokeCallable(_.getDate(parameterName, cal))
    @throws[SQLException]
    override def getTime(parameterName: String, cal: Calendar): Time =
      handler.invokeCallable(_.getTime(parameterName, cal))
    @throws[SQLException]
    override def getTimestamp(parameterName: String, cal: Calendar): Timestamp =
      handler.invokeCallable(_.getTimestamp(parameterName, cal))
    @throws[SQLException]
    override def getURL(parameterName: String): URL =
      handler.invokeCallable(_.getURL(parameterName))
    @throws[SQLException]
    override def getRowId(parameterIndex: Int): RowId =
      handler.invokeCallable(_.getRowId(parameterIndex))
    @throws[SQLException]
    override def getRowId(parameterName: String): RowId =
      handler.invokeCallable(_.getRowId(parameterName))
    @throws[SQLException]
    override def setRowId(parameterName: String, x: RowId): Unit =
      handler.invokeCallable(_.setRowId(parameterName, x))
    @throws[SQLException]
    override def setNString(parameterName: String, value: String): Unit =
      handler.invokeCallable(_.setNString(parameterName, value))
    @throws[SQLException]
    override def setNCharacterStream(
        parameterName: String,
        value: Reader,
        length: Long
    ): Unit =
      handler.invokeCallable(
        _.setNCharacterStream(parameterName, value, length)
      )
    @throws[SQLException]
    override def setNClob(parameterName: String, value: NClob): Unit =
      handler.invokeCallable(_.setNClob(parameterName, value))
    @throws[SQLException]
    override def setClob(
        parameterName: String,
        reader: Reader,
        length: Long
    ): Unit =
      handler.invokeCallable(_.setClob(parameterName, reader, length))
    @throws[SQLException]
    override def setBlob(
        parameterName: String,
        inputStream: InputStream,
        length: Long
    ): Unit =
      handler.invokeCallable(_.setBlob(parameterName, inputStream, length))
    @throws[SQLException]
    override def setNClob(
        parameterName: String,
        reader: Reader,
        length: Long
    ): Unit =
      handler.invokeCallable(_.setNClob(parameterName, reader, length))
    @throws[SQLException]
    override def getNClob(parameterIndex: Int): NClob =
      handler.invokeCallable(_.getNClob(parameterIndex))
    @throws[SQLException]
    override def getNClob(parameterName: String): NClob =
      handler.invokeCallable(_.getNClob(parameterName))
    @throws[SQLException]
    override def setSQLXML(parameterName: String, xmlObject: SQLXML): Unit =
      handler.invokeCallable(_.setSQLXML(parameterName, xmlObject))
    @throws[SQLException]
    override def getSQLXML(parameterIndex: Int): SQLXML =
      handler.invokeCallable(_.getSQLXML(parameterIndex))
    @throws[SQLException]
    override def getSQLXML(parameterName: String): SQLXML =
      handler.invokeCallable(_.getSQLXML(parameterName))
    @throws[SQLException]
    override def getNString(parameterIndex: Int): String =
      handler.invokeCallable(_.getNString(parameterIndex))
    @throws[SQLException]
    override def getNString(parameterName: String): String =
      handler.invokeCallable(_.getNString(parameterName))
    @throws[SQLException]
    override def getNCharacterStream(parameterIndex: Int): Reader =
      handler.invokeCallable(_.getNCharacterStream(parameterIndex))
    @throws[SQLException]
    override def getNCharacterStream(parameterName: String): Reader =
      handler.invokeCallable(_.getNCharacterStream(parameterName))
    @throws[SQLException]
    override def getCharacterStream(parameterIndex: Int): Reader =
      handler.invokeCallable(_.getCharacterStream(parameterIndex))
    @throws[SQLException]
    override def getCharacterStream(parameterName: String): Reader =
      handler.invokeCallable(_.getCharacterStream(parameterName))
    @throws[SQLException]
    override def setBlob(parameterName: String, x: Blob): Unit =
      handler.invokeCallable(_.setBlob(parameterName, x))
    @throws[SQLException]
    override def setClob(parameterName: String, x: Clob): Unit =
      handler.invokeCallable(_.setClob(parameterName, x))
    @throws[SQLException]
    override def setAsciiStream(
        parameterName: String,
        x: InputStream,
        length: Long
    ): Unit =
      handler.invokeCallable(_.setAsciiStream(parameterName, x, length))
    @throws[SQLException]
    override def setBinaryStream(
        parameterName: String,
        x: InputStream,
        length: Long
    ): Unit =
      handler.invokeCallable(_.setBinaryStream(parameterName, x, length))
    @throws[SQLException]
    override def setCharacterStream(
        parameterName: String,
        reader: Reader,
        length: Long
    ): Unit =
      handler.invokeCallable(
        _.setCharacterStream(parameterName, reader, length)
      )
    @throws[SQLException]
    override def setAsciiStream(parameterName: String, x: InputStream): Unit =
      handler.invokeCallable(_.setAsciiStream(parameterName, x))
    @throws[SQLException]
    override def setBinaryStream(parameterName: String, x: InputStream): Unit =
      handler.invokeCallable(_.setBinaryStream(parameterName, x))
    @throws[SQLException]
    override def setCharacterStream(
        parameterName: String,
        reader: Reader
    ): Unit =
      handler.invokeCallable(_.setCharacterStream(parameterName, reader))
    @throws[SQLException]
    override def setNCharacterStream(
        parameterName: String,
        value: Reader
    ): Unit =
      handler.invokeCallable(_.setNCharacterStream(parameterName, value))
    @throws[SQLException]
    override def setClob(parameterName: String, reader: Reader): Unit =
      handler.invokeCallable(_.setClob(parameterName, reader))
    @throws[SQLException]
    override def setBlob(
        parameterName: String,
        inputStream: InputStream
    ): Unit =
      handler.invokeCallable(_.setBlob(parameterName, inputStream))
    @throws[SQLException]
    override def setNClob(parameterName: String, reader: Reader): Unit =
      handler.invokeCallable(_.setNClob(parameterName, reader))
    @throws[SQLException]
    override def getObject[T](parameterIndex: Int, `type`: Class[T]): T =
      handler.invokeCallable(_.getObject[T](parameterIndex, `type`))
    @throws[SQLException]
    override def getObject[T](parameterName: String, `type`: Class[T]): T =
      handler.invokeCallable(_.getObject[T](parameterName, `type`))

    // JDK default methods: a JVM proxy routes them through invoke() too, so they get the
    // closed check and reach the physical object's implementation via method.invoke.
    @throws[SQLException]
    override def setObject(
        parameterName: String,
        x: Object,
        targetSqlType: SQLType,
        scaleOrLength: Int
    ): Unit =
      handler.invokeCallable(
        _.setObject(parameterName, x, targetSqlType, scaleOrLength)
      )
    @throws[SQLException]
    override def setObject(
        parameterName: String,
        x: Object,
        targetSqlType: SQLType
    ): Unit =
      handler.invokeCallable(_.setObject(parameterName, x, targetSqlType))
    @throws[SQLException]
    override def registerOutParameter(
        parameterIndex: Int,
        sqlType: SQLType
    ): Unit =
      handler.invokeCallable(_.registerOutParameter(parameterIndex, sqlType))
    @throws[SQLException]
    override def registerOutParameter(
        parameterIndex: Int,
        sqlType: SQLType,
        scale: Int
    ): Unit =
      handler.invokeCallable(
        _.registerOutParameter(parameterIndex, sqlType, scale)
      )
    @throws[SQLException]
    override def registerOutParameter(
        parameterIndex: Int,
        sqlType: SQLType,
        typeName: String
    ): Unit =
      handler.invokeCallable(
        _.registerOutParameter(parameterIndex, sqlType, typeName)
      )
    @throws[SQLException]
    override def registerOutParameter(
        parameterName: String,
        sqlType: SQLType
    ): Unit =
      handler.invokeCallable(_.registerOutParameter(parameterName, sqlType))
    @throws[SQLException]
    override def registerOutParameter(
        parameterName: String,
        sqlType: SQLType,
        scale: Int
    ): Unit =
      handler.invokeCallable(
        _.registerOutParameter(parameterName, sqlType, scale)
      )
    @throws[SQLException]
    override def registerOutParameter(
        parameterName: String,
        sqlType: SQLType,
        typeName: String
    ): Unit =
      handler.invokeCallable(
        _.registerOutParameter(parameterName, sqlType, typeName)
      )
  }

  override def removeStatementEventListener(
      listener: StatementEventListener
  ): Unit = {}

  override def addStatementEventListener(
      listener: StatementEventListener
  ): Unit = {}
}

object PGPooledConnection {

  // Classes we consider fatal.
  private val fatalClasses: Array[String] = Array(
    "08", // connection error
    "53", // insufficient resources

    // nb: not just "57" as that includes query cancel which is nonfatal
    "57P01", // admin shutdown
    "57P02", // crash shutdown
    "57P03", // cannot connect now

    "58", // system error (backend)
    "60", // system error (driver)
    "99", // unexpected error
    "F0", // configuration file error (backend)
    "XX" // internal error (backend)
  )

  private def isFatalState(state: String | Null): Boolean = {
    if (state == null) {
      // no info, assume fatal
      true
    } else if (state.length() < 2) {
      // no class info, assume fatal
      true
    } else {
      fatalClasses.exists(fatalClass => state.startsWith(fatalClass)) // fatal
    }
  }

  // Scala Native: exception translation that the generated JVM proxy class
  // applies around InvocationHandler.invoke: RuntimeException, Error and the
  // exceptions the interface method declares are rethrown as is, any other
  // Throwable is wrapped in UndeclaredThrowableException.

  private def declaresSQLException[T](body: => T): T =
    try {
      body
    } catch {
      case e: RuntimeException => throw e
      case e: Error            => throw e
      case e: SQLException     => throw e
      case t: Throwable        => throw new UndeclaredThrowableException(t)
    }

  private def declaresSQLClientInfoException[T](body: => T): T =
    try {
      body
    } catch {
      case e: RuntimeException       => throw e
      case e: Error                  => throw e
      case e: SQLClientInfoException => throw e
      case t: Throwable => throw new UndeclaredThrowableException(t)
    }

  private def declaresNothing[T](body: => T): T =
    try {
      body
    } catch {
      case e: RuntimeException => throw e
      case e: Error            => throw e
      case t: Throwable        => throw new UndeclaredThrowableException(t)
    }
}
