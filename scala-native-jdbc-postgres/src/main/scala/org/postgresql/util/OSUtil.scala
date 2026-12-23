/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.virtuslab.jdbc.postgres.internal.Environment

import java.io.File
import java.util.Locale

/** Operating system specifics
  */
object OSUtil {

  /** @return
    *   true if OS is windows
    */
  def isWindows(): Boolean =
    System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("windows")

  /** @return
    *   OS specific root directory for user specific configurations
    */
  def getUserConfigRootDirectory(): String = getUserConfigRootDirectory(Environment.system)

  /** Not in pgjdbc: `getUserConfigRootDirectory()` reading `APPDATA` from `env`, so tests can pass their
    * own environment instead of changing the process's (see Environment for why).
    */
  def getUserConfigRootDirectory(env: Environment): String =
    if (isWindows()) {
      env.getenv("APPDATA") + File.separator + "postgresql"
    } else {
      System.getProperty("user.home")
    }
}
