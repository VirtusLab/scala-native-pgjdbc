/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

// Mirrors javax.sql.RowSetWriter of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait RowSetWriter {
  @throws[java.sql.SQLException]
  def writeData(caller: RowSetInternal): Boolean
}
