/*
 * Copyright (c) 2009, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.xa

import javax.transaction.xa.XAException

/** A convenience subclass of `XAException` which makes it easy to create an
  * instance of `XAException` with a human-readable message, a `Throwable`
  * cause, and an XA error code.
  *
  * @author
  *   Michael S. Allman
  */
// Scala: a class has one primary constructor and a single superclass
// constructor call, so all three pgjdbc constructors go through
// super(message). PGXAException(Throwable, int) calls super(errorCode) in
// pgjdbc, which leaves the message null and sets errorCode; passing a null
// message and assigning errorCode yields the same object.
class PGXAException private[xa] (message: String | Null, errorCode0: Int)
    extends XAException(message) {

  this.errorCode = errorCode0

  private[xa] def this(message: String | Null, cause: Throwable, errorCode: Int) = {
    this(message, errorCode)
    initCause(cause)
  }

  private[xa] def this(cause: Throwable, errorCode: Int) = {
    this(null: String | Null, errorCode)
    initCause(cause)
  }
}
