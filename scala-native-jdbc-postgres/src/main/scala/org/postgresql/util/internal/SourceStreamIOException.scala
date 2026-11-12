/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util.internal

import java.io.IOException

class SourceStreamIOException(
    private val bytesRemaining: Int,
    cause: IOException
) extends IOException(cause) {

  def getBytesRemaining(): Int = bytesRemaining

  override def getCause(): IOException =
    super.getCause().asInstanceOf[IOException]
}
