/*
 * Copyright (c) 2004, PostgreSQL Global Development Group.
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ds

import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.sql.{
  Array => SqlArray,
  Blob,
  CallableStatement,
  Clob,
  Connection,
  DatabaseMetaData,
  NClob,
  PreparedStatement,
  SQLException,
  SQLWarning,
  SQLXML,
  Savepoint,
  Statement,
  Struct
}
import java.util.{ArrayList, Map => JMap, Properties}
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
  * @see
  *   org.postgresql.ds.PGConnectionPoolDataSource
  */
class PGPooledConnection(
    private var con: Connection | Null,
    autoCommit: Boolean,
    protected val isXA: Boolean
) extends PooledConnection {

  def this(con: Connection, autoCommit: Boolean) = this(con, autoCommit, false)

  private val listeners: ArrayList[ConnectionEventListener] =
    new ArrayList[ConnectionEventListener]()
  private var last: PGPooledConnection.ConnectionHandler | Null = null

  override def addConnectionEventListener(
      listener: ConnectionEventListener
  ): Unit = {
    listeners.add(listener)
    ()
  }

  override def removeConnectionEventListener(
      listener: ConnectionEventListener
  ): Unit = {
    listeners.remove(listener)
    ()
  }

  /** Closes the physical database connection represented by this
    * PooledConnection. If any client has a connection based on this
    * PooledConnection, it is forcibly closed as well.
    */
  @throws[SQLException]
  override def close(): Unit = {
    val c = this.con
    val lastHandler = this.last
    if (lastHandler != null) {
      lastHandler.closeHandler()
      if (c != null && !c.isClosed()) {
        if (!c.getAutoCommit()) {
          try c.rollback()
          catch {
            case _: SQLException => /* TODO: should we rethrow it? */
          }
        }
      }
    }
    if (c == null) {
      return
    }
    try c.close()
    finally {
      this.con = null
    }
  }

  /** Gets a handle for a client to use. This is a wrapper around the physical
    * connection, so the client can call close and it will just return the
    * connection to the pool without really closing the physical connection.
    *
    * <p>Only one client may have an active handle to the connection at a time.
    */
  @throws[SQLException]
  override def getConnection(): Connection = {
    val c = this.con
    if (c == null) {
      // Before throwing the exception, notify the registered listeners about the error
      val sqlException = new PSQLException(
        GT.tr("This PooledConnection has already been closed."),
        PSQLState.CONNECTION_DOES_NOT_EXIST
      )
      fireConnectionFatalError(sqlException)
      throw sqlException
    }
    try {
      // Only one connection can be open at a time from this PooledConnection.
      val lastHandler = this.last
      if (lastHandler != null) {
        lastHandler.closeHandler()
        if (!c.getAutoCommit()) {
          try c.rollback()
          catch {
            case _: SQLException => /* TODO: should we rethrow it? */
          }
        }
        // c.clearWarnings() — not on the minimal Connection trait
      }
      /*
       * In XA-mode, autocommit is handled in PGXAConnection, because it depends
       * on whether an XA-transaction is open or not
       */
      if (!isXA) {
        c.setAutoCommit(autoCommit)
      }
    } catch {
      case sqlException: SQLException =>
        fireConnectionFatalError(sqlException)
        throw sqlException
    }
    val handler = new PGPooledConnection.ConnectionHandler(this, c)
    this.last = handler
    handler
  }

  /** Used to fire a connection closed event to all listeners.
    */
  private[ds] def fireConnectionClosed(): Unit = {
    var evt: ConnectionEvent | Null = null
    // Copy the listener list so the listener can remove itself during this method call
    val local = listeners.toArray(new Array[ConnectionEventListener](0))
    var i = 0
    while (i < local.length) {
      if (evt == null) {
        evt = createConnectionEvent(null)
      }
      local(i).connectionClosed(evt.nn)
      i += 1
    }
  }

  /** Used to fire a connection error event to all listeners.
    */
  private[ds] def fireConnectionFatalError(e: SQLException): Unit = {
    var evt: ConnectionEvent | Null = null
    val local = listeners.toArray(new Array[ConnectionEventListener](0))
    var i = 0
    while (i < local.length) {
      if (evt == null) {
        evt = createConnectionEvent(e)
      }
      local(i).connectionErrorOccurred(evt.nn)
      i += 1
    }
  }

  protected def createConnectionEvent(e: SQLException | Null): ConnectionEvent =
    if (e == null) new ConnectionEvent(this)
    else new ConnectionEvent(this, e.nn)

  private[ds] def clearLast(): Unit = {
    this.last = null
  }

  /** Fires a connection error event, but only if we think the exception is
    * fatal.
    */
  private[ds] def fireConnectionError(e: SQLException): Unit = {
    if (PGPooledConnection.isFatalState(e.getSQLState())) {
      fireConnectionFatalError(e)
    }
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
      return true
    }
    val s = state.nn
    if (s.length < 2) {
      return true
    }
    var i = 0
    while (i < fatalClasses.length) {
      if (s.startsWith(fatalClasses(i))) return true
      i += 1
    }
    false
  }

  /** Hand-written Connection wrapper replacing the JVM dynamic-proxy based
    * ConnectionHandler. Intercepts close() to return the connection to the pool
    * instead of closing the physical connection, and fires fatal-error events
    * when SQL exceptions occur.
    */
  private[ds] class ConnectionHandler(
      owner: PGPooledConnection,
      initialCon: Connection
  ) extends Connection {

    private var con: Connection | Null = initialCon
    private var automatic: Boolean = false

    private[ds] def closeHandler(): Unit = {
      if (con != null) {
        automatic = true
      }
      con = null
      // No close event fired here: see JDBC 2.0 Optional Package spec section 6.3
    }

    private def checkOpen(): Connection = {
      val c = con
      if (c == null || c.isClosed()) {
        throw new PSQLException(
          if (automatic)
            GT.tr(
              "Connection has been closed automatically because a new connection was opened for the same PooledConnection or the PooledConnection has been closed."
            )
          else GT.tr("Connection has been closed."),
          PSQLState.CONNECTION_DOES_NOT_EXIST
        )
      }
      c
    }

    private def guard[T](body: Connection => T): T = {
      val c = checkOpen()
      try body(c)
      catch {
        case e: SQLException =>
          owner.fireConnectionError(e)
          throw e
      }
    }

    @throws[SQLException]
    override def close(): Unit = {
      // already closed - double close is not an error
      val c = this.con
      if (c == null) return
      var ex: SQLException | Null = null
      if (!c.isClosed()) {
        if (!owner.isXA && !c.getAutoCommit()) {
          try c.rollback()
          catch { case e: SQLException => ex = e }
        }
      }
      this.con = null
      owner.clearLast()
      owner.fireConnectionClosed()
      if (ex != null) {
        throw ex.nn
      }
    }

    @throws[SQLException]
    override def isClosed(): Boolean = {
      val c = con
      c == null || c.isClosed()
    }

    @throws[SQLException]
    override def createStatement(): Statement = guard(_.createStatement())

    @throws[SQLException]
    override def prepareStatement(sql: String): PreparedStatement =
      guard(_.prepareStatement(sql))

    @throws[SQLException]
    override def setAutoCommit(autoCommit: Boolean): Unit =
      guard(_.setAutoCommit(autoCommit))

    @throws[SQLException]
    override def getAutoCommit(): Boolean = guard(_.getAutoCommit())

    @throws[SQLException]
    override def commit(): Unit = guard(_.commit())

    @throws[SQLException]
    override def rollback(): Unit = guard(_.rollback())

    @throws[SQLException]
    override def setSavepoint(): Savepoint = guard(_.setSavepoint())

    @throws[SQLException]
    override def setSavepoint(name: String): Savepoint = guard(
      _.setSavepoint(name)
    )

    @throws[SQLException]
    override def releaseSavepoint(savepoint: Savepoint): Unit =
      guard(_.releaseSavepoint(savepoint))

    @throws[SQLException]
    override def getTransactionIsolation(): Int = guard(
      _.getTransactionIsolation()
    )

    @throws[SQLException]
    override def setTransactionIsolation(level: Int): Unit =
      guard(_.setTransactionIsolation(level))

    // ---- Remaining java.sql.Connection methods (delegate via guard) ----

    @throws[SQLException]
    override def clearWarnings(): Unit = guard(_.clearWarnings())

    @throws[SQLException]
    override def getWarnings(): SQLWarning = guard(_.getWarnings())

    @throws[SQLException]
    override def createStatement(
        resultSetType: Int,
        resultSetConcurrency: Int
    ): Statement =
      guard(_.createStatement(resultSetType, resultSetConcurrency))

    @throws[SQLException]
    override def createStatement(
        resultSetType: Int,
        resultSetConcurrency: Int,
        resultSetHoldability: Int
    ): Statement =
      guard(
        _.createStatement(
          resultSetType,
          resultSetConcurrency,
          resultSetHoldability
        )
      )

    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int
    ): PreparedStatement =
      guard(_.prepareStatement(sql, resultSetType, resultSetConcurrency))

    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int,
        resultSetHoldability: Int
    ): PreparedStatement =
      guard(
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
      guard(_.prepareStatement(sql, autoGeneratedKeys))

    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        columnIndexes: Array[Int]
    ): PreparedStatement =
      guard(_.prepareStatement(sql, columnIndexes))

    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        columnNames: Array[String]
    ): PreparedStatement =
      guard(_.prepareStatement(sql, columnNames))

    @throws[SQLException]
    override def prepareCall(sql: String): CallableStatement =
      guard(_.prepareCall(sql))

    @throws[SQLException]
    override def prepareCall(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int
    ): CallableStatement =
      guard(_.prepareCall(sql, resultSetType, resultSetConcurrency))

    @throws[SQLException]
    override def prepareCall(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int,
        resultSetHoldability: Int
    ): CallableStatement =
      guard(
        _.prepareCall(
          sql,
          resultSetType,
          resultSetConcurrency,
          resultSetHoldability
        )
      )

    @throws[SQLException]
    override def nativeSQL(sql: String): String = guard(_.nativeSQL(sql))

    @throws[SQLException]
    override def getMetaData(): DatabaseMetaData = guard(_.getMetaData())

    @throws[SQLException]
    override def setReadOnly(readOnly: Boolean): Unit = guard(
      _.setReadOnly(readOnly)
    )

    @throws[SQLException]
    override def isReadOnly(): Boolean = guard(_.isReadOnly())

    @throws[SQLException]
    override def setCatalog(catalog: String): Unit = guard(
      _.setCatalog(catalog)
    )

    @throws[SQLException]
    override def getCatalog(): String = guard(_.getCatalog())

    @throws[SQLException]
    override def setSchema(schema: String): Unit = guard(_.setSchema(schema))

    @throws[SQLException]
    override def getSchema(): String = guard(_.getSchema())

    @throws[SQLException]
    override def rollback(savepoint: Savepoint): Unit = guard(
      _.rollback(savepoint)
    )

    @throws[SQLException]
    override def getTypeMap(): JMap[String, Class[?]] = guard(_.getTypeMap())

    @throws[SQLException]
    override def setTypeMap(map: JMap[String, Class[?]]): Unit = guard(
      _.setTypeMap(map)
    )

    @throws[SQLException]
    override def setHoldability(holdability: Int): Unit = guard(
      _.setHoldability(holdability)
    )

    @throws[SQLException]
    override def getHoldability(): Int = guard(_.getHoldability())

    @throws[SQLException]
    override def createClob(): Clob = guard(_.createClob())

    @throws[SQLException]
    override def createBlob(): Blob = guard(_.createBlob())

    @throws[SQLException]
    override def createNClob(): NClob = guard(_.createNClob())

    @throws[SQLException]
    override def createSQLXML(): SQLXML = guard(_.createSQLXML())

    @throws[SQLException]
    override def isValid(timeout: Int): Boolean = {
      val c = con
      if (c == null) false
      else {
        try c.isValid(timeout)
        catch {
          case e: SQLException =>
            owner.fireConnectionError(e)
            throw e
        }
      }
    }

    @throws[java.sql.SQLClientInfoException]
    override def setClientInfo(name: String, value: String): Unit = {
      val c = con
      if (c != null) c.setClientInfo(name, value)
    }

    @throws[java.sql.SQLClientInfoException]
    override def setClientInfo(properties: Properties): Unit = {
      val c = con
      if (c != null) c.setClientInfo(properties)
    }

    @throws[SQLException]
    override def getClientInfo(name: String): String = guard(
      _.getClientInfo(name)
    )

    @throws[SQLException]
    override def getClientInfo(): Properties = guard(_.getClientInfo())

    @throws[SQLException]
    override def createArrayOf(
        typeName: String,
        elements: Array[Object]
    ): SqlArray =
      guard(_.createArrayOf(typeName, elements))

    @throws[SQLException]
    override def createStruct(
        typeName: String,
        attributes: Array[Object]
    ): Struct =
      guard(_.createStruct(typeName, attributes))

    @throws[SQLException]
    override def abort(executor: Executor): Unit = guard(_.abort(executor))

    @throws[SQLException]
    override def setNetworkTimeout(
        executor: Executor,
        milliseconds: Int
    ): Unit =
      guard(_.setNetworkTimeout(executor, milliseconds))

    @throws[SQLException]
    override def getNetworkTimeout(): Int = guard(_.getNetworkTimeout())

    // ---- java.sql.Wrapper ----

    @throws[SQLException]
    override def unwrap[T](iface: Class[T]): T = {
      if (iface.isAssignableFrom(getClass())) {
        iface.cast(this)
      } else {
        guard(_.unwrap(iface))
      }
    }

    @throws[SQLException]
    override def isWrapperFor(iface: Class[?]): Boolean = {
      if (iface.isAssignableFrom(getClass())) true
      else {
        val c = con
        c != null && c.isWrapperFor(iface)
      }
    }

    override def toString(): String =
      "Pooled connection wrapping physical connection " + con
  }
}
