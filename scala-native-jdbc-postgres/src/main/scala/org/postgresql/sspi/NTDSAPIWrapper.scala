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
  * Scala Native: SSPI is not supported (it needs Windows library bindings), so this class only keeps pgjdbc's API.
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
    *   always: SSPI is not supported on Scala Native
    */
  def DsMakeSpn(
      serviceClass: String,
      serviceName: String,
      instanceName: String | Null,
      instancePort: Short,
      referrer: String | Null
  ): String = {
    throw new UnsupportedOperationException(
      "SSPI authentication is not supported on Scala Native"
    )
  }
}

object NTDSAPIWrapper {
  val instance: NTDSAPIWrapper = new NTDSAPIWrapper()
}
