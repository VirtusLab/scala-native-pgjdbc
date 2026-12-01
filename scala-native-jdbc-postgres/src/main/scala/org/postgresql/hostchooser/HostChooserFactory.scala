/*
 * Copyright (c) 2014, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.hostchooser

import org.postgresql.util.HostSpec

import java.util.Properties

/** Chooses a [[HostChooser]] instance based on the number of hosts and
  * properties.
  */
object HostChooserFactory {

  def createHostChooser(
      hostSpecs: Array[HostSpec],
      targetServerType: HostRequirement,
      info: Properties
  ): HostChooser = {
    if (hostSpecs.length == 1) {
      new SingleHostChooser(hostSpecs(0), targetServerType)
    } else {
      new MultiHostChooser(hostSpecs, targetServerType, info)
    }
  }
}
