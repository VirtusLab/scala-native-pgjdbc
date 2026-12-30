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
import org.postgresql.util.DriverInfo

import java.io.IOException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable
import java.sql.SQLException

import javax.sql.ConnectionPoolDataSource
import javax.sql.PooledConnection

/** PostgreSQL implementation of ConnectionPoolDataSource. The app server or middleware vendor should
  * provide a DataSource implementation that takes advantage of this ConnectionPoolDataSource. If
  * not, you can use the PostgreSQL implementation known as PoolingDataSource, but that should only
  * be used if your server or middleware vendor does not provide their own. Why? The server may want
  * to reuse the same Connection across all EJBs requesting a Connection within the same Transaction,
  * or provide other similar advanced features.
  *
  * <p> In any case, in order to use this ConnectionPoolDataSource, you must set the property
  * databaseName. The settings for serverName, portNumber, user, and password are optional. Note:
  * these properties are declared in the superclass. </p>
  *
  * <p> This implementation supports JDK 1.3 and higher. </p>
  *
  * @author
  *   Aaron Mulder (ammulder@chariotsolutions.com)
  */
class PGConnectionPoolDataSource
    extends BaseDataSource
    with ConnectionPoolDataSource
    with Serializable {
  private var defaultAutoCommit: Boolean = true

  /** Gets a description of this DataSource. */
  override def getDescription(): String =
    "ConnectionPoolDataSource from " + DriverInfo.DRIVER_FULL_NAME

  /** Gets a connection which may be pooled by the app server or middleware implementation of
    * DataSource.
    *
    * @throws java.sql.SQLException
    *   Occurs when the physical database connection cannot be established.
    */
  @throws[SQLException]
  override def getPooledConnection(): PooledConnection =
    new PGPooledConnection(getConnection(), defaultAutoCommit)

  /** Gets a connection which may be pooled by the app server or middleware implementation of
    * DataSource.
    *
    * @throws java.sql.SQLException
    *   Occurs when the physical database connection cannot be established.
    */
  @throws[SQLException]
  override def getPooledConnection(user: String, password: String): PooledConnection =
    new PGPooledConnection(getConnection(user, password), defaultAutoCommit)

  /** Gets whether connections supplied by this pool will have autoCommit turned on by default. The
    * default value is {@code true}, so that autoCommit will be turned on by default.
    *
    * @return
    *   true if connections supplied by this pool will have autoCommit
    */
  def isDefaultAutoCommit(): Boolean =
    defaultAutoCommit

  /** Sets whether connections supplied by this pool will have autoCommit turned on by default. The
    * default value is {@code true}, so that autoCommit will be turned on by default.
    *
    * @param defaultAutoCommit
    *   whether connections supplied by this pool will have autoCommit
    */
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
