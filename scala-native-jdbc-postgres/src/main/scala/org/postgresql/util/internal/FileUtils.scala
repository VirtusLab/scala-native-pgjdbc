/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util.internal

import java.io.{
  BufferedInputStream,
  File,
  FileInputStream,
  FileNotFoundException
}

object FileUtils {

  @throws[FileNotFoundException]
  def newBufferedInputStream(path: String): BufferedInputStream =
    new BufferedInputStream(new FileInputStream(path))

  @throws[FileNotFoundException]
  def newBufferedInputStream(file: File): BufferedInputStream =
    new BufferedInputStream(new FileInputStream(file))
}
