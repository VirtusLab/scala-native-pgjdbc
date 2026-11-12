/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
