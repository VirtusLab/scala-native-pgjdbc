/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.PGNotification

class Notification(name: String, pid: Int, parameter: String)
    extends PGNotification {
  def this(name: String, pid: Int) = this(name, pid, "")

  override def getName(): String = name
  override def getPID(): Int = pid
  override def getParameter(): String = parameter
}
