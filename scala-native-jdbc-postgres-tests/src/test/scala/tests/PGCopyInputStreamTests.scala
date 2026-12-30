/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{ByteArrayOutputStream, IOException}
import java.nio.charset.StandardCharsets
import java.sql.{Connection, SQLException}

import org.postgresql.PGConnection
import org.postgresql.copy.PGCopyInputStream

class PGCopyInputStreamTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val NumTestRows = 4
  /**
   * COPY .. TO STDOUT terminates each row of data with a LF regardless of platform so the size of
   * each output row will always be two, one byte for the character and one for the LF.
   */
  private val CopyRowSize = 2 // One character plus newline
  private val CopyDataSize = NumTestRows * CopyRowSize
  private val CopySql = s"COPY (SELECT i FROM generate_series(0, ${NumTestRows - 1}) i) TO STDOUT"

  val fixture: FunFixture[Connection] =
    FunFixture[Connection](
      setup = { _ =>
        TestUtil.openDB()
      },
      teardown = { con =>
        TestUtil.closeDB(con)
      }
    )

  private def readFully(in: PGCopyInputStream, size: Int): List[Array[Byte]] =
    val chunks = scala.collection.mutable.ListBuffer[Array[Byte]]()
    var continue = true
    while continue do
      val buf = new Array[Byte](size)
      if in.read(buf) <= 0 then
        continue = false
      else
        chunks += buf
    chunks.toList

  private def readFromCopyFully(in: PGCopyInputStream): List[Array[Byte]] =
    val chunks = scala.collection.mutable.ListBuffer[Array[Byte]]()
    var buf = in.readFromCopy()
    while buf != null do
      chunks += buf
      buf = in.readFromCopy()
    chunks.toList

  private def chunksToString(chunks: List[Array[Byte]]): String =
    val out = new ByteArrayOutputStream()
    chunks.foreach(chunk => out.write(chunk, 0, chunk.length))
    new String(out.toByteArray, StandardCharsets.UTF_8)

  fixture.test("readBytesCorrectlyHandlesEof") { con =>
    val pgConn = con.unwrap(classOf[PGConnection])
    val in = new PGCopyInputStream(pgConn, CopySql)
    try
      // large enough to read everything on the next step
      val buf = new Array[Byte](CopyDataSize + 100)
      assertEquals(in.read(buf), CopyDataSize, "First read should get the entire table into the byte array")
      assertEquals(in.read(buf), -1, "Subsequent read should return -1 to indicate stream is finished")
    finally
      in.close()
  }

  fixture.test("readBytesCorrectlyReadsDataInChunks") { con =>
    val pgConn = con.unwrap(classOf[PGConnection])
    val in = new PGCopyInputStream(pgConn, CopySql)
    try
      // Read in row sized chunks
      val chunks = readFully(in, CopyRowSize)
      assertEquals(chunks.size, NumTestRows, "Should read one chunk per row")
      assertEquals(chunksToString(chunks), "0\n1\n2\n3\n", "Entire table should have be read")
    finally
      in.close()
  }

  fixture.test("copyAPI") { con =>
    val pgConn = con.unwrap(classOf[PGConnection])
    val in = new PGCopyInputStream(pgConn, CopySql)
    try
      val chunks = readFromCopyFully(in)
      assertEquals(chunks.size, NumTestRows, "Should read one chunk per row")
      assertEquals(chunksToString(chunks), "0\n1\n2\n3\n", "Entire table should have be read")
    finally
      in.close()
  }

  fixture.test("mixedAPI") { con =>
    val pgConn = con.unwrap(classOf[PGConnection])
    val in = new PGCopyInputStream(pgConn, CopySql)
    try
      // First read using java.io.InputStream API
      val firstChar = new Array[Byte](1)
      in.read(firstChar)
      assertEquals(firstChar.toSeq, "0".getBytes().toSeq, "IO API should read first character")

      // Read remainder of first row using CopyOut API
      assertEquals(in.readFromCopy().toSeq, "\n".getBytes().toSeq, "readFromCopy() should return remainder of first row")

      // Then read the rest using CopyOut API
      val chunks = readFromCopyFully(in)
      assertEquals(chunks.size, NumTestRows - 1, "Should read one chunk per row")
      assertEquals(chunksToString(chunks), "1\n2\n3\n", "Rest of table should have be read")
    finally
      in.close()
  }
