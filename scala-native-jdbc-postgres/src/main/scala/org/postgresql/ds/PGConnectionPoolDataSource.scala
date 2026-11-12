/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ds

import org.postgresql.ds.common.BaseDataSource
import org.postgresql.util.DriverInfo

import java.io.{
  IOException,
  ObjectInputStream,
  ObjectOutputStream,
  Serializable
}
import java.sql.SQLException
import javax.sql.{ConnectionPoolDataSource, PooledConnection}

class PGConnectionPoolDataSource
    extends BaseDataSource
    with ConnectionPoolDataSource
    with Serializable {

  private var defaultAutoCommit: Boolean = true

  override def getDescription(): String =
    "ConnectionPoolDataSource from " + DriverInfo.DRIVER_FULL_NAME

  @throws[SQLException]
  override def getPooledConnection(): PooledConnection =
    new PGPooledConnection(getConnection(), defaultAutoCommit)

  @throws[SQLException]
  override def getPooledConnection(
      user: String,
      password: String
  ): PooledConnection =
    new PGPooledConnection(getConnection(user, password), defaultAutoCommit)

  def isDefaultAutoCommit(): Boolean = defaultAutoCommit

  def setDefaultAutoCommit(defaultAutoCommit: Boolean): Unit =
    this.defaultAutoCommit = defaultAutoCommit

  @throws[IOException]
  private def writeObject(out: ObjectOutputStream): Unit = {
    writeBaseObject(out)
    out.writeBoolean(defaultAutoCommit)
  }

  @throws[IOException]
  @throws[ClassNotFoundException]
  private def readObject(in: ObjectInputStream): Unit = {
    readBaseObject(in)
    defaultAutoCommit = in.readBoolean()
  }
}
