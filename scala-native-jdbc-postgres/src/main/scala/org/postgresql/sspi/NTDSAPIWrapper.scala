/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.sspi

/** Convenience wrapper for NTDSAPI DsMakeSpn with Java-friendly string and
  * exception handling.
  *
  * In the Scala Native reimplementation, libpq handles SSPI/SPN natively, so
  * this class is a stub that preserves the original API surface.
  */
class NTDSAPIWrapper {

  /** Construct an SPN using DsMakeSpn.
    *
    * @param serviceClass
    *   SPN service class
    * @param serviceName
    *   SPN service name
    * @param instanceName
    *   SPN instance name (null ok)
    * @param instancePort
    *   SPN port number (0 to omit)
    * @param referrer
    *   SPN referrer (null ok)
    * @return
    *   SPN generated
    * @throws UnsupportedOperationException
    *   always, since libpq handles this natively
    */
  def DsMakeSpn(
      serviceClass: String,
      serviceName: String,
      instanceName: String | Null,
      instancePort: Short,
      referrer: String | Null
  ): String = {
    throw new UnsupportedOperationException(
      "libpq handles GSS/SSPI authentication"
    )
  }
}

object NTDSAPIWrapper {
  val instance: NTDSAPIWrapper = new NTDSAPIWrapper()
}
