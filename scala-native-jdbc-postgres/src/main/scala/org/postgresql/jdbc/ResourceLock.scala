/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import java.util.concurrent.locks.ReentrantLock

final class ResourceLock extends ReentrantLock with AutoCloseable {
  def obtain(): ResourceLock = {
    lock()
    this
  }

  override def close(): Unit = {
    this.unlock()
  }
}
