/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

enum JavaVersion extends java.lang.Enum[JavaVersion] {
  case v1_8
  case other
}

object JavaVersion {
  private val RUNTIME_VERSION: JavaVersion = from(
    System.getProperty("java.version")
  )

  def getRuntimeVersion(): JavaVersion = RUNTIME_VERSION

  def from(version: String): JavaVersion = {
    if (version.startsWith("1.8")) v1_8
    else other
  }
}
