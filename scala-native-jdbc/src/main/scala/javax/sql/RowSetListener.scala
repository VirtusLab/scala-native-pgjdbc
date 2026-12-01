/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

// Mirrors javax.sql.RowSetListener of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait RowSetListener extends java.util.EventListener {
  def rowSetChanged(event: RowSetEvent): Unit

  def rowChanged(event: RowSetEvent): Unit

  def cursorMoved(event: RowSetEvent): Unit
}
