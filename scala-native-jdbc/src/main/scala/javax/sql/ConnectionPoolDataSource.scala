/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

// Mirrors javax.sql.ConnectionPoolDataSource of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait ConnectionPoolDataSource extends CommonDataSource {
  @throws[java.sql.SQLException]
  def getPooledConnection(): PooledConnection

  @throws[java.sql.SQLException]
  def getPooledConnection(user: String, password: String): PooledConnection

  @throws[java.sql.SQLException]
  def getLogWriter(): java.io.PrintWriter

  @throws[java.sql.SQLException]
  def setLogWriter(out: java.io.PrintWriter): Unit

  @throws[java.sql.SQLException]
  def setLoginTimeout(seconds: Int): Unit

  @throws[java.sql.SQLException]
  def getLoginTimeout(): Int

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[java.sql.SQLException]
  def createPooledConnectionBuilder(): PooledConnectionBuilder =
    throw new java.sql.SQLFeatureNotSupportedException("createPooledConnectionBuilder not implemented")
}
