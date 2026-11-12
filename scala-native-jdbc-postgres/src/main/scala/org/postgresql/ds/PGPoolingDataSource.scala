/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ds

import org.postgresql.ds.common.BaseDataSource
import org.postgresql.jdbc.ResourceLock
import org.postgresql.util.{DriverInfo, GT, PSQLException, PSQLState}

import java.sql.{Connection, SQLException}
import java.util.ArrayDeque
import java.util.concurrent.{ConcurrentHashMap, ConcurrentMap, TimeUnit}
import javax.naming.{NamingException, Reference, StringRefAddr}
import javax.sql.{
  ConnectionEvent,
  ConnectionEventListener,
  DataSource,
  PooledConnection
}

/** DataSource which uses connection pooling.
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
  protected var dataSourceName: String | Null = null
  private var initialConnections: Int = 0
  private var maxConnections: Int = 0

  // State variables
  private var initialized: Boolean = false
  private val available: ArrayDeque[PooledConnection] =
    new ArrayDeque[PooledConnection]()
  private val used: ArrayDeque[PooledConnection] =
    new ArrayDeque[PooledConnection]()
  private var isClosed: Boolean = false
  private val lock: ResourceLock = new ResourceLock()
  private val lockCondition = lock.newCondition()
  private var source: PGConnectionPoolDataSource | Null = null

  override def getDescription(): String =
    "Pooling DataSource '" + dataSourceName + " from " + DriverInfo.DRIVER_FULL_NAME

  override def setServerName(serverName: String): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    super.setServerName(serverName)
  }

  override def setDatabaseName(databaseName: String | Null): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    super.setDatabaseName(databaseName)
  }

  override def setUser(user: String | Null): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    super.setUser(user)
  }

  override def setPassword(password: String | Null): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    super.setPassword(password)
  }

  override def setPortNumber(portNumber: Int): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    super.setPortNumber(portNumber)
  }

  def getInitialConnections(): Int = initialConnections

  def setInitialConnections(initialConnections: Int): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    this.initialConnections = initialConnections
  }

  def getMaxConnections(): Int = maxConnections

  def setMaxConnections(maxConnections: Int): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    this.maxConnections = maxConnections
  }

  def getDataSourceName(): String | Null = dataSourceName

  def setDataSourceName(dataSourceName: String): Unit = {
    if (initialized) {
      throw new IllegalStateException(
        "Cannot set Data Source properties after DataSource has been used"
      )
    }
    if (
      this.dataSourceName != null && dataSourceName != null
      && dataSourceName == this.dataSourceName
    ) {
      return
    }
    val previous =
      PGPoolingDataSource.dataSources.putIfAbsent(dataSourceName, this)
    if (previous != null) {
      throw new IllegalArgumentException(
        "DataSource with name '" + dataSourceName + "' already exists!"
      )
    }
    if (this.dataSourceName != null) {
      PGPoolingDataSource.dataSources.remove(this.dataSourceName.nn)
    }
    this.dataSourceName = dataSourceName
  }

  @throws[SQLException]
  def initialize(): Unit = {
    val ignore = lock.obtain()
    try {
      val src = createConnectionPool()
      this.source = src
      try {
        src.initializeFrom(this)
      } catch {
        case e: Exception =>
          throw new PSQLException(
            GT.tr("Failed to setup DataSource."),
            PSQLState.UNEXPECTED_ERROR,
            e
          )
      }

      while (available.size() < initialConnections) {
        available.push(src.getPooledConnection())
      }

      initialized = true
    } finally {
      ignore.close()
    }
  }

  protected def isInitialized(): Boolean = initialized

  protected def createConnectionPool(): PGConnectionPoolDataSource =
    new PGConnectionPoolDataSource()

  @throws[SQLException]
  override def getConnection(
      user: String | Null,
      password: String | Null
  ): Connection = {
    // If this is for the default user/password, use a pooled connection
    if (
      user == null || (user == getUser() && ((password == null && getPassword() == null)
        || (password != null && password == getPassword())))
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

  @throws[SQLException]
  override def getConnection(): Connection = {
    if (!initialized) {
      initialize()
    }
    getPooledConnection()
  }

  def close(): Unit = {
    val ignore = lock.obtain()
    try {
      isClosed = true
      while (!available.isEmpty()) {
        val pci = available.pop()
        try pci.close()
        catch {
          case _: SQLException => /* ignored */
        }
      }
      while (!used.isEmpty()) {
        val pci = used.pop()
        pci.removeConnectionEventListener(connectionEventListener)
        try pci.close()
        catch {
          case _: SQLException => /* ignored */
        }
      }
    } finally {
      ignore.close()
    }
    removeStoredDataSource()
  }

  protected def removeStoredDataSource(): Unit = {
    if (dataSourceName != null) {
      PGPoolingDataSource.dataSources.remove(dataSourceName.nn)
    }
  }

  protected def addDataSource(dataSourceName: String): Unit = {
    PGPoolingDataSource.dataSources.put(dataSourceName, this)
  }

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
      var loop = true
      while (loop) {
        if (!available.isEmpty()) {
          pc = available.pop()
          used.push(pc.nn)
          loop = false
        } else if (maxConnections == 0 || used.size() < maxConnections) {
          pc = source.nn.getPooledConnection()
          used.push(pc.nn)
          loop = false
        } else {
          try {
            // Wake up every second at a minimum
            lockCondition.await(1000L, TimeUnit.MILLISECONDS)
          } catch {
            case _: InterruptedException => /* Retry later */
          }
        }
      }
    } finally {
      ignore.close()
    }
    pc.nn.addConnectionEventListener(connectionEventListener)
    pc.nn.getConnection()
  }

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
            return // DataSource has been closed
          }
          val removed = used.remove(event.getSource())
          if (removed) {
            available.push(event.getSource().asInstanceOf[PooledConnection])
            // There's now a new connection available
            lockCondition.signal()
          } else {
            // a connection error occurred
          }
        } finally {
          ignore.close()
        }
      }

      override def connectionErrorOccurred(event: ConnectionEvent): Unit = {
        event
          .getSource()
          .asInstanceOf[PooledConnection]
          .removeConnectionEventListener(this)
        val ignore = lock.obtain()
        try {
          if (isClosed) {
            return // DataSource has been closed
          }
          used.remove(event.getSource())
          // We're now at least 1 connection under the max
          lockCondition.signal()
        } finally {
          ignore.close()
        }
      }
    }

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
  protected[ds] val dataSources: ConcurrentMap[String, PGPoolingDataSource] =
    new ConcurrentHashMap[String, PGPoolingDataSource]()

  def getDataSource(name: String): PGPoolingDataSource | Null =
    dataSources.get(name)
}
