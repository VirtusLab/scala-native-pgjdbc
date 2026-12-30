/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

// Mirrors javax.sql.CommonDataSource of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait CommonDataSource {
  @throws[java.sql.SQLException]
  def getLogWriter(): java.io.PrintWriter

  @throws[java.sql.SQLException]
  def setLogWriter(out: java.io.PrintWriter): Unit

  @throws[java.sql.SQLException]
  def setLoginTimeout(seconds: Int): Unit

  @throws[java.sql.SQLException]
  def getLoginTimeout(): Int

  @throws[java.sql.SQLFeatureNotSupportedException]
  def getParentLogger(): java.util.logging.Logger

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[java.sql.SQLException]
  def createShardingKeyBuilder(): java.sql.ShardingKeyBuilder =
    throw new java.sql.SQLFeatureNotSupportedException("createShardingKeyBuilder not implemented")
}
