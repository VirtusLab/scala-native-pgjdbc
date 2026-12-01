/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.util.OSUtil

import java.io.File

/** Ported from pgjdbc's util/OSUtilTest.java.
  *
  * pgjdbc stubs the environment and system properties with system-stubs (`@StubEnvironmentAndProperties`,
  * `Resources.with(new EnvironmentVariables(...), new SystemProperties(...)).execute(...)`), a JVM-only
  * library; [[SystemStubs.withEnvironmentAndProperties]] stands in for it on both platforms.
  */
class OSUtilTests extends munit.FunSuite:

  test("getUserConfigRootDirectory") {
    // windows
    SystemStubs.withEnvironmentAndProperties(
      Seq("APPDATA", "C:\\Users\\realuser\\AppData\\Roaming"),
      Seq("os.name", "Windows 10")
    ) {
      val result = OSUtil.getUserConfigRootDirectory()
      assertEquals(result, "C:\\Users\\realuser\\AppData\\Roaming" + File.separator + "postgresql")
    }
    // linux
    SystemStubs.withEnvironmentAndProperties(Seq(), Seq("os.name", "Linux", "user.home", "/home/realuser")) {
      val result = OSUtil.getUserConfigRootDirectory()
      assertEquals(result, "/home/realuser")
    }
  }

end OSUtilTests
