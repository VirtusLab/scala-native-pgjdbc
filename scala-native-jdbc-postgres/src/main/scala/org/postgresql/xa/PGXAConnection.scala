/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.xa

import org.postgresql.core.BaseConnection
import org.postgresql.ds.PGPooledConnection

import java.sql.SQLException

import javax.sql.XAConnection
import javax.transaction.xa.{XAException, XAResource, Xid}

/** The PostgreSQL implementation of [[javax.transaction.xa.XAResource]].
  *
  * Forward-declaration stub — the real XA implementation will come in a later
  * wave. All `XAResource` methods throw `UnsupportedOperationException`. The
  * class still extends `PGPooledConnection` so that the JNDI/`XADataSource`
  * plumbing compiles end-to-end.
  */
class PGXAConnection @throws[SQLException] (conn: BaseConnection)
    extends PGPooledConnection(conn, true, true)
    with XAConnection
    with XAResource {

  private def stub(method: String): Nothing =
    throw new UnsupportedOperationException(
      s"PGXAConnection.$method: XA subsystem is not yet implemented."
    )

  @throws[SQLException]
  override def getXAResource(): XAResource = this

  // --- XAResource methods ---

  @throws[XAException]
  override def start(xid: Xid, flags: Int): Unit = stub("start")

  @throws[XAException]
  override def end(xid: Xid, flags: Int): Unit = stub("end")

  @throws[XAException]
  override def prepare(xid: Xid): Int = stub("prepare")

  @throws[XAException]
  override def recover(flag: Int): Array[Xid] = stub("recover")

  @throws[XAException]
  override def commit(xid: Xid, onePhase: Boolean): Unit = stub("commit")

  @throws[XAException]
  override def rollback(xid: Xid): Unit = stub("rollback")

  @throws[XAException]
  override def forget(xid: Xid): Unit = stub("forget")

  @throws[XAException]
  override def isSameRM(xares: XAResource): Boolean = this eq xares

  @throws[XAException]
  override def getTransactionTimeout(): Int = 0

  @throws[XAException]
  override def setTransactionTimeout(seconds: Int): Boolean = false
}
