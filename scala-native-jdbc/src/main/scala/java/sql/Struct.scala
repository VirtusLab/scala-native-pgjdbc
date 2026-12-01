/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

// Mirrors java.sql.Struct of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait Struct {
  @throws[SQLException]
  def getSQLTypeName(): String

  @throws[SQLException]
  def getAttributes(): scala.Array[Object]

  @throws[SQLException]
  def getAttributes(map: java.util.Map[String, Class[?]]): scala.Array[Object]
}
