/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.xa

import org.postgresql.{PGConnection, PGNotification}
import org.postgresql.copy.CopyManager
import org.postgresql.core.{BaseConnection, TransactionState}
import org.postgresql.ds.PGPooledConnection
import org.postgresql.fastpath.Fastpath
import org.postgresql.jdbc.{AutoSave, PreferQueryMode}
import org.postgresql.largeobject.LargeObjectManager
import org.postgresql.replication.PGReplicationConnection
import org.postgresql.util.{GT, PGobject, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.sql.{Array => SqlArray, *}
import java.util.{ArrayList, List => JList, Map => JMap, Properties}
import java.util.concurrent.Executor
import java.util.logging.{Level, Logger}

import javax.sql.XAConnection
import javax.transaction.xa.{XAException, XAResource, Xid}
import javax.transaction.xa.XAResource.*

/** The PostgreSQL implementation of [[javax.transaction.xa.XAResource]].
  *
  * <p>This implementation doesn't support transaction interleaving (see JTA
  * specification, section 3.4.4) and suspend/resume.</p>
  *
  * <p>Two-phase commit requires PostgreSQL server version 8.1 or higher.</p>
  *
  * @author
  *   Heikki Linnakangas (heikki.linnakangas@iki.fi)
  */
class PGXAConnection @throws[SQLException] (
    /** Underlying physical database connection. It's used for issuing PREPARE
      * TRANSACTION/ COMMIT PREPARED/ROLLBACK PREPARED commands.
      */
    private val conn: BaseConnection
) extends PGPooledConnection(conn, true, true)
    with XAConnection
    with XAResource {
  import PGXAConnection.*

  private var currentXid: Xid | Null = null

  private var state: State = State.IDLE
  private var preparedXid: Xid | Null = null
  private var committedOrRolledBack: Boolean = false

  /*
   * When an XA transaction is started, we put the underlying connection into non-autocommit mode.
   * The old setting is saved in localAutoCommitMode, so that we can restore it when the XA
   * transaction ends and the connection returns into local transaction mode.
   */
  private var localAutoCommitMode: Boolean = true

  private def debug(s: String): Unit = {
    if (LOGGER.isLoggable(Level.FINEST)) {
      LOGGER.log(
        Level.FINEST,
        "XAResource {0}: {1}",
        Array[AnyRef](Integer.toHexString(this.hashCode()), s)
      )
    }
  }

  // Java constructor body: super(conn, true, true); this.conn = conn; this.state = State.IDLE;
  // (both assignments are the field initializers above).

  /** XAConnection interface.
    */
  @throws[SQLException]
  override def getConnection(): Connection = {
    val conn: Connection = super.getConnection()

    // When we're outside an XA transaction, autocommit
    // is supposed to be true, per usual JDBC convention.
    // When an XA transaction is in progress, it should be
    // false.
    if (state == State.IDLE) {
      conn.setAutoCommit(true)
    }

    /*
     * Wrap the connection in a proxy to forbid application from fiddling with transaction state
     * directly during an XA transaction
     */
    val handler = new ConnectionHandler(conn)
    // Scala Native: no java.lang.reflect.Proxy. pgjdbc returns
    // (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
    //     new Class[]{Connection.class, PGConnection.class}, handler);
    // ConnectionProxy is the hand-written equivalent of that proxy class.
    new ConnectionProxy(handler)
  }

  override def getXAResource(): XAResource = this

  /*
   * A java.sql.Connection proxy class to forbid calls to transaction control methods while the
   * connection is used for an XA transaction.
   *
   * Scala Native: there is no java.lang.reflect.Proxy/InvocationHandler. The single
   * invoke(Object proxy, Method method, Object[] args) of pgjdbc is kept as `invoke`, taking the
   * method name and the arguments it inspects, with `method.invoke(con, args)` passed in as a
   * function on `con`. ConnectionProxy implements every method of Connection and PGConnection
   * by calling `invoke` with the method name a JVM proxy would pass.
   */
  private class ConnectionHandler(val con: Connection) {

    @throws[Throwable]
    def invoke[T](methodName: String, args: (AnyRef | Null)*)(
        method: Connection => T
    ): T = {
      if (state != State.IDLE) {
        if (
          "commit" == methodName
          || "rollback" == methodName
          || "setSavePoint" == methodName
          || ("setAutoCommit" == methodName && castNonNull(
            args(0).asInstanceOf[java.lang.Boolean]
          ).booleanValue())
        ) {
          throw new PSQLException(
            GT.tr(
              "Transaction control methods setAutoCommit(true), commit, rollback and setSavePoint not allowed while an XA transaction is active."
            ),
            PSQLState.OBJECT_NOT_IN_STATE
          )
        }
      }
      // Java: try { ... return method.invoke(con, args); }
      //       catch (InvocationTargetException ex) { throw ex.getTargetException(); }
      // Scala Native: the method is called directly, so the exception it throws already
      // propagates unwrapped, which is what the catch above achieves.
      method(con)
    }

    /** The "equals" path of `invoke`: if the argument to equals-method is also
      * a wrapper, present the original unwrapped connection to the underlying
      * equals method.
      */
    def invokeEquals(arg0: Any): Boolean =
      invoke("equals", arg0.asInstanceOf[AnyRef | Null]) { con =>
        /*
         * If the argument to equals-method is also a wrapper, present the original unwrapped
         * connection to the underlying equals method.
         */
        var arg: Any = arg0
        if (arg != null) {
          // Scala Native: Proxy.isProxyClass(arg.getClass()) && Proxy.getInvocationHandler(arg)
          // instanceof ConnectionHandler holds exactly for the XA ConnectionProxy below (the
          // type projection matches proxies of any PGXAConnection, like Java's instanceof).
          arg match {
            case p: PGXAConnection#ConnectionProxy =>
              // unwrap argument
              arg = p.handler.con
            case _ =>
          }
        }
        con.equals(arg)
      }

    /** `method.invoke(con, args)` for a method of the `PGConnection`
      * interface.
      */
    def invokePG[T](methodName: String)(method: PGConnection => T): T =
      invoke(methodName)(c => method(c.asInstanceOf[PGConnection]))
  }

  /** Scala Native: hand-written stand-in for the `Proxy.newProxyInstance(...,
    * new Class[]{Connection.class, PGConnection.class}, handler)` instance of
    * pgjdbc. A JVM proxy routes `toString`, `equals`, `hashCode` and every
    * interface method (including the JDK `default` methods of `Connection` and
    * the `default` `PGConnection.alterUserPassword`) through
    * `InvocationHandler.invoke`; each method below does the same. The handler
    * only throws `PSQLException` for methods declaring `SQLException`, and the
    * wrapped connection's methods throw nothing they do not declare, so the
    * proxy's `UndeclaredThrowableException` wrapping never applies here.
    */
  private final class ConnectionProxy(val handler: ConnectionHandler)
      extends Connection
      with PGConnection {

    // ---- From Object ----

    override def toString(): String =
      handler.invoke("toString")(_.toString())

    override def equals(obj: Any): Boolean = handler.invokeEquals(obj)

    override def hashCode(): Int =
      handler.invoke("hashCode")(_.hashCode())

    // ---- java.sql.Wrapper ----

    @throws[SQLException]
    override def unwrap[T](iface: Class[T]): T =
      handler.invoke("unwrap")(_.unwrap[T](iface))
    @throws[SQLException]
    override def isWrapperFor(iface: Class[?]): Boolean =
      handler.invoke("isWrapperFor")(_.isWrapperFor(iface))

    // ---- java.sql.Connection ----

    @throws[SQLException]
    override def createStatement(): Statement =
      handler.invoke("createStatement")(_.createStatement())
    @throws[SQLException]
    override def createStatement(
        resultSetType: Int,
        resultSetConcurrency: Int
    ): Statement =
      handler.invoke("createStatement")(
        _.createStatement(resultSetType, resultSetConcurrency)
      )
    @throws[SQLException]
    override def createStatement(
        resultSetType: Int,
        resultSetConcurrency: Int,
        resultSetHoldability: Int
    ): Statement =
      handler.invoke("createStatement")(
        _.createStatement(
          resultSetType,
          resultSetConcurrency,
          resultSetHoldability
        )
      )

    @throws[SQLException]
    override def prepareCall(sql: String): CallableStatement =
      handler.invoke("prepareCall")(_.prepareCall(sql))
    @throws[SQLException]
    override def prepareCall(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int
    ): CallableStatement =
      handler.invoke("prepareCall")(
        _.prepareCall(sql, resultSetType, resultSetConcurrency)
      )
    @throws[SQLException]
    override def prepareCall(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int,
        resultSetHoldability: Int
    ): CallableStatement =
      handler.invoke("prepareCall")(
        _.prepareCall(
          sql,
          resultSetType,
          resultSetConcurrency,
          resultSetHoldability
        )
      )

    @throws[SQLException]
    override def prepareStatement(sql: String): PreparedStatement =
      handler.invoke("prepareStatement")(_.prepareStatement(sql))
    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int
    ): PreparedStatement =
      handler.invoke("prepareStatement")(
        _.prepareStatement(sql, resultSetType, resultSetConcurrency)
      )
    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        resultSetType: Int,
        resultSetConcurrency: Int,
        resultSetHoldability: Int
    ): PreparedStatement =
      handler.invoke("prepareStatement")(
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
      handler.invoke("prepareStatement")(
        _.prepareStatement(sql, autoGeneratedKeys)
      )
    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        columnIndexes: Array[Int]
    ): PreparedStatement =
      handler.invoke("prepareStatement")(
        _.prepareStatement(sql, columnIndexes)
      )
    @throws[SQLException]
    override def prepareStatement(
        sql: String,
        columnNames: Array[String]
    ): PreparedStatement =
      handler.invoke("prepareStatement")(_.prepareStatement(sql, columnNames))

    @throws[SQLException]
    override def isClosed(): Boolean =
      handler.invoke("isClosed")(_.isClosed())
    @throws[SQLException]
    override def close(): Unit =
      handler.invoke("close")(_.close())
    @throws[SQLException]
    override def nativeSQL(sql: String): String =
      handler.invoke("nativeSQL")(_.nativeSQL(sql))
    @throws[SQLException]
    override def setAutoCommit(autoCommit: Boolean): Unit =
      handler.invoke("setAutoCommit", java.lang.Boolean.valueOf(autoCommit))(
        _.setAutoCommit(autoCommit)
      )
    @throws[SQLException]
    override def getAutoCommit(): Boolean =
      handler.invoke("getAutoCommit")(_.getAutoCommit())
    @throws[SQLException]
    override def commit(): Unit =
      handler.invoke("commit")(_.commit())
    @throws[SQLException]
    override def rollback(): Unit =
      handler.invoke("rollback")(_.rollback())
    @throws[SQLException]
    override def getMetaData(): DatabaseMetaData =
      handler.invoke("getMetaData")(_.getMetaData())
    @throws[SQLException]
    override def setReadOnly(readOnly: Boolean): Unit =
      handler.invoke("setReadOnly")(_.setReadOnly(readOnly))
    @throws[SQLException]
    override def isReadOnly(): Boolean =
      handler.invoke("isReadOnly")(_.isReadOnly())
    @throws[SQLException]
    override def setCatalog(catalog: String): Unit =
      handler.invoke("setCatalog")(_.setCatalog(catalog))
    @throws[SQLException]
    override def getCatalog(): String =
      handler.invoke("getCatalog")(_.getCatalog())
    @throws[SQLException]
    override def setTransactionIsolation(level: Int): Unit =
      handler.invoke("setTransactionIsolation")(
        _.setTransactionIsolation(level)
      )
    @throws[SQLException]
    override def getTransactionIsolation(): Int =
      handler.invoke("getTransactionIsolation")(_.getTransactionIsolation())
    @throws[SQLException]
    override def getWarnings(): SQLWarning =
      handler.invoke("getWarnings")(_.getWarnings())
    @throws[SQLException]
    override def clearWarnings(): Unit =
      handler.invoke("clearWarnings")(_.clearWarnings())
    @throws[SQLException]
    override def getTypeMap(): JMap[String, Class[?]] =
      handler.invoke("getTypeMap")(_.getTypeMap())
    @throws[SQLException]
    override def setTypeMap(map: JMap[String, Class[?]]): Unit =
      handler.invoke("setTypeMap")(_.setTypeMap(map))
    @throws[SQLException]
    override def setHoldability(holdability: Int): Unit =
      handler.invoke("setHoldability")(_.setHoldability(holdability))
    @throws[SQLException]
    override def getHoldability(): Int =
      handler.invoke("getHoldability")(_.getHoldability())
    // pgjdbc checks the name "setSavePoint", which no Connection method has, so
    // setSavepoint is not blocked during an XA transaction (kept as in pgjdbc).
    @throws[SQLException]
    override def setSavepoint(): Savepoint =
      handler.invoke("setSavepoint")(_.setSavepoint())
    @throws[SQLException]
    override def setSavepoint(name: String): Savepoint =
      handler.invoke("setSavepoint")(_.setSavepoint(name))
    @throws[SQLException]
    override def rollback(savepoint: Savepoint): Unit =
      handler.invoke("rollback")(_.rollback(savepoint))
    @throws[SQLException]
    override def releaseSavepoint(savepoint: Savepoint): Unit =
      handler.invoke("releaseSavepoint")(_.releaseSavepoint(savepoint))
    @throws[SQLException]
    override def createClob(): Clob =
      handler.invoke("createClob")(_.createClob())
    @throws[SQLException]
    override def createBlob(): Blob =
      handler.invoke("createBlob")(_.createBlob())
    @throws[SQLException]
    override def createNClob(): NClob =
      handler.invoke("createNClob")(_.createNClob())
    @throws[SQLException]
    override def createSQLXML(): SQLXML =
      handler.invoke("createSQLXML")(_.createSQLXML())
    @throws[SQLException]
    override def isValid(timeout: Int): Boolean =
      handler.invoke("isValid")(_.isValid(timeout))
    @throws[SQLClientInfoException]
    override def setClientInfo(name: String, value: String): Unit =
      handler.invoke("setClientInfo")(_.setClientInfo(name, value))
    @throws[SQLClientInfoException]
    override def setClientInfo(properties: Properties): Unit =
      handler.invoke("setClientInfo")(_.setClientInfo(properties))
    @throws[SQLException]
    override def getClientInfo(name: String): String =
      handler.invoke("getClientInfo")(_.getClientInfo(name))
    @throws[SQLException]
    override def getClientInfo(): Properties =
      handler.invoke("getClientInfo")(_.getClientInfo())
    @throws[SQLException]
    override def createArrayOf(
        typeName: String,
        elements: Array[Object]
    ): SqlArray =
      handler.invoke("createArrayOf")(_.createArrayOf(typeName, elements))
    @throws[SQLException]
    override def createStruct(
        typeName: String,
        attributes: Array[Object]
    ): Struct =
      handler.invoke("createStruct")(_.createStruct(typeName, attributes))
    @throws[SQLException]
    override def setSchema(schema: String): Unit =
      handler.invoke("setSchema")(_.setSchema(schema))
    @throws[SQLException]
    override def getSchema(): String =
      handler.invoke("getSchema")(_.getSchema())
    @throws[SQLException]
    override def abort(executor: Executor): Unit =
      handler.invoke("abort")(_.abort(executor))
    @throws[SQLException]
    override def setNetworkTimeout(
        executor: Executor,
        milliseconds: Int
    ): Unit =
      handler.invoke("setNetworkTimeout")(
        _.setNetworkTimeout(executor, milliseconds)
      )
    @throws[SQLException]
    override def getNetworkTimeout(): Int =
      handler.invoke("getNetworkTimeout")(_.getNetworkTimeout())

    // JDK default methods: a JVM proxy routes them through invoke() too, so
    // they reach the wrapped connection's implementation via method.invoke.
    @throws[SQLException]
    override def beginRequest(): Unit =
      handler.invoke("beginRequest")(_.beginRequest())
    @throws[SQLException]
    override def endRequest(): Unit =
      handler.invoke("endRequest")(_.endRequest())
    @throws[SQLException]
    override def setShardingKeyIfValid(
        shardingKey: ShardingKey,
        superShardingKey: ShardingKey,
        timeout: Int
    ): Boolean =
      handler.invoke("setShardingKeyIfValid")(
        _.setShardingKeyIfValid(shardingKey, superShardingKey, timeout)
      )
    @throws[SQLException]
    override def setShardingKeyIfValid(
        shardingKey: ShardingKey,
        timeout: Int
    ): Boolean =
      handler.invoke("setShardingKeyIfValid")(
        _.setShardingKeyIfValid(shardingKey, timeout)
      )
    @throws[SQLException]
    override def setShardingKey(
        shardingKey: ShardingKey,
        superShardingKey: ShardingKey
    ): Unit =
      handler.invoke("setShardingKey")(
        _.setShardingKey(shardingKey, superShardingKey)
      )
    @throws[SQLException]
    override def setShardingKey(shardingKey: ShardingKey): Unit =
      handler.invoke("setShardingKey")(_.setShardingKey(shardingKey))

    // ---- org.postgresql.PGConnection ----

    @throws[SQLException]
    override def createArrayOf(
        typeName: String,
        elements: Object | Null
    ): SqlArray =
      handler.invokePG("createArrayOf")(_.createArrayOf(typeName, elements))
    @throws[SQLException]
    override def getNotifications(): Array[PGNotification] =
      handler.invokePG("getNotifications")(_.getNotifications())
    @throws[SQLException]
    override def getNotifications(timeoutMillis: Int): Array[PGNotification] =
      handler.invokePG("getNotifications")(_.getNotifications(timeoutMillis))
    @throws[SQLException]
    override def getCopyAPI(): CopyManager =
      handler.invokePG("getCopyAPI")(_.getCopyAPI())
    @throws[SQLException]
    override def getLargeObjectAPI(): LargeObjectManager =
      handler.invokePG("getLargeObjectAPI")(_.getLargeObjectAPI())
    @throws[SQLException]
    override def getFastpathAPI(): Fastpath =
      handler.invokePG("getFastpathAPI")(_.getFastpathAPI())
    @Deprecated override def addDataType(
        `type`: String,
        className: String
    ): Unit =
      handler.invokePG("addDataType")(_.addDataType(`type`, className))
    @throws[SQLException]
    override def addDataType(
        `type`: String,
        klass: Class[? <: PGobject]
    ): Unit =
      handler.invokePG("addDataType")(_.addDataType(`type`, klass))
    override def setPrepareThreshold(threshold: Int): Unit =
      handler.invokePG("setPrepareThreshold")(_.setPrepareThreshold(threshold))
    override def getPrepareThreshold(): Int =
      handler.invokePG("getPrepareThreshold")(_.getPrepareThreshold())
    @throws[SQLException]
    override def setDefaultFetchSize(fetchSize: Int): Unit =
      handler.invokePG("setDefaultFetchSize")(_.setDefaultFetchSize(fetchSize))
    override def getDefaultFetchSize(): Int =
      handler.invokePG("getDefaultFetchSize")(_.getDefaultFetchSize())
    @throws[SQLException]
    override def setQueryTimeout(seconds: Int): Unit =
      handler.invokePG("setQueryTimeout")(_.setQueryTimeout(seconds))
    override def getQueryTimeout(): Int =
      handler.invokePG("getQueryTimeout")(_.getQueryTimeout())
    override def getBackendPID(): Int =
      handler.invokePG("getBackendPID")(_.getBackendPID())
    @throws[SQLException]
    override def cancelQuery(): Unit =
      handler.invokePG("cancelQuery")(_.cancelQuery())
    @throws[SQLException]
    override def escapeIdentifier(identifier: String): String =
      handler.invokePG("escapeIdentifier")(_.escapeIdentifier(identifier))
    @throws[SQLException]
    override def escapeLiteral(literal: String): String =
      handler.invokePG("escapeLiteral")(_.escapeLiteral(literal))
    override def getPreferQueryMode(): PreferQueryMode =
      handler.invokePG("getPreferQueryMode")(_.getPreferQueryMode())
    override def getAutosave(): AutoSave =
      handler.invokePG("getAutosave")(_.getAutosave())
    override def setAutosave(autoSave: AutoSave): Unit =
      handler.invokePG("setAutosave")(_.setAutosave(autoSave))
    override def getReplicationAPI(): PGReplicationConnection =
      handler.invokePG("getReplicationAPI")(_.getReplicationAPI())
    // default method: method.invoke(con, args) runs it on the wrapped connection
    @throws[SQLException]
    override def alterUserPassword(
        user: String,
        newPassword: Array[Char],
        encryptionType: String | Null
    ): Unit =
      handler.invokePG("alterUserPassword")(
        _.alterUserPassword(user, newPassword, encryptionType)
      )
    override def getParameterStatuses(): JMap[String, String] =
      handler.invokePG("getParameterStatuses")(_.getParameterStatuses())
    override def getParameterStatus(parameterName: String): String | Null =
      handler.invokePG("getParameterStatus")(
        _.getParameterStatus(parameterName)
      )
    override def setAdaptiveFetch(adaptiveFetch: Boolean): Unit =
      handler.invokePG("setAdaptiveFetch")(_.setAdaptiveFetch(adaptiveFetch))
    override def getAdaptiveFetch(): Boolean =
      handler.invokePG("getAdaptiveFetch")(_.getAdaptiveFetch())
  }

  /** Preconditions:
    * <ol>
    * <li>Flags must be one of TMNOFLAGS, TMRESUME or TMJOIN</li>
    * <li>xid != null</li>
    * <li>Connection must not be associated with a transaction</li>
    * <li>The TM hasn't seen the xid before</li>
    * </ol>
    *
    * <p>Implementation deficiency preconditions:</p>
    * <ol>
    * <li>TMRESUME not supported.</li>
    * <li>If flags is TMJOIN, we must be in ended state, and xid must be the
    * current transaction</li>
    * <li>Unless flags is TMJOIN, previous transaction using the connection must
    * be committed or prepared or rolled back</li>
    * </ol>
    *
    * <p>Postconditions:</p>
    * <ol>
    * <li>Connection is associated with the transaction</li>
    * </ol>
    */
  @throws[XAException]
  override def start(xid: Xid, flags: Int): Unit = {
    if (LOGGER.isLoggable(Level.FINEST)) {
      debug("starting transaction xid = " + xid)
    }

    // Check preconditions
    if (
      flags != XAResource.TMNOFLAGS && flags != XAResource.TMRESUME
      && flags != XAResource.TMJOIN
    ) {
      throw new PGXAException(
        GT.tr("Invalid flags {0}", Integer.valueOf(flags)),
        XAException.XAER_INVAL
      )
    }

    if (xid == null) {
      throw new PGXAException(
        GT.tr("xid must not be null"),
        XAException.XAER_INVAL
      )
    }

    if (state == State.ACTIVE) {
      throw new PGXAException(
        GT.tr("Connection is busy with another transaction"),
        XAException.XAER_PROTO
      )
    }

    // We can't check precondition 4 easily, so we don't. Duplicate xid will be caught in prepare
    // phase.

    // Check implementation deficiency preconditions
    if (flags == TMRESUME) {
      throw new PGXAException(
        GT.tr("suspend/resume not implemented"),
        XAException.XAER_RMERR
      )
    }

    // It's ok to join an ended transaction. WebLogic does that.
    if (flags == TMJOIN) {
      if (state != State.ENDED) {
        throw new PGXAException(
          GT.tr(
            "Invalid protocol state requested. Attempted transaction interleaving is not supported. xid={0}, currentXid={1}, state={2}, flags={3}",
            xid,
            currentXid,
            state,
            Integer.valueOf(flags)
          ),
          XAException.XAER_RMERR
        )
      }

      if (!xid.equals(currentXid)) {
        throw new PGXAException(
          GT.tr(
            "Invalid protocol state requested. Attempted transaction interleaving is not supported. xid={0}, currentXid={1}, state={2}, flags={3}",
            xid,
            currentXid,
            state,
            Integer.valueOf(flags)
          ),
          XAException.XAER_RMERR
        )
      }
    } else if (state == State.ENDED) {
      throw new PGXAException(
        GT.tr(
          "Invalid protocol state requested. Attempted transaction interleaving is not supported. xid={0}, currentXid={1}, state={2}, flags={3}",
          xid,
          currentXid,
          state,
          Integer.valueOf(flags)
        ),
        XAException.XAER_RMERR
      )
    }

    // Only need save localAutoCommitMode for NOFLAGS, TMRESUME and TMJOIN already saved old
    // localAutoCommitMode.
    if (flags == TMNOFLAGS) {
      try {
        localAutoCommitMode = conn.getAutoCommit()
        conn.setAutoCommit(false)
      } catch {
        case ex: SQLException =>
          throw new PGXAException(
            GT.tr("Error disabling autocommit"),
            ex,
            XAException.XAER_RMERR
          )
      }
    }

    // Preconditions are met, Associate connection with the transaction
    state = State.ACTIVE
    currentXid = xid
    preparedXid = null
    committedOrRolledBack = false
  }

  /** Preconditions:
    * <ol>
    * <li>Flags is one of TMSUCCESS, TMFAIL, TMSUSPEND</li>
    * <li>xid != null</li>
    * <li>Connection is associated with transaction xid</li>
    * </ol>
    *
    * <p>Implementation deficiency preconditions:</p>
    * <ol>
    * <li>Flags is not TMSUSPEND</li>
    * </ol>
    *
    * <p>Postconditions:</p>
    * <ol>
    * <li>Connection is disassociated from the transaction.</li>
    * </ol>
    */
  @throws[XAException]
  override def end(xid: Xid, flags: Int): Unit = {
    if (LOGGER.isLoggable(Level.FINEST)) {
      debug("ending transaction xid = " + xid)
    }

    // Check preconditions

    if (
      flags != XAResource.TMSUSPEND && flags != XAResource.TMFAIL
      && flags != XAResource.TMSUCCESS
    ) {
      throw new PGXAException(
        GT.tr("Invalid flags {0}", Integer.valueOf(flags)),
        XAException.XAER_INVAL
      )
    }

    if (xid == null) {
      throw new PGXAException(
        GT.tr("xid must not be null"),
        XAException.XAER_INVAL
      )
    }

    if (state != State.ACTIVE || !xid.equals(currentXid)) {
      throw new PGXAException(
        GT.tr(
          "tried to call end without corresponding start call. state={0}, start xid={1}, currentXid={2}, preparedXid={3}",
          state,
          xid,
          currentXid,
          preparedXid
        ),
        XAException.XAER_PROTO
      )
    }

    // Check implementation deficiency preconditions
    if (flags == XAResource.TMSUSPEND) {
      throw new PGXAException(
        GT.tr("suspend/resume not implemented"),
        XAException.XAER_RMERR
      )
    }

    // We ignore TMFAIL. It's just a hint to the RM. We could roll back immediately
    // if TMFAIL was given.

    // All clear. We don't have any real work to do.
    state = State.ENDED
  }

  /** Prepares transaction. Preconditions:
    * <ol>
    * <li>xid != null</li>
    * <li>xid is in ended state</li>
    * </ol>
    *
    * <p>Implementation deficiency preconditions:</p>
    * <ol>
    * <li>xid was associated with this connection</li>
    * </ol>
    *
    * <p>Postconditions:</p>
    * <ol>
    * <li>Transaction is prepared</li>
    * </ol>
    */
  @throws[XAException]
  override def prepare(xid: Xid): Int = {
    if (LOGGER.isLoggable(Level.FINEST)) {
      debug("preparing transaction xid = " + xid)
    }

    // Check preconditions
    if (currentXid == null && preparedXid != null) {
      if (LOGGER.isLoggable(Level.FINEST)) {
        debug(
          "Prepare xid " + xid + " but current connection is not attached to a transaction"
            + " while it was prepared in past with prepared xid " + preparedXid
        )
      }
      throw new PGXAException(
        GT.tr(
          "Preparing already prepared transaction, the prepared xid {0}, prepare xid={1}",
          preparedXid,
          xid
        ),
        XAException.XAER_PROTO
      )
    } else if (currentXid == null) {
      throw new PGXAException(
        GT.tr(
          "Current connection does not have an associated xid. prepare xid={0}",
          xid
        ),
        XAException.XAER_NOTA
      )
    }
    if (!castNonNull(currentXid).equals(xid)) {
      if (LOGGER.isLoggable(Level.FINEST)) {
        debug(
          "Error to prepare xid " + xid + ", the current connection already bound with xid " + currentXid
        )
      }
      throw new PGXAException(
        GT.tr(
          "Not implemented: Prepare must be issued using the same connection that started the transaction. currentXid={0}, prepare xid={1}",
          currentXid,
          xid
        ),
        XAException.XAER_RMERR
      )
    }
    if (state != State.ENDED) {
      throw new PGXAException(
        GT.tr("Prepare called before end. prepare xid={0}, state={1}", xid),
        XAException.XAER_INVAL
      )
    }

    state = State.IDLE
    preparedXid = currentXid
    currentXid = null

    try {
      val s = RecoveredXid.xidToString(xid)

      // Java: try (Statement stmt = conn.createStatement()) { ... }
      val stmt = conn.createStatement()
      var primary: Throwable | Null = null
      try {
        stmt.executeUpdate("PREPARE TRANSACTION '" + s + "'")
      } catch {
        case t: Throwable =>
          primary = t
          throw t
      } finally {
        if (primary != null) {
          try {
            stmt.close()
          } catch {
            case suppressed: Throwable =>
              castNonNull(primary).addSuppressed(suppressed)
          }
        } else {
          stmt.close()
        }
      }
      conn.setAutoCommit(localAutoCommitMode)
      if (conn.isReadOnly()) {
        XA_RDONLY
      } else {
        XA_OK
      }
    } catch {
      case ex: SQLException =>
        throw new PGXAException(
          GT.tr("Error preparing transaction. prepare xid={0}", xid),
          ex,
          mapSQLStateToXAErrorCode(ex)
        )
    }
  }

  /** Recovers transaction. Preconditions:
    * <ol>
    * <li>flag must be one of TMSTARTRSCAN, TMENDRSCAN, TMNOFLAGS or
    * TMSTARTTRSCAN | TMENDRSCAN</li>
    * <li>If flag isn't TMSTARTRSCAN or TMSTARTRSCAN | TMENDRSCAN, a recovery
    * scan must be in progress</li>
    * </ol>
    *
    * <p>Postconditions:</p>
    * <ol>
    * <li>list of prepared xids is returned</li>
    * </ol>
    */
  @throws[XAException]
  override def recover(flag: Int): Array[Xid] = {
    // Check preconditions
    if (
      flag != TMSTARTRSCAN && flag != TMENDRSCAN && flag != TMNOFLAGS
      && flag != (TMSTARTRSCAN | TMENDRSCAN)
    ) {
      throw new PGXAException(
        GT.tr("Invalid flags {0}", Integer.valueOf(flag)),
        XAException.XAER_INVAL
      )
    }

    // We don't check for precondition 2, because we would have to add some additional state in
    // this object to keep track of recovery scans.

    // All clear. We return all the xids in the first TMSTARTRSCAN call, and always return
    // an empty array otherwise.
    if ((flag & TMSTARTRSCAN) == 0) {
      new Array[Xid](0)
    } else {
      try {
        val stmt = conn.createStatement()
        try {
          // If this connection is simultaneously used for a transaction,
          // this query gets executed inside that transaction. It's OK,
          // except if the transaction is in abort-only state and the
          // backed refuses to process new queries. Hopefully not a problem
          // in practise.
          // PostgreSQL requires the user to own the transaction in order to successfully execute
          // commit prepared or rollback prepared
          // See https://github.com/postgres/postgres/blob/15afb7d61c142a9254a6612c6774aff4f358fb69/src/backend/access/transam/twophase.c#L583C32-L599
          val rs = stmt.executeQuery(
            "SELECT gid FROM pg_prepared_xacts where database = current_database() and pg_has_role(current_user, owner, 'member')"
          )
          val l: JList[Xid] = new ArrayList[Xid]()
          while (rs.next()) {
            val recoveredXid = RecoveredXid.stringToXid(castNonNull(rs.getString(1)))
            if (recoveredXid != null) {
              l.add(recoveredXid)
            }
          }
          rs.close()

          l.toArray(new Array[Xid](0))
        } finally {
          stmt.close()
        }
      } catch {
        case ex: SQLException =>
          throw new PGXAException(
            GT.tr("Error during recover"),
            ex,
            XAException.XAER_RMERR
          )
      }
    }
  }

  /** Preconditions:
    * <ol>
    * <li>xid is known to the RM or it's in prepared state</li>
    * </ol>
    *
    * <p>Implementation deficiency preconditions:</p>
    * <ol>
    * <li>xid must be associated with this connection if it's not in prepared
    * state.</li>
    * </ol>
    *
    * <p>Postconditions:</p>
    * <ol>
    * <li>Transaction is rolled back and disassociated from connection</li>
    * </ol>
    */
  @throws[XAException]
  override def rollback(xid: Xid): Unit = {
    if (LOGGER.isLoggable(Level.FINEST)) {
      debug("rolling back xid = " + xid)
    }

    // We don't explicitly check precondition 1.

    try {
      if (currentXid != null && castNonNull(currentXid).equals(xid)) {
        state = State.IDLE
        currentXid = null
        conn.rollback()
        conn.setAutoCommit(localAutoCommitMode)
      } else {
        val s = RecoveredXid.xidToString(xid)

        conn.setAutoCommit(true)
        val stmt = conn.createStatement()
        try {
          stmt.executeUpdate("ROLLBACK PREPARED '" + s + "'")
        } finally {
          stmt.close()
        }
      }
      committedOrRolledBack = true
    } catch {
      case ex: SQLException =>
        var errorCode = XAException.XAER_RMERR
        if (PSQLState.UNDEFINED_OBJECT.getState().equals(ex.getSQLState())) {
          if (committedOrRolledBack || !xid.equals(preparedXid)) {
            if (LOGGER.isLoggable(Level.FINEST)) {
              debug(
                "rolling back xid " + xid + " while the connection prepared xid is " + preparedXid
                  + (if (committedOrRolledBack)
                       ", but the connection was already committed/rolled-back"
                     else "")
              )
            }
            errorCode = XAException.XAER_NOTA
          }
        }
        if (PSQLState.isConnectionError(ex.getSQLState())) {
          if (LOGGER.isLoggable(Level.FINEST)) {
            debug(
              "rollback connection failure (sql error code " + ex.getSQLState() + "), reconnection could be expected"
            )
          }
          errorCode = XAException.XAER_RMFAIL
        }
        throw new PGXAException(
          GT.tr(
            "Error rolling back prepared transaction. rollback xid={0}, preparedXid={1}, currentXid={2}",
            xid,
            preparedXid,
            currentXid
          ),
          ex,
          errorCode
        )
    }
  }

  @throws[XAException]
  override def commit(xid: Xid, onePhase: Boolean): Unit = {
    if (LOGGER.isLoggable(Level.FINEST)) {
      debug(
        "committing xid = " + xid + (if (onePhase) " (one phase) "
                                     else " (two phase)")
      )
    }

    if (xid == null) {
      throw new PGXAException(
        GT.tr("xid must not be null"),
        XAException.XAER_INVAL
      )
    }

    if (onePhase) {
      commitOnePhase(xid)
    } else {
      commitPrepared(xid)
    }
  }

  /** Preconditions:
    * <ol>
    * <li>xid must in ended state.</li>
    * </ol>
    *
    * <p>Implementation deficiency preconditions:</p>
    * <ol>
    * <li>this connection must have been used to run the transaction</li>
    * </ol>
    *
    * <p>Postconditions:</p>
    * <ol>
    * <li>Transaction is committed</li>
    * </ol>
    */
  @throws[XAException]
  private def commitOnePhase(xid: Xid): Unit = {
    try {
      // Check preconditions
      if (xid.equals(preparedXid)) { // TODO: check if the condition should be negated
        throw new PGXAException(
          GT.tr(
            "One-phase commit called for xid {0} but connection was prepared with xid {1}",
            xid,
            preparedXid
          ),
          XAException.XAER_PROTO
        )
      }
      if (currentXid == null && !committedOrRolledBack) {
        // In fact, we don't know if xid is bogus, or if it just wasn't associated with this connection.
        // Assume it's our fault.
        // TODO: pick proper error message. Current one does not clarify what went wrong
        throw new PGXAException(
          GT.tr(
            "Not implemented: one-phase commit must be issued using the same connection that was used to start it",
            xid
          ),
          XAException.XAER_RMERR
        )
      }
      if (!xid.equals(currentXid) || committedOrRolledBack) {
        throw new PGXAException(
          GT.tr(
            "One-phase commit with unknown xid. commit xid={0}, currentXid={1}",
            xid,
            currentXid
          ),
          XAException.XAER_NOTA
        )
      }
      if (state != State.ENDED) {
        throw new PGXAException(
          GT.tr(
            "commit called before end. commit xid={0}, state={1}",
            xid,
            state
          ),
          XAException.XAER_PROTO
        )
      }

      // Preconditions are met. Commit
      state = State.IDLE
      currentXid = null
      committedOrRolledBack = true

      conn.commit()
      conn.setAutoCommit(localAutoCommitMode)
    } catch {
      case ex: SQLException =>
        throw new PGXAException(
          GT.tr("Error during one-phase commit. commit xid={0}", xid),
          ex,
          mapSQLStateToXAErrorCode(ex)
        )
    }
  }

  /** Commits prepared transaction. Preconditions:
    * <ol>
    * <li>xid must be in prepared state in the server</li>
    * </ol>
    *
    * <p>Implementation deficiency preconditions:</p>
    * <ol>
    * <li>Connection must be in idle state</li>
    * </ol>
    *
    * <p>Postconditions:</p>
    * <ol>
    * <li>Transaction is committed</li>
    * </ol>
    */
  @throws[XAException]
  private def commitPrepared(xid: Xid): Unit = {
    try {
      // Check preconditions. The connection mustn't be used for another
      // other XA or local transaction, or the COMMIT PREPARED command
      // would mess it up.
      if (
        state != State.IDLE
        || conn.getTransactionState() != TransactionState.IDLE
      ) {
        throw new PGXAException(
          GT.tr(
            "Not implemented: 2nd phase commit must be issued using an idle connection. commit xid={0}, currentXid={1}, state={2}, transactionState={3}",
            xid,
            currentXid,
            state,
            conn.getTransactionState()
          ),
          XAException.XAER_RMERR
        )
      }

      val s = RecoveredXid.xidToString(xid)

      localAutoCommitMode = conn.getAutoCommit()
      conn.setAutoCommit(true)
      val stmt = conn.createStatement()
      try {
        stmt.executeUpdate("COMMIT PREPARED '" + s + "'")
      } finally {
        stmt.close()
        conn.setAutoCommit(localAutoCommitMode)
      }
      committedOrRolledBack = true
    } catch {
      case ex: SQLException =>
        var errorCode = XAException.XAER_RMERR
        if (PSQLState.UNDEFINED_OBJECT.getState().equals(ex.getSQLState())) {
          if (committedOrRolledBack || !xid.equals(preparedXid)) {
            if (LOGGER.isLoggable(Level.FINEST)) {
              debug(
                "committing xid " + xid + " while the connection prepared xid is " + preparedXid
                  + (if (committedOrRolledBack)
                       ", but the connection was already committed/rolled-back"
                     else "")
              )
            }
            errorCode = XAException.XAER_NOTA
          }
        }
        if (PSQLState.isConnectionError(ex.getSQLState())) {
          if (LOGGER.isLoggable(Level.FINEST)) {
            debug(
              "commit connection failure (sql error code " + ex.getSQLState() + "), reconnection could be expected"
            )
          }
          errorCode = XAException.XAER_RMFAIL
        }
        throw new PGXAException(
          GT.tr(
            "Error committing prepared transaction. commit xid={0}, preparedXid={1}, currentXid={2}",
            xid,
            preparedXid,
            currentXid
          ),
          ex,
          errorCode
        )
    }
  }

  @throws[XAException]
  override def isSameRM(xares: XAResource): Boolean = {
    // This trivial implementation makes sure that the
    // application server doesn't try to use another connection
    // for prepare, commit and rollback commands.
    xares eq this
  }

  /** Does nothing, since we don't do heuristics.
    */
  @throws[XAException]
  override def forget(xid: Xid): Unit = {
    throw new PGXAException(
      GT.tr("Heuristic commit/rollback not supported. forget xid={0}", xid),
      XAException.XAER_NOTA
    )
  }

  /** We don't do transaction timeouts. Just returns 0.
    */
  override def getTransactionTimeout(): Int = 0

  /** We don't do transaction timeouts. Returns false.
    */
  override def setTransactionTimeout(seconds: Int): Boolean = false
}

object PGXAConnection {

  private val LOGGER: Logger = Logger.getLogger(classOf[PGXAConnection].getName())

  private def mapSQLStateToXAErrorCode(sqlException: SQLException): Int = {
    if (isPostgreSQLIntegrityConstraintViolation(sqlException)) {
      XAException.XA_RBINTEGRITY
    } else {
      XAException.XAER_RMFAIL
    }
  }

  private def isPostgreSQLIntegrityConstraintViolation(
      sqlException: SQLException
  ): Boolean = {
    if (!sqlException.isInstanceOf[PSQLException]) {
      false
    } else {
      val sqlState = sqlException.getSQLState()
      sqlState != null
      && sqlState.length() == 5
      && sqlState.startsWith("23") // Class 23 - Integrity Constraint Violation
    }
  }

  private enum State extends java.lang.Enum[State] {

    /** `PGXAConnection` not associated with a XA-transaction. You can still
      * call [[PGXAConnection.getConnection]] and use the connection outside
      * XA. `currentXid` is `null`. autoCommit is `true` on a connection by
      * getConnection, per normal JDBC rules, though the caller can change it
      * to `false` and manage transactions itself using Connection.commit and
      * rollback.
      */
    case IDLE

    /** [[PGXAConnection.start]] has been called, and we're associated with an
      * XA transaction. `currentXid` is valid. autoCommit is false on a
      * connection returned by getConnection, and should not be messed with by
      * the caller or the XA transaction will be broken.
      */
    case ACTIVE

    /** [[PGXAConnection.end]] has been called, but the transaction has not
      * yet been prepared. `currentXid` is still valid. You shouldn't use the
      * connection for anything else than issuing a
      * [[javax.transaction.xa.XAResource.commit]] or rollback.
      */
    case ENDED
  }
}
