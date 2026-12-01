/*
 * Copyright 2025 Lorenzo Gabriele
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * Modified by VirtusLab in 2026. The changes are Copyright (c) 2026 VirtusLab,
 * SPDX-License-Identifier: Apache-2.0.
 */

package java.sql

import java.sql.SqlExceptionConstruction as C
import java.util.NoSuchElementException

/** An exception that provides information about a database access error or other errors: a reason (the message), an
  * SQLState, a vendor code, a cause, and a chain of further exceptions (`getNextException`). Same constructors as the
  * JDK class, with the JDK's cause handling and `DriverManager` log trace per constructor (`SqlExceptionConstruction`);
  * `iterator()` walks the chain and each element's causes.
  */
class SQLException private[sql] (
    reason: String,
    sqlState: String,
    vendorCode: Int,
    cause: Throwable,
    construction: Int
) extends Exception(reason)
    with java.lang.Iterable[Throwable] {

  @volatile private var next: SQLException = null

  def this(reason: String, sqlState: String, vendorCode: Int) = this(reason, sqlState, vendorCode, null, C.VendorBefore)
  def this(reason: String, sqlState: String) = this(reason, sqlState, 0, null, C.StateAfter)
  def this(reason: String) = this(reason, null, 0, null, C.Plain)
  def this() = this(null, null, 0, null, C.Plain)
  def this(cause: Throwable) = this(C.messageOf(cause), null, 0, cause, C.Plain | C.WithCause)
  def this(reason: String, cause: Throwable) = this(reason, null, 0, cause, C.Plain | C.WithCause)
  def this(reason: String, sqlState: String, cause: Throwable) =
    this(reason, sqlState, 0, cause, C.CauseStateAfter | C.WithCause)
  def this(reason: String, sqlState: String, vendorCode: Int, cause: Throwable) =
    this(reason, sqlState, vendorCode, cause, C.VendorBefore | C.WithCause)

  if ((construction & C.WithCause) != 0) {
    initCause(cause)
  }
  if (!this.isInstanceOf[SQLWarning]) {
    C.trace(this, reason, sqlState, vendorCode, construction)
  }

  /** Retrieves the SQLState for this SQLException object. */
  def getSQLState(): String = sqlState

  /** Retrieves the vendor-specific exception code for this SQLException object. */
  def getErrorCode(): Int = vendorCode

  /** Retrieves the exception chained to this SQLException object by `setNextException`. */
  def getNextException(): SQLException = next

  /** Adds an SQLException to the end of the chain. */
  def setNextException(ex: SQLException): Unit = {
    var current = this
    while (!current.linkNext(ex)) {
      current = current.next
    }
  }

  // Sets `next` if it is still unset; false when another exception is already chained.
  private def linkNext(ex: SQLException): Boolean = synchronized {
    if (next == null) {
      next = ex
      true
    } else false
  }

  /** Iterates over this exception and its causes, then over each chained exception and its causes. */
  override def iterator(): java.util.Iterator[Throwable] = new java.util.Iterator[Throwable] {
    private var current: SQLException = SQLException.this
    private var pending: Throwable = SQLException.this

    def hasNext(): Boolean = pending != null || current.getNextException() != null

    def next(): Throwable = {
      if (pending == null) {
        current = current.getNextException()
        if (current == null) throw new NoSuchElementException()
        pending = current
      }
      val result = pending
      pending = pending.getCause()
      result
    }
  }
}
