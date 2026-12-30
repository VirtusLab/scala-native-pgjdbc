/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

import java.util.EventListener

trait ConnectionEventListener extends EventListener {
  def connectionClosed(event: ConnectionEvent): Unit
  def connectionErrorOccurred(event: ConnectionEvent): Unit
}
