/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{InputStream, OutputStream}
import java.sql.{Blob, Connection, PreparedStatement, ResultSet, SQLException, Statement}

import org.postgresql.core.ServerVersion

/**
 * Ported from pgjdbc's Jdbc3BlobTest.java (jdbc3 package).
 */
class Jdbc3BlobTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val TABLE = "blobtest"
  private val INSERT = s"INSERT INTO $TABLE VALUES (1, lo_creat(-1))"
  private val SELECT = s"SELECT ID, DATA FROM $TABLE WHERE ID = 1"

  val connFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTable(c, TABLE, "ID INT PRIMARY KEY, DATA OID")
      c.setAutoCommit(false)
      c
    ,
    teardown = c =>
      c.setAutoCommit(true)
      try
        val stmt = c.createStatement()
        try stmt.execute(s"SELECT lo_unlink(DATA) FROM $TABLE")
        finally
          try stmt.close()
          catch case _: Exception => ()
      finally
        TestUtil.dropTable(c, TABLE)
        TestUtil.closeDB(c)
  )

  // --- Helper methods ---

  private def readWrite(conn: Connection, data: Array[Byte]): Unit =
    readWrite(conn, 1, data)

  private def readWrite(conn: Connection, offset: Int, data: Array[Byte]): Unit =
    var ps = conn.prepareStatement(INSERT)
    ps.executeUpdate()
    ps.close()

    ps = conn.prepareStatement(SELECT)
    var rs = ps.executeQuery()

    assert(rs.next())
    var b = rs.getBlob("DATA")
    b.setBytes(offset, data)

    rs.close()
    ps.close()

    ps = conn.prepareStatement(SELECT)
    rs = ps.executeQuery()

    assert(rs.next())
    b = rs.getBlob("DATA")
    val rspData = b.getBytes(offset, data.length)
    assertEquals(rspData.toSeq, data.toSeq, "Request should be the same as the response")

    rs.close()
    ps.close()

  private def readWriteStream(conn: Connection, data: Array[Byte]): Unit =
    readWriteStream(conn, 1, data)

  private def readWriteStream(conn: Connection, offset: Int, data: Array[Byte]): Unit =
    var ps = conn.prepareStatement(INSERT)
    ps.executeUpdate()
    ps.close()

    ps = conn.prepareStatement(SELECT)
    var rs = ps.executeQuery()

    assert(rs.next())
    var b = rs.getBlob("DATA")
    val out = b.setBinaryStream(offset)
    out.write(data)
    out.flush()
    out.close()

    rs.close()
    ps.close()

    ps = conn.prepareStatement(SELECT)
    rs = ps.executeQuery()

    assert(rs.next())
    b = rs.getBlob("DATA")
    val in = b.getBinaryStream()
    val rspData = new Array[Byte](data.length)
    in.skip(offset - 1)
    in.read(rspData)
    in.close()

    assertEquals(rspData.toSeq, data.toSeq, "Request should be the same as the response")

    rs.close()
    ps.close()

  // --- Tests ---

  connFixture.test("test1Byte") { conn =>
    val data = Array[Byte]('a'.toByte)
    readWrite(conn, data)
  }

  connFixture.test("manyBytes") { conn =>
    val data = "aaaaaaaaaa".getBytes()
    readWrite(conn, data)
  }

  connFixture.test("test1ByteOffset") { conn =>
    val data = Array[Byte]('a'.toByte)
    readWrite(conn, 10, data)
  }

  connFixture.test("manyBytesOffset") { conn =>
    val data = "aaaaaaaaaa".getBytes()
    readWrite(conn, 10, data)
  }

  connFixture.test("allBytes") { conn =>
    val data = new Array[Byte](256)
    for i <- 0 until data.length do
      data(i) = i.toByte
    readWrite(conn, data)
  }

  connFixture.test("truncate") { conn =>
    if !TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_3) then
      assume(false, "requires server >= 8.3")

    val data = new Array[Byte](100)
    for i <- 0 until data.length do
      data(i) = i.toByte
    readWrite(conn, data)

    val ps = conn.prepareStatement(SELECT)
    val rs = ps.executeQuery()

    assert(rs.next())
    val blob = rs.getBlob("DATA")

    assertEquals(blob.length(), 100L)

    blob.truncate(50)
    assertEquals(blob.length(), 50L)

    blob.truncate(150)
    assertEquals(blob.length(), 150L)

    val truncData = blob.getBytes(1, 200)
    assertEquals(truncData.length, 150)
    for i <- 0 until 50 do
      assertEquals(truncData(i), i.toByte)

    for i <- 50 until 150 do
      assertEquals(truncData(i), 0.toByte)

    rs.close()
    ps.close()
  }

  connFixture.test("test1ByteStream") { conn =>
    val data = Array[Byte]('a'.toByte)
    readWriteStream(conn, data)
  }

  connFixture.test("manyBytesStream") { conn =>
    val data = "aaaaaaaaaa".getBytes()
    readWriteStream(conn, data)
  }

  connFixture.test("test1ByteOffsetStream") { conn =>
    val data = Array[Byte]('a'.toByte)
    readWriteStream(conn, 10, data)
  }

  connFixture.test("manyBytesOffsetStream") { conn =>
    val data = "aaaaaaaaaa".getBytes()
    readWriteStream(conn, 10, data)
  }

  connFixture.test("allBytesStream") { conn =>
    val data = new Array[Byte](256)
    for i <- 0 until data.length do
      data(i) = i.toByte
    readWriteStream(conn, data)
  }

  connFixture.test("pattern") { conn =>
    val data = "abcdefghijklmnopqrstuvwxyz0123456789".getBytes()
    val pattern = "def".getBytes()

    var ps = conn.prepareStatement(INSERT)
    ps.executeUpdate()
    ps.close()

    ps = conn.prepareStatement(SELECT)
    var rs = ps.executeQuery()

    assert(rs.next())
    var b = rs.getBlob("DATA")
    b.setBytes(1, data)

    rs.close()
    ps.close()

    ps = conn.prepareStatement(SELECT)
    rs = ps.executeQuery()

    assert(rs.next())
    b = rs.getBlob("DATA")
    val position = b.position(pattern, 1)
    val rspData = b.getBytes(position, pattern.length)
    assertEquals(rspData.toSeq, pattern.toSeq, "Request should be the same as the response")

    rs.close()
    ps.close()
  }

end Jdbc3BlobTests
