/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

import org.postgresql.util.HostSpec

/** GlobalHostStatusTracker's `hostStatusMap`, which pgjdbc's MultiHostsConnectionTest reads through
  * reflection (see the JVM version in `.jvm/src/test/scala`).
  *
  * Scala Native version: there is no `Class.getDeclaredField` (a reachable call does not link), so the
  * field is read directly from package `org.postgresql.hostchooser` (it is private[hostchooser] in the
  * driver), as org.postgresql.core.NativeTestAccess does for `pgStream`.
  */
object HostStatusTrackerAccess:

  def hostStatusMap(): java.util.Map[HostSpec, Object] =
    org.postgresql.hostchooser.NativeTestAccess.hostStatusMap.asInstanceOf[java.util.Map[HostSpec, Object]]
