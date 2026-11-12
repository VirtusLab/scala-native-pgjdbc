/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ds.common

import org.postgresql.ds.{
  PGConnectionPoolDataSource,
  PGPoolingDataSource,
  PGSimpleDataSource
}

import java.util.Hashtable
import javax.naming.{Context, Name, RefAddr, Reference}
import javax.naming.spi.ObjectFactory

/** Returns a DataSource-ish thing based on a JNDI reference. In the case of a
  * SimpleDataSource or ConnectionPool, a new instance is created each time, as
  * there is no connection state to maintain. In the case of a
  * PoolingDataSource, the same DataSource will be returned for every invocation
  * within the same VM/ClassLoader, so that the state of the connections in the
  * pool will be consistent.
  */
class PGObjectFactory extends ObjectFactory {

  /** Dereferences a PostgreSQL DataSource. Other types of references are
    * ignored.
    */
  @throws[Exception]
  override def getObjectInstance(
      obj: AnyRef,
      name: Name,
      nameCtx: Context,
      environment: Hashtable[?, ?]
  ): AnyRef | Null = {
    val ref = obj.asInstanceOf[Reference]
    val className = ref.getClassName()
    if (
      "org.postgresql.ds.PGSimpleDataSource" == className
      || "org.postgresql.jdbc2.optional.SimpleDataSource" == className
      || "org.postgresql.jdbc3.Jdbc3SimpleDataSource" == className
    ) {
      loadSimpleDataSource(ref)
    } else if (
      "org.postgresql.ds.PGConnectionPoolDataSource" == className
      || "org.postgresql.jdbc2.optional.ConnectionPool" == className
      || "org.postgresql.jdbc3.Jdbc3ConnectionPool" == className
    ) {
      loadConnectionPool(ref)
    } else if (
      "org.postgresql.ds.PGPoolingDataSource" == className
      || "org.postgresql.jdbc2.optional.PoolingDataSource" == className
      || "org.postgresql.jdbc3.Jdbc3PoolingDataSource" == className
    ) {
      loadPoolingDataSource(ref)
    } else {
      null
    }
  }

  private def loadPoolingDataSource(ref: Reference): AnyRef = {
    // If DataSource exists, return it
    val name = getProperty(ref, "dataSourceName")
    if (name == null) {
      throw new IllegalStateException("dataSourceName property is required")
    }
    val existing = PGPoolingDataSource.getDataSource(name.nn)
    if (existing != null) {
      existing
    } else {
      val pds = new PGPoolingDataSource()
      pds.setDataSourceName(name.nn)
      loadBaseDataSource(pds, ref)
      val min = getProperty(ref, "initialConnections")
      if (min != null) {
        pds.setInitialConnections(Integer.parseInt(min.nn))
      }
      val max = getProperty(ref, "maxConnections")
      if (max != null) {
        pds.setMaxConnections(Integer.parseInt(max.nn))
      }
      pds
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

  protected def loadBaseDataSource(
      ds: BaseDataSource,
      ref: Reference
  ): AnyRef = {
    ds.setFromReference(ref)
    ds
  }

  protected def getProperty(ref: Reference, s: String): String | Null = {
    val addr = ref.get(s)
    if (addr == null) null
    else addr.nn.getContent().asInstanceOf[String | Null]
  }
}
