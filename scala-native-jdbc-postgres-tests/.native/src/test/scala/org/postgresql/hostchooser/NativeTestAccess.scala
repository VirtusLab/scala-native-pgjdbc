/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.postgresql.hostchooser

import org.postgresql.util.HostSpec

/** Test-only access to `GlobalHostStatusTracker.hostStatusMap` (private[hostchooser]) on Scala Native,
  * where tests cannot use reflection. See tests.HostStatusTrackerAccess.
  */
object NativeTestAccess:

  /** Same field pgjdbc's MultiHostsConnectionTest reads with getDeclaredField("hostStatusMap"). */
  def hostStatusMap: java.util.Map[HostSpec, ?] = GlobalHostStatusTracker.hostStatusMap
