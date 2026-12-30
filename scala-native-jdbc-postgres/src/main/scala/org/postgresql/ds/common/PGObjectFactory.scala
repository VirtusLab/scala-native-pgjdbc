/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ds.common

import org.postgresql.ds.PGConnectionPoolDataSource
import org.postgresql.ds.PGSimpleDataSource
import org.postgresql.util.internal.Nullness

import java.util.Hashtable

import javax.naming.Context
import javax.naming.Name
import javax.naming.RefAddr
import javax.naming.Reference
import javax.naming.spi.ObjectFactory

/** Returns a DataSource-ish thing based on a JNDI reference. In the case of a SimpleDataSource or
  * ConnectionPool, a new instance is created each time, as there is no connection state to maintain.
  * In the case of a PoolingDataSource, the same DataSource will be returned for every invocation
  * within the same VM/ClassLoader, so that the state of the connections in the pool will be
  * consistent.
  *
  * @author
  *   Aaron Mulder (ammulder@chariotsolutions.com)
  */
class PGObjectFactory extends ObjectFactory {

  /** Dereferences a PostgreSQL DataSource. Other types of references are ignored. */
  @throws[Exception]
  override def getObjectInstance(
      obj: AnyRef,
      name: Name,
      nameCtx: Context,
      environment: Hashtable[?, ?]
  ): AnyRef | Null = {
    val ref = obj.asInstanceOf[Reference]
    val className = ref.getClassName()
    // Old names are here for those who still use them
    if (
      "org.postgresql.ds.PGSimpleDataSource".equals(className)
      || "org.postgresql.jdbc2.optional.SimpleDataSource".equals(className)
      || "org.postgresql.jdbc3.Jdbc3SimpleDataSource".equals(className)
    ) {
      loadSimpleDataSource(ref)
    } else if (
      "org.postgresql.ds.PGConnectionPoolDataSource".equals(className)
      || "org.postgresql.jdbc2.optional.ConnectionPool".equals(className)
      || "org.postgresql.jdbc3.Jdbc3ConnectionPool".equals(className)
    ) {
      loadConnectionPool(ref)
    } else if (
      "org.postgresql.ds.PGPoolingDataSource".equals(className)
      || "org.postgresql.jdbc2.optional.PoolingDataSource".equals(className)
      || "org.postgresql.jdbc3.Jdbc3PoolingDataSource".equals(className)
    ) {
      loadPoolingDataSource(ref)
    } else {
      null
    }
  }

  private def loadPoolingDataSource(ref: Reference): AnyRef = {
    // If DataSource exists, return it
    val name: String = Nullness.castNonNull(getProperty(ref, "dataSourceName"))
    val pds: org.postgresql.ds.PGPoolingDataSource | Null =
      org.postgresql.ds.PGPoolingDataSource.getDataSource(name)
    if (pds != null) {
      pds
    } else {
      // Otherwise, create a new one
      val newPds = new org.postgresql.ds.PGPoolingDataSource()
      newPds.setDataSourceName(name)
      loadBaseDataSource(newPds, ref)
      val min = getProperty(ref, "initialConnections")
      if (min != null) {
        newPds.setInitialConnections(Integer.parseInt(min))
      }
      val max = getProperty(ref, "maxConnections")
      if (max != null) {
        newPds.setMaxConnections(Integer.parseInt(max))
      }
      newPds
    }
  }

  private def loadSimpleDataSource(ref: Reference): AnyRef = {
    val ds = new PGSimpleDataSource()
    loadBaseDataSource(ds, ref)
  }

  private def loadConnectionPool(ref: Reference): AnyRef = {
    val cp = new PGConnectionPoolDataSource()
    loadBaseDataSource(cp, ref)
  }

  protected def loadBaseDataSource(ds: BaseDataSource, ref: Reference): AnyRef = {
    ds.setFromReference(ref)

    ds
  }

  protected def getProperty(ref: Reference, s: String): String | Null = {
    val addr: RefAddr | Null = ref.get(s)
    if (addr == null) {
      null
    } else {
      addr.getContent().asInstanceOf[String | Null]
    }
  }

}
