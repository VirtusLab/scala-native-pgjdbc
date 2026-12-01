/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.copy.CopyIn
import org.postgresql.util.ByteStreamWriter
import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.sql.SQLException

/** COPY FROM STDIN operation.
  *
  * <p>Anticipated flow:
  *
  * CopyManager.copyIn() -&gt;QueryExecutor.startCopy() - sends given query to server
  * -&gt;processCopyResults(): - receives CopyInResponse from Server - creates new CopyInImpl
  * -&gt;initCopy(): - receives copy metadata from server -&gt;CopyInImpl.init() -&gt;lock()
  * connection for this operation - if query fails an exception is thrown - if query returns wrong
  * CopyOperation, copyIn() cancels it before throwing exception &lt;-return: new CopyInImpl holding
  * lock on connection repeat CopyIn.writeToCopy() for all data -&gt;CopyInImpl.writeToCopy()
  * -&gt;QueryExecutorImpl.writeToCopy() - sends given data -&gt;processCopyResults() - parameterized
  * not to block, just peek for new messages from server - on ErrorResponse, waits until protocol is
  * restored and unlocks connection CopyIn.endCopy() -&gt;CopyInImpl.endCopy()
  * -&gt;QueryExecutorImpl.endCopy() - sends CopyDone - processCopyResults() - on CommandComplete
  * -&gt;CopyOperationImpl.handleCommandComplete() - sets updatedRowCount when applicable - on
  * ReadyForQuery unlock() connection for use by other operations &lt;-return:
  * CopyInImpl.getUpdatedRowCount()</p>
  */
class CopyInImpl extends CopyOperationImpl with CopyIn {
  @throws[SQLException]
  override def writeToCopy(data: Array[Byte], off: Int, siz: Int): Unit =
    getQueryExecutor().writeToCopy(this, data, off, siz)

  @throws[SQLException]
  override def writeToCopy(from: ByteStreamWriter): Unit =
    getQueryExecutor().writeToCopy(this, from)

  @throws[SQLException]
  override def flushCopy(): Unit =
    getQueryExecutor().flushCopy(this)

  @throws[SQLException]
  override def endCopy(): Long =
    getQueryExecutor().endCopy(this)

  // Scala Native: Java `protected` also grants package access; protected[v3] is the Scala equivalent.
  @throws[PSQLException]
  override protected[v3] def handleCopydata(data: Array[Byte]): Unit = {
    throw new PSQLException(
      GT.tr("CopyIn copy direction can't receive data"),
      PSQLState.PROTOCOL_VIOLATION
    )
  }
}
