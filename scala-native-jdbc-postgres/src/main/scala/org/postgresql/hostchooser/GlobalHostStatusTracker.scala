/*
 * Copyright (c) 2014, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.hostchooser

import org.postgresql.jdbc.ResourceLock
import org.postgresql.util.HostSpec

import java.util.ArrayList
import java.util.HashMap
import java.util.List
import java.util.Map

/** Keeps track of HostSpec targets in a global map.
  */
object GlobalHostStatusTracker {
  // Scala Native: private[hostchooser] instead of private, so that MultiHostsConnectionTests can read it
  // without reflection (pgjdbc's test uses getDeclaredField("hostStatusMap")).
  private[hostchooser] val hostStatusMap: Map[HostSpec, HostSpecStatus] =
    new HashMap[HostSpec, HostSpecStatus]()
  private val lock: ResourceLock = new ResourceLock()

  /** Store the actual observed host status.
    *
    * @param hostSpec
    *   The host whose status is known.
    * @param hostStatus
    *   Latest known status for the host.
    */
  def reportHostStatus(hostSpec: HostSpec, hostStatus: HostStatus): Unit = {
    val now = System.nanoTime() / 1000000L
    val ignore = lock.obtain()
    try {
      var hostSpecStatus = hostStatusMap.get(hostSpec)
      if (hostSpecStatus == null) {
        hostSpecStatus = new HostSpecStatus(hostSpec)
        hostStatusMap.put(hostSpec, hostSpecStatus)
      }
      hostSpecStatus.status = hostStatus
      hostSpecStatus.lastUpdated = now
    } finally {
      ignore.close()
    }
  }

  /** Returns a list of candidate hosts that have the required targetServerType.
    *
    * @param hostSpecs
    *   The potential list of hosts.
    * @param targetServerType
    *   The required target server type.
    * @param hostRecheckMillis
    *   How stale information is allowed.
    * @return
    *   candidate hosts to connect to.
    */
  private[hostchooser] def getCandidateHosts(
      hostSpecs: Array[HostSpec],
      targetServerType: HostRequirement,
      hostRecheckMillis: Long
  ): List[HostSpec] = {
    val candidates = new ArrayList[HostSpec](hostSpecs.length)
    val latestAllowedUpdate = System.nanoTime() / 1000000L - hostRecheckMillis
    val ignore = lock.obtain()
    try {
      for (hostSpec <- hostSpecs) {
        val hostInfo = hostStatusMap.get(hostSpec)
        // candidates are nodes we do not know about and the nodes with correct type
        if (
          hostInfo == null
          || hostInfo.lastUpdated < latestAllowedUpdate
          || targetServerType.allowConnectingTo(hostInfo.status)
        ) {
          candidates.add(hostSpec)
        }
      }
    } finally {
      ignore.close()
    }
    candidates
  }

  private[hostchooser] class HostSpecStatus(val host: HostSpec) {
    var status: HostStatus | Null = null
    var lastUpdated: Long = 0L

    override def toString: String = host.toString + '=' + status
  }
}
