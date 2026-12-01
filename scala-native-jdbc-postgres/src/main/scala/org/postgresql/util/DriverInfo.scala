/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

object DriverInfo {
  val DRIVER_NAME: String = "PostgreSQL JDBC Driver"
  val DRIVER_SHORT_NAME: String = "PgJDBC"
  val DRIVER_VERSION: String = "42.7.10"
  val DRIVER_FULL_NAME: String = DRIVER_NAME + " " + DRIVER_VERSION

  val MAJOR_VERSION: Int = 42
  val MINOR_VERSION: Int = 7
  val PATCH_VERSION: Int = 10

  val JDBC_VERSION: String = "4.2"
  val JDBC_MAJOR_VERSION: Int = JDBC_VERSION.charAt(0) - '0'
  val JDBC_MINOR_VERSION: Int = JDBC_VERSION.charAt(2) - '0'
}
