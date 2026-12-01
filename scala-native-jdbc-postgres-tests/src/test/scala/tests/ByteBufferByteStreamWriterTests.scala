/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.util.{ByteBufferByteStreamWriter, ByteStreamWriter}

import java.io.{ByteArrayOutputStream, IOException, OutputStream}
import java.nio.ByteBuffer

/** Ported from pgjdbc's org.postgresql.test.util.ByteBufferByteStreamWriterTest. */
class ByteBufferByteStreamWriterTests extends munit.FunSuite:

  private class Fixture:
    val targetStream = new ByteArrayOutputStream()
    val data: Array[Byte] = Array[Byte](1, 2, 3, 4)
    val buffer: ByteBuffer = ByteBuffer.wrap(data)
    val writer = new ByteBufferByteStreamWriter(buffer)

  private val fixture = FunFixture[Fixture](setup = _ => new Fixture, teardown = _ => ())

  fixture.test("reportsLengthCorrectly") { f =>
    assertEquals(f.writer.getLength(), 4, "Incorrect length reported")
  }

  fixture.test("copiesDataCorrectly") { f =>
    f.writer.writeTo(target(f.targetStream))
    val written = f.targetStream.toByteArray()
    assert(java.util.Arrays.equals(f.data, written), "Incorrect data written to target stream")
  }

  fixture.test("propagatesException") { f =>
    val e = new IOException("oh no")
    val errorStream = new OutputStream:
      @throws[IOException]
      override def write(b: Int): Unit = throw e
    try
      f.writer.writeTo(target(errorStream))
      fail("No exception thrown")
    catch
      case caught: IOException =>
        assertEquals(caught, e,"Exception was thrown that wasn't the expected one")
  }

  private def target(stream: OutputStream): ByteStreamWriter.ByteStreamTarget =
    new ByteStreamWriter.ByteStreamTarget:
      override def getOutputStream(): OutputStream = stream
