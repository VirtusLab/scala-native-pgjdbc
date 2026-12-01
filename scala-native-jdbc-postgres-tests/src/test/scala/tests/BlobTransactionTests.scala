/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{IOException, InputStream}
import java.sql.{Blob, Connection, PreparedStatement, ResultSet, SQLException, Statement, Types}
import java.util.Arrays

import javax.sql.rowset.serial.SerialBlob

/**
 * Ported from pgjdbc's BlobTransactionTest.java.
 * Tests that oid/lob are accessible in concurrent connections, in presence of the lo_manage trigger.
 * Requires the lo module accessible in $libdir.
 */
class BlobTransactionTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  private var con: Connection = _
  private var con2: Connection = _

  override def beforeEach(context: BeforeEach): Unit =
    con = TestUtil.openDB()
    con.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE)
    con2 = TestUtil.openDB()
    con2.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE)

    TestUtil.createTable(con, "testblob", "id name,lo oid")

    // Create the lo_manage function and trigger
    val privilegedCon = TestUtil.openPrivilegedDB()
    try
      val st = privilegedCon.createStatement()
      try
        st.executeUpdate(
          "CREATE OR REPLACE FUNCTION lo_manage() RETURNS pg_catalog.trigger AS '$libdir/lo' LANGUAGE C")
      finally
        st.close()

      val st2 = privilegedCon.createStatement()
      try
        st2.executeUpdate(
          "CREATE TRIGGER testblob_lomanage BEFORE UPDATE OR DELETE ON testblob FOR EACH ROW EXECUTE PROCEDURE lo_manage(lo)")
      finally
        st2.close()
    finally
      TestUtil.closeDB(privilegedCon)

    con.setAutoCommit(false)
    con2.setAutoCommit(false)

  override def afterEach(context: AfterEach): Unit =
    TestUtil.closeDB(con2)

    con.setAutoCommit(true)
    try
      val stmt = con.createStatement()
      try
        stmt.execute("SELECT lo_unlink(lo) FROM testblob")
      finally
        try stmt.close()
        catch case _: Exception => ()
    finally
      TestUtil.dropTable(con, "testblob")
      TestUtil.closeDB(con)

  private def randomData(): Array[Byte] =
    val data = new Array[Byte](64 * 1024 * 8)
    for i <- data.indices do
      data(i) = (Math.random() * 256).toByte
    data

  private def readInputStream(is: InputStream): Array[Byte] =
    var result = new Array[Byte](1024)
    var readPos = 0
    var d = is.read()
    while d != -1 do
      if readPos == result.length then
        result = Arrays.copyOf(result, result.length * 2)
      result(readPos) = d.toByte
      readPos += 1
      d = is.read()
    Arrays.copyOf(result, readPos)

  test("concurrentReplace") {
    val pstmt = con.prepareStatement("INSERT INTO testblob(id, lo) VALUES(?,?)")

    val initialData = randomData()

    pstmt.setString(1, "testConcurrentReplace")
    pstmt.setObject(2, new SerialBlob(initialData), Types.BLOB)
    assertEquals(pstmt.executeUpdate(), 1)

    con.commit()

    con2.rollback()

    // con2 access the blob
    val pstmt2 = con2.prepareStatement("SELECT lo FROM testblob WHERE id=?")
    pstmt2.setString(1, "testConcurrentReplace")
    val rs2 = pstmt2.executeQuery()
    assert(rs2.next())

    // con replace the blob
    val newData = randomData()
    val updatePstmt = con.prepareStatement("UPDATE testblob SET lo=? where id=?")
    updatePstmt.setObject(1, new SerialBlob(newData), Types.BLOB)
    updatePstmt.setString(2, "testConcurrentReplace")
    assertEquals(updatePstmt.executeUpdate(), 1)

    // con2 read the blob content
    var initContentBlob = rs2.getBlob(1)
    var initialContentReRead = readInputStream(initContentBlob.getBinaryStream())
    assertEquals(initialContentReRead.length, initialData.length)
    for i <- initialContentReRead.indices do
      assertEquals(initialContentReRead(i), initialData(i))

    con2.rollback()
    val pstmt2b = con2.prepareStatement("SELECT lo FROM testblob WHERE id=?")
    pstmt2b.setString(1, "testConcurrentReplace")
    val rs2b = pstmt2b.executeQuery()
    assert(rs2b.next())

    // con commit
    con.commit()

    initContentBlob = rs2b.getBlob(1)
    initialContentReRead = readInputStream(initContentBlob.getBinaryStream())
    assertEquals(initialContentReRead.length, initialData.length)
    for i <- initialContentReRead.indices do
      assertEquals(initialContentReRead(i), initialData(i))

    con2.commit()
  }

end BlobTransactionTests
