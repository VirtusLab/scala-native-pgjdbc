/*
 * Copyright 2025 Lorenzo Gabriele
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * Modified by VirtusLab in 2026. The changes are Copyright (c) 2026 VirtusLab,
 * SPDX-License-Identifier: Apache-2.0.
 */

package javax.sql

// Mirrors javax.sql.DataSource of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait DataSource extends CommonDataSource with java.sql.Wrapper {
  @throws[java.sql.SQLException]
  def getConnection(): java.sql.Connection

  @throws[java.sql.SQLException]
  def getConnection(username: String, password: String): java.sql.Connection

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
  def createConnectionBuilder(): java.sql.ConnectionBuilder =
    throw new java.sql.SQLFeatureNotSupportedException("createConnectionBuilder not implemented")
}
