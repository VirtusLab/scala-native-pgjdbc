/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.test.util

import java.io.{FilterOutputStream, IOException, OutputStream}
import java.util.Random

/** Output stream that randomly splits writes into smaller chunks and randomly flushes.
  *
  * Ported from pgjdbc's testkit org.postgresql.test.util.StrangeOutputStream.
  */
class StrangeOutputStream(os: OutputStream, seed: Long, flushProbability: Double)
    extends FilterOutputStream(os):
  private val rand = new Random() // generator of fun events
  private val oneByte = new Array[Byte](1)
  rand.setSeed(seed)

  @throws[IOException]
  override def write(b: Int): Unit =
    oneByte(0) = b.toByte
    out.write(oneByte)
    if rand.nextDouble() < flushProbability then flush()

  @throws[IOException]
  override def write(b: Array[Byte], off0: Int, len0: Int): Unit =
    var off = off0
    var len = len0
    while len > 0 do
      val maxWrite = rand.nextInt(len + 1)
      if maxWrite == 1 && rand.nextBoolean() then out.write(b(off).toInt)
      else out.write(b, off, maxWrite)
      off += maxWrite
      len -= maxWrite
      if rand.nextDouble() < flushProbability then flush()
