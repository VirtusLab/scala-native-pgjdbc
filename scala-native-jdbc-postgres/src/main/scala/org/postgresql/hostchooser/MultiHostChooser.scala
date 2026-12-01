/*
 * Copyright (c) 2014, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.hostchooser

import org.postgresql.PGProperty
import org.postgresql.util.HostSpec
import org.postgresql.util.PSQLException

import java.util.AbstractList
import java.util.ArrayList
import java.util.Arrays
import java.util.Collections
import java.util.Iterator
import java.util.List
import java.util.Properties

/** HostChooser that keeps track of known host statuses.
  */
private[hostchooser] class MultiHostChooser(
    private val hostSpecs: Array[HostSpec],
    private val targetServerType: HostRequirement,
    info: Properties
) extends HostChooser {

  private val hostRecheckTime: Int =
    try {
      PGProperty.HOST_RECHECK_SECONDS.getInt(info) * 1000
    } catch {
      case e: PSQLException => throw new RuntimeException(e)
    }

  private val loadBalance: Boolean =
    try {
      PGProperty.LOAD_BALANCE_HOSTS.getBoolean(info)
    } catch {
      case e: PSQLException => throw new RuntimeException(e)
    }

  override def iterator(): Iterator[CandidateHost] = {
    var res = candidateIterator()
    if (!res.hasNext) {
      // In case all the candidate hosts are unavailable or do not match, try all the hosts just in case
      var allHosts: List[HostSpec] = Arrays.asList(hostSpecs*)
      if (loadBalance) {
        allHosts = new ArrayList[HostSpec](allHosts)
        Collections.shuffle(allHosts)
      }
      res =
        MultiHostChooser.withReqStatus(targetServerType, allHosts).iterator()
    }
    res
  }

  private def candidateIterator(): Iterator[CandidateHost] = {
    if (
      targetServerType != HostRequirement.preferSecondary
      && targetServerType != HostRequirement.preferPrimary
    ) {
      return getCandidateHosts(targetServerType).iterator()
    }

    val preferredServerType =
      if (targetServerType == HostRequirement.preferSecondary)
        HostRequirement.secondary
      else HostRequirement.primary

    // preferSecondary tries to find secondary hosts first
    // Note: sort does not work here since there are "unknown" hosts,
    // and that "unknown" might turn out to be master, so we should discard that
    // if other secondaries exist
    // Same logic as the above works for preferPrimary if we replace "secondary"
    // with "primary" and vice versa
    var preferred = getCandidateHosts(preferredServerType)
    val any = getCandidateHosts(HostRequirement.any)

    if (
      !preferred.isEmpty && !any.isEmpty
      && preferred
        .get(preferred.size() - 1)
        .hostSpec
        .equals(any.get(0).hostSpec)
    ) {
      // When the last preferred host's hostspec is the same as the first in "any" list, there's no need
      // to attempt to connect it as "preferred"
      // Note: this is only an optimization
      preferred = MultiHostChooser.rtrim(1, preferred)
    }
    MultiHostChooser.append(preferred, any).iterator()
  }

  private def getCandidateHosts(
      hostRequirement: HostRequirement
  ): List[CandidateHost] = {
    val candidates =
      GlobalHostStatusTracker.getCandidateHosts(
        hostSpecs,
        hostRequirement,
        hostRecheckTime
      )
    if (loadBalance) {
      Collections.shuffle(candidates)
    }
    MultiHostChooser.withReqStatus(hostRequirement, candidates)
  }
}

private[hostchooser] object MultiHostChooser {

  private def withReqStatus(
      requirement: HostRequirement,
      hosts: List[HostSpec]
  ): List[CandidateHost] = {
    new AbstractList[CandidateHost] {
      override def get(index: Int): CandidateHost =
        new CandidateHost(hosts.get(index), requirement)

      override def size(): Int = hosts.size()
    }
  }

  private def append[T](a: List[T], b: List[T]): List[T] = {
    new AbstractList[T] {
      override def get(index: Int): T =
        if (index < a.size()) a.get(index) else b.get(index - a.size())

      override def size(): Int = a.size() + b.size()
    }
  }

  private def rtrim[T](trimSize: Int, a: List[T]): List[T] = {
    new AbstractList[T] {
      override def get(index: Int): T = a.get(index)

      override def size(): Int = Math.max(0, a.size() - trimSize)
    }
  }
}
