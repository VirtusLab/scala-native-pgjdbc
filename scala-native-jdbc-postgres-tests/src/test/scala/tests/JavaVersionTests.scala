/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.core.JavaVersion

/**
 * Ported from pgjdbc's JavaVersionTest.java.
 */
class JavaVersionTests extends munit.FunSuite:

  test("getRuntimeVersion") {
    val currentVersion = System.getProperty("java.version")
    val msg = s"java.version = $currentVersion, JavaVersion.getRuntimeVersion() = ${JavaVersion.getRuntimeVersion()}"
    println(msg)
    if currentVersion.startsWith("1.8") then
      assertEquals(JavaVersion.v1_8, JavaVersion.getRuntimeVersion(), msg)
  }

end JavaVersionTests
