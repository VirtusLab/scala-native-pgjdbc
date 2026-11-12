/*
 * Copyright (c) 2014, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.hostchooser

import org.postgresql.util.HostSpec

import java.util.Collection
import java.util.Collections
import java.util.Iterator

/** Host chooser that returns the single host.
  */
private[hostchooser] class SingleHostChooser(
    hostSpec: HostSpec,
    targetServerType: HostRequirement
) extends HostChooser {

  private val candidateHost: Collection[CandidateHost] =
    Collections.singletonList(new CandidateHost(hostSpec, targetServerType))

  override def iterator(): Iterator[CandidateHost] = candidateHost.iterator()
}
