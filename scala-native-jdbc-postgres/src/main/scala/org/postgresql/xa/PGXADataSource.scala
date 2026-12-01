/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.xa

import org.postgresql.core.BaseConnection
import org.postgresql.ds.common.BaseDataSource
import org.postgresql.util.DriverInfo

import java.sql.{Connection, SQLException}

import javax.naming.Reference
import javax.sql.{XAConnection, XADataSource}

/** XA-enabled DataSource implementation.
  *
  * @author
  *   Heikki Linnakangas (heikki.linnakangas@iki.fi)
  */
class PGXADataSource extends BaseDataSource with XADataSource {

  /** Gets a connection to the PostgreSQL database. The database is identified
    * by the DataSource properties serverName, databaseName, and portNumber. The
    * user to connect as is identified by the DataSource properties user and
    * password.
    *
    * @return
    *   A valid database connection.
    * @throws SQLException
    *   Occurs when the database connection cannot be established.
    */
  @throws[SQLException]
  override def getXAConnection(): XAConnection =
    getXAConnection(getUser(), getPassword())

  /** Gets a XA-enabled connection to the PostgreSQL database. The database is
    * identified by the DataSource properties serverName, databaseName, and
    * portNumber. The user to connect as is identified by the arguments user and
    * password, which override the DataSource properties by the same name.
    *
    * @return
    *   A valid database connection.
    * @throws SQLException
    *   Occurs when the database connection cannot be established.
    */
  @throws[SQLException]
  override def getXAConnection(user: String | Null, password: String | Null): XAConnection = {
    val con: Connection = super.getConnection(user, password)
    new PGXAConnection(con.asInstanceOf[BaseConnection])
  }

  override def getDescription(): String =
    "XA-enabled DataSource from " + DriverInfo.DRIVER_FULL_NAME

  /** Generates a reference using the appropriate object factory.
    */
  override protected def createReference(): Reference =
    new Reference(
      getClass().getName(),
      classOf[PGXADataSourceFactory].getName(),
      null
    )
}
