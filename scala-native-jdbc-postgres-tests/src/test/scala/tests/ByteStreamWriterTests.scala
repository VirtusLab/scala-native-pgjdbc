/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.util.{ByteBufferByteStreamWriter, ByteStreamWriter}

import java.io.IOException
import java.nio.ByteBuffer
import java.sql.{Connection, SQLException}
import java.util.Random

/** Ported from pgjdbc's org.postgresql.test.util.ByteStreamWriterTest (a BaseTest4 suite). */
class ByteStreamWriterTests extends munit.FunSuite:
  import ByteStreamWriterTests.*

  // pgjdbc: no timeout (JUnit has none by default). munit always applies one (30s default); 60s leaves room
  // for the 100/200 KB bytea round trips on Native.
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  // BaseTest4.setUp + createTempTable(con, "images", "img bytea"); BaseTest4.tearDown closes.
  private val fixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTempTable(c, "images", "img bytea")
      c
    ,
    teardown = c => TestUtil.closeDB(c)
  )

  private def insertStream(con: Connection, testData: ByteBuffer): Unit =
    insertStream(con, testData, null)

  private def insertStream(con: Connection, testData: ByteBuffer, lengthOverride: Integer | Null): Unit =
    insertStream(con, new TestByteBufferByteStreamWriter(testData, lengthOverride))

  private def insertStream(con: Connection, writer: ByteStreamWriter): Unit =
    val updatePS = con.prepareStatement(TestUtil.insertSQL("images", "img", "?"))
    try
      updatePS.setObject(1, writer)
      updatePS.executeUpdate()
    finally
      updatePS.close()

  private def validateContent(con: Connection, data: ByteBuffer): Unit =
    validateContent(con, data.array())

  private def validateContent(con: Connection, data: Array[Byte]): Unit =
    val selectPS = con.prepareStatement(TestUtil.selectSQL("images", "img"))
    try
      val rs = selectPS.executeQuery()
      try
        rs.next()
        val actualData = rs.getBytes(1)
        assert(java.util.Arrays.equals(data, actualData), "Sent and received data are not the same")
      finally
        rs.close()
    finally
      selectPS.close()

  fixture.test("testEmpty") { con =>
    val data = testData(0)
    insertStream(con, data)
    validateContent(con, data)
  }

  fixture.test("testLength2Kb") { con =>
    val data = testData(2 * 1024)
    insertStream(con, data)
    validateContent(con, data)
  }

  fixture.test("testLength37b") { con =>
    val data = testData(37)
    insertStream(con, data)
    validateContent(con, data)
  }

  fixture.test("testLength2KbReadOnly") { con =>
    val data = testData(2 * 1024)
    // Read-only buffer does not provide access to the array, so we test it separately
    insertStream(con, data.asReadOnlyBuffer())
    validateContent(con, data)
  }

  fixture.test("testTwoBuffers") { con =>
    val data = testData(20)
    val part1 = data.duplicate()
    part1.position(0)
    part1.limit(9)
    val part2 = data.duplicate()
    part2.position(part1.limit())
    part2.limit(data.limit())
    // Read-only buffer does not provide access to the array, so we test it separately
    insertStream(con, ByteStreamWriter.of(part1, part2))
    validateContent(con, data)
  }

  fixture.test("testThreeBuffersWithReadonly") { con =>
    val data = testData(20)
    val part1 = data.duplicate()
    part1.position(0)
    part1.limit(9)
    val part2 = data.duplicate()
    part2.position(part1.limit())
    part2.limit(15)
    val part3 = data.duplicate()
    part3.position(part2.limit())
    part3.limit(data.limit())
    // Read-only buffer does not provide access to the array, so we test it separately
    insertStream(con, ByteStreamWriter.of(part1, part2.asReadOnlyBuffer(), part3))
    validateContent(con, data)
  }

  fixture.test("testLength10Kb") { con =>
    val data = testData(10 * 1024)
    insertStream(con, data)
    validateContent(con, data)
  }

  fixture.test("testLength100Kb") { con =>
    val data = testData(100 * 1024)
    insertStream(con, data)
    validateContent(con, data)
  }

  fixture.test("testLength200Kb") { con =>
    val data = testData(200 * 1024)
    insertStream(con, data)
    validateContent(con, data)
  }

  fixture.test("testLengthGreaterThanContent") { con =>
    val data = testData(8)
    insertStream(con, data, 10)
    val expectedData = new Array[Byte](10)
    data.rewind()
    data.get(expectedData, 0, 8)
    // other two bytes are zeroed out, which the jvm does for us automatically
    validateContent(con, expectedData)
  }

  fixture.test("testLengthLessThanContent") { con =>
    val data = testData(8)
    try
      insertStream(con, data, 4)
      fail("did not throw exception when too much content")
    catch
      case e: SQLException =>
        val cause = e.getCause()
        assert(cause.isInstanceOf[IOException], "cause wan't an IOException")
        assertEquals(cause.getMessage(), "Attempt to write more than the specified 4 bytes", "Incorrect exception message")
  }

  fixture.test("testIOExceptionPassedThroughAsCause") { con =>
    val e = new IOException("oh no")
    try
      insertStream(con, new ExceptionThrowingByteStreamWriter(e))
      fail("did not throw exception when IOException thrown")
    catch
      case sqle: SQLException =>
        val cause = sqle.getCause()
        assertEquals(cause, e, "Incorrect exception cause")
  }

  fixture.test("testRuntimeExceptionPassedThroughAsIOException") { con =>
    val e = new RuntimeException("oh no")
    try
      insertStream(con, new ExceptionThrowingByteStreamWriter(e))
      fail("did not throw exception when RuntimeException thrown")
    catch
      case sqle: SQLException =>
        val cause = sqle.getCause()
        assert(cause.isInstanceOf[IOException], "cause wan't an IOException")
        assertEquals(cause.getMessage(), "Error writing bytes to stream", "Incorrect exception message")
        val nestedCause = cause.getCause()
        assertEquals(nestedCause, e, "Incorrect exception cause")
  }

object ByteStreamWriterTests:

  private def testData(size: Int): ByteBuffer =
    val data = ByteBuffer.allocate(size)
    val random = new Random(31459)
    while data.remaining() > 8 do
      data.putLong(random.nextLong())
    while data.remaining() > 0 do
      data.put((random.nextInt() % 256).toByte)
    data.rewind()
    data

  /** Allows testing where reported length doesn't match what the stream writer attempts */
  private class TestByteBufferByteStreamWriter(buf: ByteBuffer, lengthOverride: Integer | Null)
      extends ByteBufferByteStreamWriter(buf):
    override def getLength(): Int =
      if lengthOverride != null then lengthOverride.nn.intValue() else super.getLength()

  private class ExceptionThrowingByteStreamWriter(cause: Throwable) extends ByteStreamWriter:
    munit.Assertions.assert(cause.isInstanceOf[RuntimeException] || cause.isInstanceOf[IOException])

    override def getLength(): Int = 1

    @throws[IOException]
    override def writeTo(target: ByteStreamWriter.ByteStreamTarget): Unit =
      cause match
        case r: RuntimeException => throw r
        case io: IOException => throw io
        case _ => ()
