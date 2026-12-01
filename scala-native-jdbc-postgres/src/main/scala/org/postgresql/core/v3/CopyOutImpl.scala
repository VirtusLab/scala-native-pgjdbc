/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.copy.CopyOut

import java.sql.SQLException

/** Anticipated flow of a COPY TO STDOUT operation:
  *
  * <p>CopyManager.copyOut() -&gt;QueryExecutor.startCopy() - sends given query
  * to server -&gt;processCopyResults(): - receives CopyOutResponse from Server
  * \- creates new CopyOutImpl -&gt;initCopy(): - receives copy metadata from
  * server -&gt;CopyOutImpl.init() -&gt;lock() connection for this operation -
  * if query fails an exception is thrown - if query returns wrong
  * CopyOperation, copyOut() cancels it before throwing exception
  * &lt;-returned: new CopyOutImpl holding lock on connection repeat
  * CopyOut.readFromCopy() until null -&gt;CopyOutImpl.readFromCopy()
  * -&gt;QueryExecutorImpl.readFromCopy() -&gt;processCopyResults() - on
  * copydata row from server -&gt;CopyOutImpl.handleCopydata() stores
  * reference to byte array - on CopyDone, CommandComplete, ReadyForQuery
  * -&gt;unlock() connection for use by other operations &lt;-returned: byte
  * array of data received from server or null at end.</p>
  */
class CopyOutImpl extends CopyOperationImpl with CopyOut {
  private var currentDataRow: Array[Byte] | Null = null

  @throws[SQLException]
  override def readFromCopy(): Array[Byte] | Null =
    readFromCopy(true)

  @throws[SQLException]
  override def readFromCopy(block: Boolean): Array[Byte] | Null = {
    currentDataRow = null
    getQueryExecutor().readFromCopy(this, block)
    currentDataRow
  }

  override protected[v3] def handleCopydata(data: Array[Byte]): Unit = {
    currentDataRow = data
  }
}
