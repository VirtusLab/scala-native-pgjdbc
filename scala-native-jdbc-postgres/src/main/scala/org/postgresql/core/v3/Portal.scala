/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.core.ResultCursor

import java.lang.ref.PhantomReference
import java.nio.charset.StandardCharsets

/** V3 ResultCursor implementation in terms of backend Portals. This holds the
  * state of a single Portal. We use a PhantomReference managed by our caller to
  * handle resource cleanup.
  */
private[v3] class Portal(
    private val query: SimpleQuery | Null,
    private val portalName: String
) extends ResultCursor {

  private val encodedName: Array[Byte] =
    portalName.getBytes(StandardCharsets.UTF_8)
  private var cleanupRef: PhantomReference[?] | Null = null

  override def close(): Unit = {
    val ref = this.cleanupRef
    if (ref != null) {
      ref.clear()
      ref.enqueue()
      this.cleanupRef = null
    }
  }

  def getPortalName(): String = portalName

  def getEncodedPortalName(): Array[Byte] = encodedName

  def getQuery(): SimpleQuery | Null = query

  def setCleanupRef(cleanupRef: PhantomReference[?]): Unit = {
    this.cleanupRef = cleanupRef
  }

  override def toString(): String = portalName
}
