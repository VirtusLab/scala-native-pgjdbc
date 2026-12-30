/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

import java.util.EventListener

trait StatementEventListener extends EventListener {
  def statementClosed(event: StatementEvent): Unit
  def statementErrorOccurred(event: StatementEvent): Unit
}
