/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

trait Version {
  def getVersionNum(): Int
  def getMajorVersionNumber(): Int
}
