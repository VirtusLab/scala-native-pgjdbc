/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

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
  def getUserConfigRootDirectory(): String =
    if (isWindows()) {
      System.getenv("APPDATA") + File.separator + "postgresql"
    } else {
      System.getProperty("user.home")
    }
}
