/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util.internal

import org.postgresql.util.internal.Nullness.castNonNull

import java.io.IOException

/** A marker exception class to distinguish between "IOException when reading the data" and
  * "IOException when writing the data" when transferring data from one stream to another.
  */
class SourceStreamIOException(
    /** The number of bytes remaining to transfer to the destination stream. */
    private val bytesRemaining: Int,
    cause: IOException
) extends IOException(cause) {

  def getBytesRemaining(): Int = bytesRemaining

  override def getCause(): IOException = synchronized {
    castNonNull(super.getCause()).asInstanceOf[IOException]
  }
}
