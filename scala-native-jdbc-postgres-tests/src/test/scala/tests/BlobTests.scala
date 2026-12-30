/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{ByteArrayInputStream, InputStream, OutputStream}
import java.sql.{Blob, Clob, Connection, PreparedStatement, ResultSet, SQLException, Statement, Types}
import java.util.concurrent.ThreadLocalRandom

import javax.sql.rowset.serial.{SerialBlob, SerialClob}

import org.postgresql.PGConnection
import org.postgresql.core.ServerVersion
import org.postgresql.largeobject.{LargeObject, LargeObjectManager}

/**
 * Ported from pgjdbc's BlobTest.java.
 */
class BlobTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  private val TEST_FILE = "/test-file.xml"
  private val LOOP = 0          // LargeObject API using loop
  private val NATIVE_STREAM = 1 // LargeObject API using OutputStream

  // --- BeforeAll / AfterAll ---
  override def beforeAll(): Unit =
    val con = TestUtil.openDB()
    try
      TestUtil.createTable(con, "testblob", "id name,lo oid")
      con.setAutoCommit(false)
      val lom = con.asInstanceOf[PGConnection].getLargeObjectAPI()
      val oid = lom.createLO(LargeObjectManager.READWRITE)
      val blob = lom.open(oid)

      val buf = new Array[Byte](256)
      for i <- 0 until buf.length do
        buf(i) = i.toByte

      // Create a 1024-byte large object
      val iterations = 1024 / buf.length
      for _ <- 0 until iterations do
        blob.write(buf, 0, buf.length)

      assertEquals(blob.size(), 1024)
      blob.close()

      val pstmt = con.prepareStatement("INSERT INTO testblob(id, lo) VALUES(?,?)")
      pstmt.setString(1, "l1")
      pstmt.setLong(2, oid)
      pstmt.executeUpdate()
      pstmt.close()
      con.commit()
    finally
      con.close()

  override def afterAll(): Unit =
    val con = TestUtil.openDB()
    try
      val stmt = con.createStatement()
      try stmt.execute("SELECT lo_unlink(lo) FROM testblob where id = 'l1'")
      finally stmt.close()
    finally
      TestUtil.dropTable(con, "testblob")
      con.close()

  // --- Fixture: per-test connection with autocommit=false ---
  val blobFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      c.setAutoCommit(false)
      c
    ,
    teardown = c =>
      c.setAutoCommit(true)
      val stmt = c.createStatement()
      try
        stmt.execute("SELECT lo_unlink(lo) FROM testblob where id != 'l1'")
        stmt.execute("DELETE FROM testblob where id != 'l1'")
      finally
        stmt.close()
        TestUtil.closeDB(c)
  )

  // --- setNull ---
  blobFixture.test("setNull") { con =>
    val pstmt = con.prepareStatement("INSERT INTO testblob(lo) VALUES (?)")
    try
      pstmt.setBlob(1, null.asInstanceOf[Blob])
      pstmt.executeUpdate()

      pstmt.setNull(1, Types.BLOB)
      pstmt.executeUpdate()

      pstmt.setObject(1, null, Types.BLOB)
      pstmt.executeUpdate()

      pstmt.setClob(1, null.asInstanceOf[Clob])
      pstmt.executeUpdate()

      pstmt.setNull(1, Types.CLOB)
      pstmt.executeUpdate()

      pstmt.setObject(1, null, Types.CLOB)
      pstmt.executeUpdate()
    finally
      pstmt.close()
  }

  // --- set ---
  blobFixture.test("set") { con =>
    val stmt = con.createStatement()
    try
      stmt.execute("INSERT INTO testblob(id,lo) VALUES ('1', lo_creat(-1))")
      val rs = stmt.executeQuery("SELECT lo FROM testblob where id = '1'")
      assert(rs.next())

      val pstmt = con.prepareStatement("INSERT INTO testblob(id, lo) VALUES(?,?)")

      var blob = rs.getBlob(1)
      pstmt.setString(1, "setObjectTypeBlob")
      pstmt.setObject(2, blob, Types.BLOB)
      assertEquals(pstmt.executeUpdate(), 1)

      blob = rs.getBlob(1)
      pstmt.setString(1, "setObjectBlob")
      pstmt.setObject(2, blob)
      assertEquals(pstmt.executeUpdate(), 1)

      blob = rs.getBlob(1)
      pstmt.setString(1, "setBlob")
      pstmt.setBlob(2, blob)
      assertEquals(pstmt.executeUpdate(), 1)

      var clob = rs.getClob(1)
      pstmt.setString(1, "setObjectTypeClob")
      pstmt.setObject(2, clob, Types.CLOB)
      assertEquals(pstmt.executeUpdate(), 1)

      clob = rs.getClob(1)
      pstmt.setString(1, "setObjectClob")
      pstmt.setObject(2, clob)
      assertEquals(pstmt.executeUpdate(), 1)

      clob = rs.getClob(1)
      pstmt.setString(1, "setClob")
      pstmt.setClob(2, clob)
      assertEquals(pstmt.executeUpdate(), 1)
    finally
      stmt.close()
  }

  // --- setBlobMinusOneLengthAndGivenByteContents (parameterized) ---
  for length <- List(0, 1, 13, 123423) do
    blobFixture.test(s"setBlobMinusOneLengthAndGivenByteContents (length=$length)") { con =>
      val contents = new Array[Byte](length)
      ThreadLocalRandom.current().nextBytes(contents)
      val pstmt = con.prepareStatement("INSERT INTO testblob(id, lo) VALUES (?, ?)")
      try
        pstmt.setString(1, "setBlobNegativeLength")
        pstmt.setBlob(2, new SerialBlob(contents) {
          override def length(): Long = -1
        })
        pstmt.executeUpdate()
      finally
        pstmt.close()

      // Read back and compare
      val stmt = con.createStatement()
      try
        val rs = stmt.executeQuery("SELECT lo FROM testblob where id = 'setBlobNegativeLength'")
        assert(rs.next(), "rs.next()")

        val blob = rs.getBlob(1)
        assert(
          java.util.Arrays.equals(contents, blob.getBytes(1, contents.length)),
          "blob.getBytes(1, contents.length)"
        )
        assert(
          java.util.Arrays.equals(contents, blob.getBytes(1, contents.length * 2)),
          "blob.getBytes(1, contents.length * 2)"
        )
        assertEquals(blob.length(), contents.length.toLong, "blob.length()")
        rs.close()
      finally
        stmt.close()
        // Clean up for next parameterized iteration
        val cleanStmt = con.createStatement()
        try
          cleanStmt.execute("SELECT lo_unlink(lo) FROM testblob where id = 'setBlobNegativeLength'")
          cleanStmt.execute("DELETE FROM testblob where id = 'setBlobNegativeLength'")
        finally
          cleanStmt.close()
    }

  // --- setClobMinusOneLengthAndGivenByteContents (parameterized) ---
  for length <- List(0, 1, 13, 123423) do
    blobFixture.test(s"setClobMinusOneLengthAndGivenByteContents (length=$length)") { con =>
      val contents = new Array[Char](length)
      for i <- 0 until contents.length do
        contents(i) = ('a' + ThreadLocalRandom.current().nextInt(26)).toChar

      val pstmt = con.prepareStatement("INSERT INTO testblob(id, lo) VALUES (?, ?)")
      try
        pstmt.setString(1, "setClobNegativeLength")
        pstmt.setClob(2, new SerialClob(contents) {
          override def length(): Long = -1
        })
        pstmt.executeUpdate()
      finally
        pstmt.close()

      // Read back and compare
      val stmt = con.createStatement()
      try
        val rs = stmt.executeQuery("SELECT lo FROM testblob where id = 'setClobNegativeLength'")
        assert(rs.next(), "rs.next()")

        val clob = rs.getClob(1)
        val expected = new String(contents)
        assertEquals(
          clob.getSubString(1, contents.length),
          expected,
          "clob.getSubString(1, contents.length)"
        )
        assertEquals(
          clob.getSubString(1, contents.length * 2),
          expected,
          "clob.getSubString(1, contents.length * 2)"
        )
        assertEquals(clob.length(), contents.length.toLong, "clob.length()")
        rs.close()
      finally
        stmt.close()
        // Clean up for next parameterized iteration
        val cleanStmt = con.createStatement()
        try
          cleanStmt.execute("SELECT lo_unlink(lo) FROM testblob where id = 'setClobNegativeLength'")
          cleanStmt.execute("DELETE FROM testblob where id = 'setClobNegativeLength'")
        finally
          cleanStmt.close()
    }

  // --- uploadBlob_LOOP ---
  blobFixture.test("uploadBlob_LOOP") { con =>
    assert(uploadFile(con, TEST_FILE, LOOP) > 0)

    assert(compareBlobsLOAPI(con, TEST_FILE))
    assert(compareBlobs(con, TEST_FILE))
    assert(compareClobs(con, TEST_FILE))
  }

  // --- uploadBlob_NATIVE ---
  blobFixture.test("uploadBlob_NATIVE") { con =>
    assert(uploadFile(con, TEST_FILE, NATIVE_STREAM) > 0)

    assert(compareBlobs(con, TEST_FILE))
  }

  // --- markResetStream ---
  blobFixture.test("markResetStream") { con =>
    assert(uploadFile(con, TEST_FILE, NATIVE_STREAM) > 0)

    val stmt = con.createStatement()
    try
      val rs = stmt.executeQuery("SELECT lo FROM testblob where id = '/test-file.xml'")
      assert(rs.next())

      val lom = con.asInstanceOf[PGConnection].getLargeObjectAPI()
      val oid = rs.getLong(1)
      val blob = lom.open(oid)
      val bis = blob.getInputStream()

      assertEquals(bis.read(), '<'.toInt)
      bis.mark(4)
      assertEquals(bis.read(), '?'.toInt)
      assertEquals(bis.read(), 'x'.toInt)
      assertEquals(bis.read(), 'm'.toInt)
      assertEquals(bis.read(), 'l'.toInt)
      bis.reset()
      assertEquals(bis.read(), '?'.toInt)
      rs.close()
    finally
      stmt.close()
  }

  // --- getBytesOffset ---
  blobFixture.test("getBytesOffset") { con =>
    assert(uploadFile(con, TEST_FILE, NATIVE_STREAM) > 0)

    val stmt = con.createStatement()
    try
      val rs = stmt.executeQuery("SELECT lo FROM testblob where id = '/test-file.xml'")
      assert(rs.next())

      val lob = rs.getBlob(1)
      val data = lob.getBytes(2, 4)
      assertEquals(data.length, 4)
      assertEquals(data(0).toInt, '?'.toInt)
      assertEquals(data(1).toInt, 'x'.toInt)
      assertEquals(data(2).toInt, 'm'.toInt)
      assertEquals(data(3).toInt, 'l'.toInt)
      rs.close()
    finally
      stmt.close()
  }

  // --- multipleStreams ---
  blobFixture.test("multipleStreams") { con =>
    assert(uploadFile(con, TEST_FILE, NATIVE_STREAM) > 0)

    val stmt = con.createStatement()
    try
      val rs = stmt.executeQuery("SELECT lo FROM testblob where id = '/test-file.xml'")
      assert(rs.next())

      val lob = rs.getBlob(1)
      val data = new Array[Byte](2)

      var is = lob.getBinaryStream()
      assertEquals(is.read(data), data.length)
      assertEquals(data(0).toInt, '<'.toInt)
      assertEquals(data(1).toInt, '?'.toInt)
      is.close()

      is = lob.getBinaryStream()
      assertEquals(is.read(data), data.length)
      assertEquals(data(0).toInt, '<'.toInt)
      assertEquals(data(1).toInt, '?'.toInt)
      is.close()
      rs.close()
    finally
      stmt.close()
  }

  // --- parallelStreams ---
  blobFixture.test("parallelStreams") { con =>
    assert(uploadFile(con, TEST_FILE, NATIVE_STREAM) > 0)

    val stmt = con.createStatement()
    try
      val rs = stmt.executeQuery("SELECT lo FROM testblob where id = '/test-file.xml'")
      assert(rs.next())

      val lob = rs.getBlob(1)
      val is1 = lob.getBinaryStream()
      val is2 = lob.getBinaryStream()

      var done = false
      while !done do
        val i1 = is1.read()
        val i2 = is2.read()
        assertEquals(i1, i2)
        if i1 == -1 then done = true

      is1.close()
      is2.close()
      rs.close()
    finally
      stmt.close()
  }

  // --- largeLargeObject ---
  blobFixture.test("largeLargeObject") { con =>
    if !TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_3) then
      assume(false, "requires server >= 9.3")

    val stmt = con.createStatement()
    try
      stmt.execute("INSERT INTO testblob(id,lo) VALUES ('1', lo_creat(-1))")
      val rs = stmt.executeQuery("SELECT lo FROM testblob where id ='1'")
      assert(rs.next())

      val lob = rs.getBlob(1)
      val length = Integer.MAX_VALUE.toLong + 1024L
      lob.truncate(length)
      assertEquals(lob.length(), length)
      rs.close()
    finally
      stmt.close()
  }

  // --- largeObjectRead ---
  blobFixture.test("largeObjectRead") { con =>
    con.setAutoCommit(false)
    val lom = con.asInstanceOf[PGConnection].getLargeObjectAPI()
    val stmt = con.createStatement()
    try
      val rs = stmt.executeQuery("SELECT lo FROM testblob where id='l1'")
      assert(rs.next())

      val oid = rs.getLong(1)
      val lois = lom.open(oid).getInputStream()
      try
        // read half the data with read()
        for _ <- 0 until 512 do
          lois.read()
        val buf2 = new Array[Byte](512)
        lois.read(buf2, 0, 512)
      finally
        lois.close()
      rs.close()
    finally
      stmt.close()
    con.commit()
  }

  // --- largeObjectRead1 ---
  blobFixture.test("largeObjectRead1") { con =>
    con.setAutoCommit(false)
    val lom = con.asInstanceOf[PGConnection].getLargeObjectAPI()
    val stmt = con.createStatement()
    try
      val rs = stmt.executeQuery("SELECT lo FROM testblob where id='l1'")
      assert(rs.next())

      val oid = rs.getLong(1)
      val lois = lom.open(oid).getInputStream(512, 1024)
      try
        assertEquals(lois.read(), 0)
        val buf2 = new Array[Byte](1024)
        val bytesRead = lois.read(buf2, 0, buf2.length)
        assertEquals(bytesRead, 1023)
        assertEquals(buf2(0).toInt, 1)
      finally
        lois.close()
      rs.close()
    finally
      stmt.close()
    con.commit()
  }

  // --- JDBC4 tests (from org.postgresql.test.jdbc4.BlobTest) ---

  // Uses a separate fixture that creates/drops table per test (JDBC4 tests are self-contained)
  val jdbc4BlobFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTable(c, "testblob4", "id name,lo oid")
      c.setAutoCommit(false)
      c
    ,
    teardown = c =>
      c.setAutoCommit(true)
      try
        val stmt = c.createStatement()
        try stmt.execute("SELECT lo_unlink(lo) FROM testblob4")
        finally
          try stmt.close()
          catch case _: Exception => ()
      finally
        TestUtil.dropTable(c, "testblob4")
        TestUtil.closeDB(c)
  )

  jdbc4BlobFixture.test("setBlobWithStream") { conn =>
    val data = "Lorem ipsum dolor sit amet, consectetur adipiscing elit. Pellentesque bibendum dapibus varius."
      .getBytes("UTF-8")
    val insertPS = conn.prepareStatement(TestUtil.insertSQL("testblob4", "lo", "?"))
    try
      insertPS.setBlob(1, new ByteArrayInputStream(data))
      insertPS.executeUpdate()
    finally
      insertPS.close()

    val selectStmt = conn.createStatement()
    try
      val rs = selectStmt.executeQuery(TestUtil.selectSQL("testblob4", "lo"))
      assert(rs.next())

      val actualBlob = rs.getBlob(1)
      val actualBytes = actualBlob.getBytes(1, actualBlob.length().toInt)

      assert(java.util.Arrays.equals(data, actualBytes))
      rs.close()
    finally
      selectStmt.close()
  }

  jdbc4BlobFixture.test("setBlobWithStreamAndLength") { conn =>
    val fullData = "Lorem ipsum dolor sit amet, consectetur adipiscing elit. Suspendisse placerat tristique tellus, id tempus lectus."
      .getBytes("UTF-8")
    val data = "Lorem ipsum dolor sit amet, consectetur adipiscing elit."
      .getBytes("UTF-8")

    val insertPS = conn.prepareStatement(TestUtil.insertSQL("testblob4", "lo", "?"))
    try
      insertPS.setBlob(1, new ByteArrayInputStream(fullData), data.length.toLong)
      insertPS.executeUpdate()
    finally
      insertPS.close()

    val selectStmt = conn.createStatement()
    try
      val rs = selectStmt.executeQuery(TestUtil.selectSQL("testblob4", "lo"))
      assert(rs.next())

      val actualBlob = rs.getBlob(1)
      val actualBytes = actualBlob.getBytes(1, actualBlob.length().toInt)

      assert(java.util.Arrays.equals(data, actualBytes))
      rs.close()
    finally
      selectStmt.close()
  }

  jdbc4BlobFixture.test("getBinaryStreamWithBoundaries") { conn =>
    val data = "Cras vestibulum tellus eu sapien imperdiet ornare."
      .getBytes("UTF-8")
    val insertPS = conn.prepareStatement(TestUtil.insertSQL("testblob4", "lo", "?"))
    try
      insertPS.setBlob(1, new ByteArrayInputStream(data), data.length.toLong)
      insertPS.executeUpdate()
    finally
      insertPS.close()

    val selectStmt = conn.createStatement()
    try
      val rs = selectStmt.executeQuery(TestUtil.selectSQL("testblob4", "lo"))
      assert(rs.next())

      val actualData = new Array[Byte](10)
      val actualBlob = rs.getBlob(1)
      val stream = actualBlob.getBinaryStream(6, 10)
      try
        stream.read(actualData)
        assertEquals(stream.read(new Array[Byte](1)), -1, "Stream should be at end")
      finally
        stream.close()
      assertEquals(new String(actualData, "UTF-8"), "vestibulum")
      rs.close()
    finally
      selectStmt.close()
  }

  jdbc4BlobFixture.test("getBinaryStreamWithBoundaries2") { conn =>
    val data = "Cras vestibulum tellus eu sapien imperdiet ornare."
      .getBytes("UTF-8")

    val insertPS = conn.prepareStatement(TestUtil.insertSQL("testblob4", "lo", "?"))
    try
      insertPS.setBlob(1, new ByteArrayInputStream(data), data.length.toLong)
      insertPS.executeUpdate()
    finally
      insertPS.close()

    val selectStmt = conn.createStatement()
    try
      val rs = selectStmt.executeQuery(TestUtil.selectSQL("testblob4", "lo"))
      assert(rs.next())

      val actualData = new Array[Byte](9)
      val actualBlob = rs.getBlob(1)
      val stream = actualBlob.getBinaryStream(6, 10)
      try
        // read 9 bytes 1 at a time
        for i <- 0 until 9 do
          actualData(i) = stream.read().toByte
        // try to read past the end and make sure we get 1 byte
        assertEquals(stream.read(new Array[Byte](2)), 1, "There should be 1 byte left")
        // now read one more and we should get an EOF
        assertEquals(stream.read(new Array[Byte](1)), -1, "Stream should be at end")
      finally
        stream.close()
      assertEquals(new String(actualData, "UTF-8"), "vestibulu")
      rs.close()
    finally
      selectStmt.close()
  }

  jdbc4BlobFixture.test("free") { conn =>
    val stmt = conn.createStatement()
    try
      stmt.execute("INSERT INTO testblob4(lo) VALUES(lo_creat(-1))")
      val rs = stmt.executeQuery("SELECT lo FROM testblob4")
      assert(rs.next())

      val blob = rs.getBlob(1)
      blob.free()
      try
        blob.length()
        fail("Should have thrown an Exception because it was freed.")
      catch
        case _: SQLException => // expected
      rs.close()
    finally
      stmt.close()
  }

  // --- Helper methods ---

  private def uploadFile(con: Connection, file: String, method: Int): Long =
    val lom = con.asInstanceOf[PGConnection].getLargeObjectAPI()
    val fis = getClass().getResourceAsStream(file)
    val oid = lom.createLO(LargeObjectManager.READWRITE)
    val blob = lom.open(oid)

    method match
      case LOOP =>
        val buf = new Array[Byte](2048)
        var s = fis.read(buf, 0, buf.length)
        while s > 0 do
          blob.write(buf, 0, s)
          s = fis.read(buf, 0, buf.length)

      case NATIVE_STREAM =>
        val os = blob.getOutputStream()
        var s = fis.read()
        while s > -1 do
          os.write(s)
          s = fis.read()
        os.close()

      case _ =>
        fail("Unknown method in uploadFile")

    blob.close()
    fis.close()

    // Insert into the table
    val st = con.createStatement()
    st.executeUpdate(TestUtil.insertSQL("testblob", "id,lo", "'" + file + "'," + oid))
    con.commit()
    st.close()
    oid

  private def compareBlobsLOAPI(con: Connection, id: String): Boolean =
    var result = true
    val lom = con.asInstanceOf[PGConnection].getLargeObjectAPI()

    val st = con.createStatement()
    try
      val rs = st.executeQuery(TestUtil.selectSQL("testblob", "id,lo", "id = '" + id + "'"))
      assert(rs != null)

      while rs.next() do
        val file = rs.getString(1)
        val oid = rs.getLong(2)

        val fis = getClass().getResourceAsStream(file)
        val blob = lom.open(oid)
        val bis = blob.getInputStream()

        var f = fis.read()
        var b = bis.read()
        var c = 0
        while f >= 0 && b >= 0 && result do
          result = f == b
          f = fis.read()
          b = bis.read()
          c += 1

        result = result && f == -1 && b == -1

        if !result then
          fail("Large Object API Blob compare failed at " + c + " of " + blob.size())

        blob.close()
        fis.close()

      rs.close()
    finally
      st.close()
    result

  private def compareBlobs(con: Connection, id: String): Boolean =
    var result = true
    val st = con.createStatement()
    try
      val rs = st.executeQuery(TestUtil.selectSQL("testblob", "id,lo", "id = '" + id + "'"))
      assert(rs != null)

      while rs.next() do
        val file = rs.getString(1)
        val blob = rs.getBlob(2)

        val fis = getClass().getResourceAsStream(file)
        val bis = blob.getBinaryStream()

        var f = fis.read()
        var b = bis.read()
        var c = 0
        while f >= 0 && b >= 0 && result do
          result = f == b
          f = fis.read()
          b = bis.read()
          c += 1

        result = result && f == -1 && b == -1

        if !result then
          fail("JDBC API Blob compare failed at " + c + " of " + blob.length())

        bis.close()
        fis.close()

      rs.close()
    finally
      st.close()
    result

  private def compareClobs(con: Connection, id: String): Boolean =
    var result = true
    val st = con.createStatement()
    try
      val rs = st.executeQuery(TestUtil.selectSQL("testblob", "id,lo", "id = '" + id + "'"))
      assert(rs != null)

      while rs.next() do
        val file = rs.getString(1)
        val clob = rs.getClob(2)

        val fis = getClass().getResourceAsStream(file)
        val bis = clob.getAsciiStream()

        var f = fis.read()
        var b = bis.read()
        var c = 0
        while f >= 0 && b >= 0 && result do
          result = f == b
          f = fis.read()
          b = bis.read()
          c += 1

        result = result && f == -1 && b == -1

        if !result then
          fail("Clob compare failed at " + c + " of " + clob.length())

        bis.close()
        fis.close()

      rs.close()
    finally
      st.close()
    result

end BlobTests
