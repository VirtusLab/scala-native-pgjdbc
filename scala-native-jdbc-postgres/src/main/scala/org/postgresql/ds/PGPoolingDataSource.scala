/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ds

import org.postgresql.ds.common.BaseDataSource
import org.postgresql.jdbc.ResourceLock
import org.postgresql.util.{DriverInfo, GT, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.sql.{Connection, SQLException}
import java.util.{ArrayDeque, Deque}
import java.util.concurrent.{ConcurrentHashMap, ConcurrentMap, TimeUnit}
import java.util.concurrent.locks.Condition
import javax.naming.{NamingException, Reference, StringRefAddr}
import javax.sql.{
  ConnectionEvent,
  ConnectionEventListener,
  DataSource,
  PooledConnection
}

/** DataSource which uses connection pooling. <span style="color: red;">Don't
  * use this if your server/middleware vendor provides a connection pooling
  * implementation which interfaces with the PostgreSQL ConnectionPoolDataSource
  * implementation!</span> This class is provided as a convenience, but the JDBC
  * Driver is really not supposed to handle the connection pooling algorithm.
  * Instead, the server or middleware product is supposed to handle the
  * mechanics of connection pooling, and use the PostgreSQL implementation of
  * ConnectionPoolDataSource to provide the connections to pool.
  *
  * <p> If you're sure you want to use this, then you must set the properties
  * dataSourceName, databaseName, user, and password (if required for the user).
  * The settings for serverName, portNumber, initialConnections, and
  * maxConnections are optional. Note that <i>only connections for the default
  * user will be pooled!</i> Connections for other users will be normal
  * non-pooled connections, and will not count against the maximum pool size
  * limit. </p>
  *
  * <p> If you put this DataSource in JNDI, and access it from different JVMs
  * (or otherwise load this class from different ClassLoaders), you'll end up
  * with one pool per ClassLoader or VM. This is another area where a
  * server-specific implementation may provide advanced features, such as using
  * a single pool across all VMs in a cluster. </p>
  *
  * <p> This implementation supports JDK 1.5 and higher. </p>
  *
  * @author
  *   Aaron Mulder (ammulder@chariotsolutions.com)
  *
  * @deprecated
  *   Since 42.0.0, instead of this class you should use a fully featured
  *   connection pool like HikariCP, vibur-dbcp, commons-dbcp, c3p0, etc.
  */
@deprecated(
  "Use a fully featured connection pool like HikariCP, vibur-dbcp, commons-dbcp, c3p0, etc.",
  "42.0.0"
)
class PGPoolingDataSource extends BaseDataSource with DataSource {

  // Additional Data Source properties
  protected var dataSourceName: String | Null =
    null // Must be protected for subclasses to sync updates to it
  private var initialConnections: Int = 0
  private var maxConnections: Int = 0
  // State variables
  private var initialized: Boolean = false
  private val available: Deque[PooledConnection] =
    new ArrayDeque[PooledConnection]()
  private val used: Deque[PooledConnection] = new ArrayDeque[PooledConnection]()
  private var isClosed: Boolean = false
  private val lock: ResourceLock = new ResourceLock()
  private val lockCondition: Condition = lock.newCondition()
  private var source: PGConnectionPoolDataSource | Null = null

  /** Gets a description of this DataSource.
    */
  override def getDescription(): String =
    "Pooling DataSource '" + dataSourceName + " from " + DriverInfo.DRIVER_FULL_NAME

  /** Ensures the DataSource properties are not changed after the DataSource has
    * been used.
    *
    * @throws IllegalStateException
    *   The Server Name cannot be changed after the DataSource has been used.
    */
  override def setServerName(serverName: String): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    super.setServerName(serverName)
  }

  /** Ensures the DataSource properties are not changed after the DataSource has
    * been used.
    *
    * @throws IllegalStateException
    *   The Database Name cannot be changed after the DataSource has been used.
    */
  override def setDatabaseName(databaseName: String | Null): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    super.setDatabaseName(databaseName)
  }

  /** Ensures the DataSource properties are not changed after the DataSource has
    * been used.
    *
    * @throws IllegalStateException
    *   The User cannot be changed after the DataSource has been used.
    */
  override def setUser(user: String | Null): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    super.setUser(user)
  }

  /** Ensures the DataSource properties are not changed after the DataSource has
    * been used.
    *
    * @throws IllegalStateException
    *   The Password cannot be changed after the DataSource has been used.
    */
  override def setPassword(password: String | Null): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    super.setPassword(password)
  }

  /** Ensures the DataSource properties are not changed after the DataSource has
    * been used.
    *
    * @throws IllegalStateException
    *   The Port Number cannot be changed after the DataSource has been used.
    */
  override def setPortNumber(portNumber: Int): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    super.setPortNumber(portNumber)
  }

  /** Gets the number of connections that will be created when this DataSource
    * is initialized. If you do not call initialize explicitly, it will be
    * initialized the first time a connection is drawn from it.
    *
    * @return
    *   number of connections that will be created when this DataSource is
    *   initialized
    */
  def getInitialConnections(): Int = initialConnections

  /** Sets the number of connections that will be created when this DataSource
    * is initialized. If you do not call initialize explicitly, it will be
    * initialized the first time a connection is drawn from it.
    *
    * @param initialConnections
    *   number of initial connections
    * @throws IllegalStateException
    *   The Initial Connections cannot be changed after the DataSource has been
    *   used.
    */
  def setInitialConnections(initialConnections: Int): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    this.initialConnections = initialConnections
  }

  /** Gets the maximum number of connections that the pool will allow. If a
    * request comes in and this many connections are in use, the request will
    * block until a connection is available. Note that connections for a user
    * other than the default user will not be pooled and don't count against
    * this limit.
    *
    * @return
    *   The maximum number of pooled connection allowed, or 0 for no maximum.
    */
  def getMaxConnections(): Int = maxConnections

  /** Sets the maximum number of connections that the pool will allow. If a
    * request comes in and this many connections are in use, the request will
    * block until a connection is available. Note that connections for a user
    * other than the default user will not be pooled and don't count against
    * this limit.
    *
    * @param maxConnections
    *   The maximum number of pooled connection to allow, or 0 for no maximum.
    * @throws IllegalStateException
    *   The Maximum Connections cannot be changed after the DataSource has been
    *   used.
    */
  def setMaxConnections(maxConnections: Int): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    this.maxConnections = maxConnections
  }

  /** Gets the name of this DataSource. This uniquely identifies the DataSource.
    * You cannot use more than one DataSource in the same VM with the same name.
    *
    * @return
    *   name of this DataSource
    */
  def getDataSourceName(): String | Null = dataSourceName

  /** Sets the name of this DataSource. This is required, and uniquely
    * identifies the DataSource. You cannot create or use more than one
    * DataSource in the same VM with the same name.
    *
    * @param dataSourceName
    *   datasource name
    * @throws IllegalStateException
    *   The Data Source Name cannot be changed after the DataSource has been
    *   used.
    * @throws IllegalArgumentException
    *   Another PoolingDataSource with the same dataSourceName already exists.
    */
  def setDataSourceName(dataSourceName: String): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    if (
      !(this.dataSourceName != null && dataSourceName != null
        && dataSourceName.equals(this.dataSourceName))
    ) {
      // Java: if (<same name>) { return; }
      val previous: PGPoolingDataSource | Null =
        PGPoolingDataSource.dataSources.putIfAbsent(dataSourceName, this)
      if (previous != null) {
        throw new IllegalArgumentException(
          "DataSource with name '" + dataSourceName + "' already exists!"
        )
      }
      if (this.dataSourceName != null) {
        PGPoolingDataSource.dataSources.remove(this.dataSourceName)
      }
      this.dataSourceName = dataSourceName
    }
  }

  /** Initializes this DataSource. If the initialConnections is greater than
    * zero, that number of connections will be created. After this method is
    * called, the DataSource properties cannot be changed. If you do not call
    * this explicitly, it will be called the first time you get a connection
    * from the DataSource.
    *
    * @throws SQLException
    *   Occurs when the initialConnections is greater than zero, but the
    *   DataSource is not able to create enough physical connections.
    */
  @throws[SQLException]
  def initialize(): Unit = {
    val ignore = lock.obtain()
    try {
      val source = createConnectionPool()
      this.source = source
      try {
        source.initializeFrom(this)
      } catch {
        case e: Exception =>
          throw new PSQLException(
            GT.tr("Failed to setup DataSource."),
            PSQLState.UNEXPECTED_ERROR,
            e
          )
      }

      while (available.size() < initialConnections) {
        available.push(source.getPooledConnection())
      }

      initialized = true
    } finally {
      ignore.close()
    }
  }

  protected def isInitialized(): Boolean = initialized

  /** Creates the appropriate ConnectionPool to use for this DataSource.
    *
    * @return
    *   appropriate ConnectionPool to use for this DataSource
    */
  protected def createConnectionPool(): PGConnectionPoolDataSource =
    new PGConnectionPoolDataSource()

  /** Gets a <b>non-pooled</b> connection, unless the user and password are the
    * same as the default values for this connection pool.
    *
    * @return
    *   A pooled connection.
    * @throws SQLException
    *   Occurs when no pooled connection is available, and a new physical
    *   connection cannot be created.
    */
  @throws[SQLException]
  override def getConnection(
      user: String | Null,
      password: String | Null
  ): Connection = {
    // If this is for the default user/password, use a pooled connection
    if (
      user == null || (user.equals(
        getUser()
      ) && ((password == null && getPassword() == null)
        || (password != null && password.equals(getPassword()))))
    ) {
      getConnection()
    } else {
      // Otherwise, use a non-pooled connection
      if (!initialized) {
        initialize()
      }
      super.getConnection(user, password)
    }
  }

  /** Gets a connection from the connection pool.
    *
    * @return
    *   A pooled connection.
    * @throws SQLException
    *   Occurs when no pooled connection is available, and a new physical
    *   connection cannot be created.
    */
  @throws[SQLException]
  override def getConnection(): Connection = {
    if (!initialized) {
      initialize()
    }
    getPooledConnection()
  }

  /** Closes this DataSource, and all the pooled connections, whether in use or
    * not.
    */
  def close(): Unit = {
    val ignore = lock.obtain()
    try {
      isClosed = true
      while (!available.isEmpty()) {
        val pci = available.pop()
        try {
          pci.close()
        } catch {
          case ignored: SQLException =>
          // We can't do much if the connection close fails, try closing the rest
        }
      }
      while (!used.isEmpty()) {
        val pci = used.pop()
        pci.removeConnectionEventListener(connectionEventListener)
        try {
          pci.close()
        } catch {
          case ignored: SQLException =>
          // We can't do much if the connection close fails, try closing the rest
        }
      }
    } finally {
      ignore.close()
    }
    removeStoredDataSource()
  }

  protected def removeStoredDataSource(): Unit = {
    PGPoolingDataSource.dataSources.remove(castNonNull(dataSourceName))
  }

  protected def addDataSource(dataSourceName: String): Unit = {
    PGPoolingDataSource.dataSources.put(dataSourceName, this)
  }

  /** Gets a connection from the pool. Will get an available one if present, or
    * create a new one if under the max limit. Will block if all used and a new
    * one would exceed the max.
    */
  @throws[SQLException]
  private def getPooledConnection(): Connection = {
    var pc: PooledConnection | Null = null
    val ignore = lock.obtain()
    try {
      if (isClosed) {
        throw new PSQLException(
          GT.tr("DataSource has been closed."),
          PSQLState.CONNECTION_DOES_NOT_EXIST
        )
      }
      var loop = true // Java: while (true) { ... break; ... }
      while (loop) {
        if (!available.isEmpty()) {
          pc = available.pop()
          used.push(pc)
          loop = false
        } else if (maxConnections == 0 || used.size() < maxConnections) {
          pc = castNonNull(source).getPooledConnection()
          used.push(pc)
          loop = false
        } else {
          try {
            // Wake up every second at a minimum
            lockCondition.await(1000L, TimeUnit.MILLISECONDS)
          } catch {
            case ignored: InterruptedException =>
            // Retry later
          }
        }
      }
    } finally {
      ignore.close()
    }
    pc.addConnectionEventListener(connectionEventListener)
    pc.getConnection()
  }

  /** Notified when a pooled connection is closed, or a fatal error occurs on a
    * pooled connection. This is the only way connections are marked as unused.
    */
  private val connectionEventListener: ConnectionEventListener =
    new ConnectionEventListener {
      override def connectionClosed(event: ConnectionEvent): Unit = {
        event
          .getSource()
          .asInstanceOf[PooledConnection]
          .removeConnectionEventListener(this)
        val ignore = lock.obtain()
        try {
          if (isClosed) {
            // DataSource has been closed (Java: return)
          } else {
            val removed = used.remove(event.getSource())
            if (removed) {
              available.push(event.getSource().asInstanceOf[PooledConnection])
              // There's now a new connection available
              lockCondition.signal()
            } else {
              // a connection error occurred
            }
          }
        } finally {
          ignore.close()
        }
      }

      /** This is only called for fatal errors, where the physical connection is
        * useless afterward and should be removed from the pool.
        */
      override def connectionErrorOccurred(event: ConnectionEvent): Unit = {
        event
          .getSource()
          .asInstanceOf[PooledConnection]
          .removeConnectionEventListener(this)
        val ignore = lock.obtain()
        try {
          if (isClosed) {
            // DataSource has been closed (Java: return)
          } else {
            used.remove(event.getSource())
            // We're now at least 1 connection under the max
            lockCondition.signal()
          }
        } finally {
          ignore.close()
        }
      }
    }

  /** Adds custom properties for this DataSource to the properties defined in
    * the superclass.
    */
  @throws[NamingException]
  override def getReference(): Reference = {
    val ref = super.getReference()
    ref.add(new StringRefAddr("dataSourceName", dataSourceName))
    if (initialConnections > 0) {
      ref.add(
        new StringRefAddr(
          "initialConnections",
          Integer.toString(initialConnections)
        )
      )
    }
    if (maxConnections > 0) {
      ref.add(
        new StringRefAddr("maxConnections", Integer.toString(maxConnections))
      )
    }
    ref
  }

  @throws[SQLException]
  override def isWrapperFor(iface: Class[?]): Boolean =
    iface.isAssignableFrom(getClass())

  @throws[SQLException]
  override def unwrap[T](iface: Class[T]): T = {
    if (iface.isAssignableFrom(getClass())) {
      iface.cast(this)
    } else {
      throw new SQLException("Cannot unwrap to " + iface.getName())
    }
  }
}

object PGPoolingDataSource {
  // Scala: Java's `protected static` field (visible to subclasses in any
  // package, e.g. org.postgresql.jdbc2.optional.PoolingDataSource and
  // org.postgresql.jdbc3.Jdbc3PoolingDataSource) has no companion-object
  // equivalent; protected[postgresql] covers the package and all of pgjdbc's
  // subclasses. Non-final in Java, hence var.
  protected[postgresql] var dataSources
      : ConcurrentMap[String, PGPoolingDataSource] =
    new ConcurrentHashMap[String, PGPoolingDataSource]()

  def getDataSource(name: String): PGPoolingDataSource | Null =
    dataSources.get(name)
}
