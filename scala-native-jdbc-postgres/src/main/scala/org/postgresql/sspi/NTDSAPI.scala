/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

package org.postgresql.sspi

/** Native Windows NTDSAPI bindings for SPN construction.
  *
  * In the Scala Native reimplementation, libpq handles SSPI/SPN natively, so
  * this is a stub that preserves the original API constants.
  */
private[sspi] object NTDSAPI {
  val ERROR_SUCCESS: Int = 0
  val ERROR_INVALID_PARAMETER: Int = 87
  val ERROR_BUFFER_OVERFLOW: Int = 111
}
