/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util.internal

import org.postgresql.test.util.StrangeOutputStream

import java.io.{ByteArrayOutputStream, FilterOutputStream, IOException, OutputStream}
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.{Arrays, Random}
import java.util.concurrent.ThreadLocalRandom

/** Ported from pgjdbc's org.postgresql.util.internal.PgBufferedOutputStreamTest.
  *
  * The JUnit @Nested classes (SingleByteTests, Int2Tests, Int4Tests, ZeroTests) become test-name
  * prefixes; parameterized cases get one munit test each.
  */
class PgBufferedOutputStreamTests extends munit.FunSuite:
  import PgBufferedOutputStreamTests.*

  // pgjdbc: no per-test timeout (JUnit has none by default). munit's default is 30 s; this only
  // raises the ceiling as headroom for writeAndCompare (a 5 s loop over 1 MiB writes) on slow
  // Native/debug builds. It changes no assertion.
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  // JUnit assertAll: run every check, report all failures together. munit has no assertAll, so
  // this is a minimal equivalent (the first failure is thrown, the others attached as suppressed).
  // pgjdbc's lazy `() -> "message"` suppliers become plain strings below: munit's clue parameter
  // is by-name, so they are still only built on failure.
  private def assertAll(checks: (() => Unit)*): Unit =
    val failures = checks.flatMap { c =>
      try
        c()
        None
      catch case t: Throwable => Some(t)
    }
    if failures.nonEmpty then
      val first = failures.head
      failures.tail.foreach(first.addSuppressed)
      throw first

  // @Nested class SingleByteTests

  test("SingleByteTests.writeOneByteDoesNotThrow") {
    val baos: OutputStream = new ByteArrayOutputStream()
    val buf = new PgBufferedOutputStream(baos, 1024)
    for i <- 0 until 1024 * 20 do
      buf.write(i & 0xff)
  }

  test("SingleByteTests.bufferFlushedOnlyWhenFull") {
    val dst = new AssertBufferedWrites(new ByteArrayOutputStream())
    val bufferSize = 128
    val out = new PgBufferedOutputStream(dst, bufferSize)
    for i <- 0 until bufferSize * 2 do
      if i > 0 && (i % bufferSize) == 0 then dst.allowWrites(bufferSize)
      else dst.forbidWrites("Data must be buffered")
      out.write(i & 0xff)
  }

  // @Nested class Int2Tests

  test("Int2Tests.writeInt2ByteDoesNotThrow") {
    val baos: OutputStream = new ByteArrayOutputStream()
    val buf = new PgBufferedOutputStream(baos, 1024)
    for i <- 0 until 1024 * 20 do
      buf.writeInt2(i)
  }

  for offset <- Seq(0, 1) do
    test(s"Int2Tests.bufferFlushedOnlyWhenFull(offset=$offset)") {
      val dst = new AssertBufferedWrites(new ByteArrayOutputStream())
      val bufferSize = 128
      val out = new PgBufferedOutputStream(dst, bufferSize)
      var bufferPosition = offset
      out.writeZeros(offset)
      for i <- 0 until bufferSize * 2 do
        if bufferSize - bufferPosition < 2 then
          dst.allowWrites(bufferPosition)
          bufferPosition = 0
        else dst.forbidWrites("Data must be buffered")
        out.writeInt2(i & 0xffff)
        bufferPosition += 2
    }

  // @Nested class Int4Tests

  test("Int4Tests.writeInt4ByteDoesNotThrow") {
    val baos: OutputStream = new ByteArrayOutputStream()
    val buf = new PgBufferedOutputStream(baos, 1024)
    for i <- 0 until 1024 * 20 do
      buf.writeInt4(i)
  }

  for offset <- Seq(0, 1, 2, 3) do
    test(s"Int4Tests.bufferFlushedOnlyWhenFull(offset=$offset)") {
      val dst = new AssertBufferedWrites(new ByteArrayOutputStream())
      val bufferSize = 128
      val out = new PgBufferedOutputStream(dst, bufferSize)
      var bufferPosition = offset
      out.writeZeros(offset)
      for i <- 0 until bufferSize * 2 do
        if bufferSize - bufferPosition < 4 then
          dst.allowWrites(bufferPosition)
          bufferPosition = 0
        else dst.forbidWrites("Data must be buffered")
        out.writeInt4(i & 0xffff)
        bufferPosition += 4
    }

  // @Nested class ZeroTests

  // The index in the name keeps test names unique: zerosOffsetAndNumber repeats some pairs (pgjdbc
  // lists ZEROS_BUFFER_SIZE - 1 and ZEROS_BUFFER_SIZE * 2 - 1 twice; JUnit numbers invocations).
  for ((offset, numZeros), idx) <- zerosOffsetAndNumber().zipWithIndex do
    test(s"ZeroTests.bufferFlushedOnlyWhenFull[$idx](offset=$offset, numZeros=$numZeros)") {
      val dst = new AssertBufferedWrites(new ByteArrayOutputStream())
      val bufferSize = ZEROS_BUFFER_SIZE
      val out = new PgBufferedOutputStream(dst, bufferSize)

      if offset < bufferSize then
        dst.forbidWrites("Writing less data than the buffer size should not cause flushes")
      else dst.allowWrites(bufferSize)
      out.writeZeros(offset)
      if numZeros + offset >= bufferSize then dst.allowWrites(bufferSize)
      out.writeZeros(numZeros)
      dst.allowWrites((numZeros + offset) % bufferSize)
      out.flush()
    }

  for ((offset, numZeros), idx) <- zerosOffsetAndNumber().zipWithIndex do
    test(s"ZeroTests.writesZeros[$idx](offset=$offset, numZeros=$numZeros)") {
      val baos = new ByteArrayOutputStream()
      val bufferSize = ZEROS_BUFFER_SIZE
      val out = new PgBufferedOutputStream(baos, bufferSize)
      // Fill the buffer with non-zero values
      for i <- 0 until bufferSize do
        out.write(0xff)
      // Shift the offset within the buffer
      for i <- 0 until offset do
        out.write(0xfe)
      out.writeZeros(numZeros)
      out.write(0xca)
      out.flush()
      val res = baos.toByteArray()
      assertAll(
        () =>
          assertEquals(res.length, bufferSize + offset + numZeros + 1,
            "Result should have "
              + bufferSize + " 0xff prefix bytes, "
              + offset + " 0xfe offset bytes, "
              + numZeros + " 0x00 zero bytes"
              + ", and the final 0xca"
              + ", result: " + Arrays.toString(res)),
        () =>
          for i <- 0 until bufferSize do
            val pos = i
            assertEquals(
              res(pos) & 0xff, 0xff,
              "bytes [0.." + bufferSize + ") should be 0xff as they were written"
                + " with single-byte write(0xff) calls to fill the buffer"
                + ", mismatch at position " + pos
                + ", result: " + Arrays.toString(res))
        ,
        () =>
          for i <- 0 until offset do
            val pos = bufferSize + i
            assertEquals(
              res(pos) & 0xff, 0xfe,
              "bytes [" + bufferSize + ".." + (bufferSize + offset) + ")"
                + " should be 0xfe as they were written"
                + " with single-byte write(0xfe) calls to shift the buffer position"
                + ", mismatch at position " + pos
                + ", result: " + Arrays.toString(res))
        ,
        () =>
          for i <- 0 until numZeros do
            val pos = bufferSize + offset + i
            assertEquals(
              res(pos) & 0xff, 0,
              "bytes [" + (bufferSize + offset) + ".." + (bufferSize + offset + numZeros) + ")"
                + " should be 0xff as they were written"
                + " with writeZeros(len)"
                + ", mismatch at position " + pos
                + ", result: " + Arrays.toString(res))
        ,
        () =>
          assertEquals(
            res(bufferSize + offset + numZeros) & 0xff, 0xca,
            "the last byte should be 0xca as it was written with write(0xca)"
              + " as a terminator char"
              + ", result: " + Arrays.toString(res))
      )
    }

  test("writeAndCompare") {
    val data = new Array[Byte](1024 * 1024)
    // Use the same data every time for easier debugging
    new Random(0).nextBytes(data)
    val deadline = Instant.now().plus(5, ChronoUnit.SECONDS)
    while Instant.now().isBefore(deadline) do
      writeAndCompareOne(ThreadLocalRandom.current().nextLong(), data)
  }

  @throws[IOException]
  private def writeAndCompareOne(seed: Long, data: Array[Byte]): Unit =
    try
      val baos = new ByteArrayOutputStream()
      val rnd = new Random(seed)
      val bufferSize = rnd.nextInt(16 * 1024) + 1
      val writeSize = rnd.nextInt(data.length + 1)
      val buffered = new PgBufferedOutputStream(baos, bufferSize)
      val out = new StrangeOutputStream(buffered, seed, 0.1)
      out.write(data, 0, writeSize)
      out.flush()
      val result = baos.toByteArray()
      assertEquals(
        result.length,
        writeSize,
        "The number of bytes produced by PgBufferedOutputStream should match the number"
          + " of the written bytes"
      )
      for i <- 0 until writeSize do
        val pos = i
        assertEquals(
          result(i),
          data(i),
          "The result of PgBufferedOutputStream should match the input data. "
            + "Mismatch detected at position " + pos + " of " + writeSize
        )
    catch
      case t: Throwable =>
        val message = "Test seed is " + seed
        t.addSuppressed(new Throwable(message) {
          override def fillInStackTrace(): Throwable = this
        })
        throw t

object PgBufferedOutputStreamTests:

  class AssertBufferedWrites(out0: OutputStream) extends FilterOutputStream(out0):
    private var writesForbidden: String | Null = null
    var position: Int = 0
    private var expectedWriteSize: Int = 0

    @throws[IOException]
    override def write(b: Int): Unit =
      throw new IllegalArgumentException("Unexpected write(" + b + ")")

    def forbidWrites(message: String): Unit =
      writesForbidden = message

    @throws[IOException]
    override def write(b: Array[Byte]): Unit =
      assertWritesAllowed(b.length)
      write(b, 0, b.length)

    @throws[IOException]
    override def write(b: Array[Byte], off: Int, len: Int): Unit =
      assertWritesAllowed(len)
      munit.Assertions.assertEquals(len, expectedWriteSize, "write size")
      out.write(b, off, len)
      position += len

    private def assertWritesAllowed(len: Int): Unit =
      if len == 0 then munit.Assertions.fail("Zero-length writes are not allowed")
      if writesForbidden != null then
        throw new IllegalStateException(
          "Writes are forbidden: " + writesForbidden
            + ", got write of " + len + " bytes"
            + " at position " + position)

    def allowWrites(size: Int): Unit =
      this.expectedWriteSize = size
      writesForbidden = null

  private val ZEROS_BUFFER_SIZE = 16

  def zerosOffsetAndNumber(): Seq[(Int, Int)] =
    for
      offset <- Seq(
        0, 1, 2, 3,
        ZEROS_BUFFER_SIZE - 3, ZEROS_BUFFER_SIZE - 2, ZEROS_BUFFER_SIZE - 1,
        ZEROS_BUFFER_SIZE,
        ZEROS_BUFFER_SIZE + 1, ZEROS_BUFFER_SIZE + 2, ZEROS_BUFFER_SIZE + 3)
      numZeros <- Seq(
        1, 2, 3,
        ZEROS_BUFFER_SIZE - 2, ZEROS_BUFFER_SIZE - 1, ZEROS_BUFFER_SIZE - 1,
        ZEROS_BUFFER_SIZE,
        ZEROS_BUFFER_SIZE + 1, ZEROS_BUFFER_SIZE + 2, ZEROS_BUFFER_SIZE + 3,
        ZEROS_BUFFER_SIZE * 2 - 2, ZEROS_BUFFER_SIZE * 2 - 1, ZEROS_BUFFER_SIZE * 2 - 1,
        ZEROS_BUFFER_SIZE * 2,
        ZEROS_BUFFER_SIZE * 2 + 1, ZEROS_BUFFER_SIZE * 2 + 2, ZEROS_BUFFER_SIZE * 2 + 3)
    yield (offset, numZeros)
