/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.io.{IOException, InputStream}
import java.nio.file.{Files, Path}
import java.util.logging.{Level, Logger}

/** Deletes temporary file in case the user submits a large input stream, and
  * then abandons the statement.
  */
private[util] class TempFileHolder(private var tempFile: Path | Null)
    extends LazyCleaner.CleaningAction[IOException] {

  private var stream: InputStream | Null = null

  def getStream(): InputStream = {
    var s = stream
    if (s == null) {
      s = Files.newInputStream(tempFile.nn)
      stream = s
    }
    s
  }

  @throws[IOException]
  override def onClean(leak: Boolean): Unit = {
    if (leak) {
      TempFileHolder.LOGGER.log(
        Level.WARNING,
        GT.tr(
          "StreamWrapper leak detected StreamWrapper.close() was not called. "
        )
      )
    }
    val tf = tempFile
    if (tf != null) {
      tf.toFile.delete()
      tempFile = null
    }
    val s = stream
    if (s != null) {
      s.close()
      stream = null
    }
  }
}

private[util] object TempFileHolder {
  private val LOGGER = Logger.getLogger(classOf[StreamWrapper].getName)
}
