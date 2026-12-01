/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.test.util

import java.io.{FilterInputStream, InputStream}
import java.util.Random

/** {@link InputStream} implementation that reads less data than is provided in the destination
  * array. This allows to stress test {@link org.postgresql.copy.CopyManager} or other consumers.
  *
  * Ported from pgjdbc's testkit org.postgresql.test.util.StrangeInputStream.
  */
class StrangeInputStream(seed: Long, is: InputStream) extends FilterInputStream(is):
  private val rand = new Random() // generator of fun events
  rand.setSeed(seed)

  override def read(b: Array[Byte]): Int =
    if rand.nextInt(10) > 4 then
      // Test read(byte[]) implementation
      return super.read(b)
    // Test teared reads
    val maxRead = rand.nextInt(b.length + 1)
    read(b, 0, maxRead)

  override def read(b: Array[Byte], off0: Int, len0: Int): Int =
    if len0 > 0 && rand.nextInt(10) > 7 then
      val next = super.read()
      if next == -1 then
        return -1
      b(off0) = next.toByte
      return 1
    var off = off0
    var len = len0
    var n = 0
    while len > 0 do
      val maxRead = rand.nextInt(len + 1)
      val read = super.read(b, off, maxRead)
      if read == -1 then
        return if n == 0 then -1 else n
      n += read
      off += read
      len -= read
    n

  override def skip(n: Long): Long =
    val maxSkip = rand.nextLong() % (n + 1)
    super.skip(maxSkip)

  override def available(): Int =
    val available = super.available()
    rand.nextInt(available + 1)
