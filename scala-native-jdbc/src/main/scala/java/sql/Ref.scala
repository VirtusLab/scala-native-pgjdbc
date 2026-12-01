/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

trait Ref {
  def getBaseTypeName(): String
  def getObject(map: java.util.Map[String, Class[?]]): AnyRef
  def getObject(): AnyRef
  def setObject(value: AnyRef): Unit
}
