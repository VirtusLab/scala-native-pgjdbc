/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql

trait PGNotification {
  def getName(): String
  def getPID(): Int
  def getParameter(): String
}
