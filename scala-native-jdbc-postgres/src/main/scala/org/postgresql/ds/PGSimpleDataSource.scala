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

import javax.sql.DataSource

/** Simple DataSource which does not perform connection pooling. In order to use the DataSource, you
  * must set the property databaseName. The settings for serverName, portNumber, user, and password
  * are optional. Note: these properties are declared in the superclass.
  *
  * @author
  *   Aaron Mulder (ammulder@chariotsolutions.com)
  */
class PGSimpleDataSource extends BaseDataSource with DataSource with Serializable {

  /** Gets a description of this DataSource. */
  override def getDescription(): String =
    "Non-Pooling DataSource from " + DriverInfo.DRIVER_FULL_NAME

  @throws[IOException]
  private def writeObject(out: ObjectOutputStream): Unit =
    writeBaseObject(out)

  @throws[IOException]
  @throws[ClassNotFoundException]
  private def readObject(in: ObjectInputStream): Unit =
    readBaseObject(in)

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
