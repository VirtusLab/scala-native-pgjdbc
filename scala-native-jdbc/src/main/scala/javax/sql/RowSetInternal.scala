/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

// Mirrors javax.sql.RowSetInternal of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait RowSetInternal {
  @throws[java.sql.SQLException]
  def getParams(): scala.Array[Object]

  @throws[java.sql.SQLException]
  def getConnection(): java.sql.Connection

  @throws[java.sql.SQLException]
  def setMetaData(md: RowSetMetaData): Unit

  @throws[java.sql.SQLException]
  def getOriginal(): java.sql.ResultSet

  @throws[java.sql.SQLException]
  def getOriginalRow(): java.sql.ResultSet
}
