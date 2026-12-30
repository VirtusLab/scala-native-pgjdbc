/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

import org.postgresql.hostchooser.GlobalHostStatusTracker
import org.postgresql.util.HostSpec

/** GlobalHostStatusTracker's private `hostStatusMap`, which pgjdbc's MultiHostsConnectionTest reads
  * through reflection.
  *
  * JVM version: the tests run against real pgjdbc, so this is pgjdbc's own reflection code, unchanged.
  * The Scala Native version (`.native/src/test/scala`) has no `Class.getDeclaredField`.
  */
object HostStatusTrackerAccess:

  def hostStatusMap(): java.util.Map[HostSpec, Object] =
    val field = classOf[GlobalHostStatusTracker].getDeclaredField("hostStatusMap")
    field.setAccessible(true)
    field.get(null).asInstanceOf[java.util.Map[HostSpec, Object]]
