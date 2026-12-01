/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

// Mirrors java.sql.Array of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait Array {
  @throws[SQLException]
  def getBaseTypeName(): String

  @throws[SQLException]
  def getBaseType(): Int

  @throws[SQLException]
  def getArray(): Object

  @throws[SQLException]
  def getArray(map: java.util.Map[String, Class[?]]): Object

  @throws[SQLException]
  def getArray(index: Long, count: Int): Object

  @throws[SQLException]
  def getArray(index: Long, count: Int, map: java.util.Map[String, Class[?]]): Object

  @throws[SQLException]
  def getResultSet(): ResultSet

  @throws[SQLException]
  def getResultSet(map: java.util.Map[String, Class[?]]): ResultSet

  @throws[SQLException]
  def getResultSet(index: Long, count: Int): ResultSet

  @throws[SQLException]
  def getResultSet(index: Long, count: Int, map: java.util.Map[String, Class[?]]): ResultSet

  @throws[SQLException]
  def free(): Unit
}
