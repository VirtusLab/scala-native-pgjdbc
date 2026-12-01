/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.*
import java.nio.ByteBuffer
import java.sql.{Connection, ResultSet, SQLException}
import java.util.Locale

import org.postgresql.PGConnection
import org.postgresql.copy.{CopyIn, CopyManager, CopyOut, PGCopyOutputStream}
import org.postgresql.core.ServerVersion
import org.postgresql.util.{ByteBufferByteStreamWriter, PSQLState}

class CopyTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  // 0's required to match DB output for numeric(5,2)
  private val origData = Array(
    "First Row\t1\t1.10\n",
    "Second Row\t2\t-22.20\n",
    "\\N\t\\N\t\\N\n",
    "\t4\t444.40\n"
  )
  private val dataRows = origData.length

  private def getData(data: Array[String]): Array[Byte] =
    val buf = new ByteArrayOutputStream()
    val ps = new PrintStream(buf)
    for d <- data do ps.print(d)
    buf.toByteArray

  private def getCount(con: Connection): Int =
    val stmt = con.createStatement()
    val rs = stmt.executeQuery("SELECT count(*) FROM copytest")
    rs.next()
    val result = rs.getInt(1)
    rs.close()
    result

  private def doCopyInByRow(con: Connection, copyAPI: CopyManager): Unit =
    val sql = "COPY copytest FROM STDIN"
    val cp = copyAPI.copyIn(sql)
    for d <- origData do
      val buf = d.getBytes()
      cp.writeToCopy(buf, 0, buf.length)
    cp.endCopy()

  val copyFixture: FunFixture[(Connection, CopyManager, String)] =
    FunFixture[(Connection, CopyManager, String)](
      setup = { _ =>
        val con = TestUtil.openDB()
        TestUtil.createTempTable(con, "copytest", "stringvalue text, intvalue int, numvalue numeric(5,2)")
        val copyAPI = con.unwrap(classOf[PGConnection]).getCopyAPI()
        val copyParams =
          if TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0) then "(FORMAT CSV, HEADER false)"
          else "CSV"
        (con, copyAPI, copyParams)
      },
      teardown = { case (con, _, _) =>
        TestUtil.closeDB(con)
        // one of the tests will render the existing connection broken,
        // so we need to drop the table on a fresh one.
        val con2 = TestUtil.openDB()
        try TestUtil.dropTable(con2, "copytest")
        finally con2.close()
      }
    )

  copyFixture.test("copyInByRow") { case (con, copyAPI, _) =>
    val sql = "COPY copytest FROM STDIN"
    val cp = copyAPI.copyIn(sql)
    for d <- origData do
      val buf = d.getBytes()
      cp.writeToCopy(buf, 0, buf.length)

    val count1 = cp.endCopy()
    val count2 = cp.getHandledRowCount()
    assertEquals(count1, dataRows.toLong)
    assertEquals(count2, dataRows.toLong)

    try
      cp.cancelCopy()
    catch
      case se: SQLException =>
        // should fail with obsolete operation
        if !PSQLState.OBJECT_NOT_IN_STATE.getState().equals(se.getSQLState()) then
          fail("should have thrown object not in state exception.")

    val rowCount = getCount(con)
    assertEquals(rowCount, dataRows)
  }

  copyFixture.test("copyInAsOutputStream") { case (con, copyAPI, _) =>
    val sql = "COPY copytest FROM STDIN"
    val os: OutputStream = new PGCopyOutputStream(con.unwrap(classOf[PGConnection]), sql, 1000)
    for d <- origData do
      val buf = d.getBytes()
      os.write(buf)
    os.close()
    val rowCount = getCount(con)
    assertEquals(rowCount, dataRows)
  }

  copyFixture.test("copyInAsOutputStreamClosesAfterEndCopy") { case (con, copyAPI, _) =>
    val sql = "COPY copytest FROM STDIN"
    val os = new PGCopyOutputStream(con.unwrap(classOf[PGConnection]), sql, 1000)
    try
      for d <- origData do
        val buf = d.getBytes()
        os.write(buf)
      os.endCopy()
    finally
      os.close()
    assert(!os.isActive())
    val rowCount = getCount(con)
    assertEquals(rowCount, dataRows)
  }

  copyFixture.test("copyInAsOutputStreamFailsOnFlushAfterEndCopy") { case (con, copyAPI, _) =>
    val sql = "COPY copytest FROM STDIN"
    val os = new PGCopyOutputStream(con.unwrap(classOf[PGConnection]), sql, 1000)
    try
      for d <- origData do
        val buf = d.getBytes()
        os.write(buf)
      os.endCopy()
    finally
      os.close()
    try
      os.flush()
      fail("should have failed flushing an inactive copy stream.")
    catch
      case e: IOException =>
        // We expect "This copy stream is closed", however, the message is locale-dependent
        if Locale.getDefault().getLanguage().equals(new Locale("en").getLanguage())
          && !e.toString().contains("This copy stream is closed.") then
          fail("has failed not due to checkClosed(): " + e)
  }

  copyFixture.test("copyInFromInputStream") { case (con, copyAPI, _) =>
    val sql = "COPY copytest FROM STDIN"
    copyAPI.copyIn(sql, new ByteArrayInputStream(getData(origData)), 3)
    val rowCount = getCount(con)
    assertEquals(rowCount, dataRows)
  }

  copyFixture.test("copyInFromStreamFail") { case (con, copyAPI, _) =>
    val sql = "COPY copytest FROM STDIN"
    try
      copyAPI.copyIn(sql, new InputStream() {
        override def read(): Int = throw new RuntimeException("COPYTEST")
      }, 3)
    catch
      case e: Exception =>
        if !e.toString().contains("COPYTEST") then
          fail("should have failed trying to read from our bogus stream.")

    val rowCount = getCount(con)
    assertEquals(rowCount, 0)
  }

  copyFixture.test("copyInFromReader") { case (con, copyAPI, _) =>
    val sql = "COPY copytest FROM STDIN"
    copyAPI.copyIn(sql, new StringReader(new String(getData(origData))), 3)
    val rowCount = getCount(con)
    assertEquals(rowCount, dataRows)
  }

  copyFixture.test("copyInFromByteStreamWriter") { case (con, copyAPI, _) =>
    val sql = "COPY copytest FROM STDIN"
    copyAPI.copyIn(sql, new ByteBufferByteStreamWriter(ByteBuffer.wrap(getData(origData))))
    val rowCount = getCount(con)
    assertEquals(rowCount, dataRows)
  }

  copyFixture.test("copyMultiApi") { case (con, copyAPI, _) =>
    TestUtil.execute(con, "CREATE TABLE pg_temp.copy_api_test (data text)")
    val sql = "COPY pg_temp.copy_api_test (data) FROM STDIN"
    val out = new PGCopyOutputStream(copyAPI.copyIn(sql))
    try
      out.write("a".getBytes())
      out.writeToCopy(new ByteBufferByteStreamWriter(ByteBuffer.wrap("b".getBytes())))
      out.write("c".getBytes())
      out.writeToCopy(new ByteBufferByteStreamWriter(ByteBuffer.wrap("d".getBytes())))
      out.write("\n".getBytes())
    finally
      out.close()
    val data = TestUtil.queryForString(con, "SELECT data FROM pg_temp.copy_api_test")
    assertEquals(data, "abcd", "The writes to the COPY should be in order")
  }

  copyFixture.test("skipping") { case (con, copyAPI, _) =>
    val sql = "COPY copytest FROM STDIN"
    var at = "init"
    var rowCount = -1
    var skip = 0
    var skipChar = 1
    try
      while skipChar > 0 do
        at = "buffering"
        val ins = new ByteArrayInputStream(getData(origData))
        at = "skipping"
        ins.skip(skip)
        skip += 1
        skipChar = ins.read()
        at = "copying"
        copyAPI.copyIn(sql, ins, 3)
        at = "using connection after writing copy"
        rowCount = getCount(con)
    catch
      case e: Exception =>
        if skipChar != '\t' then
          // error expected when field separator consumed
          fail("testSkipping at " + at + " round " + skip + ": " + e.toString())
    assertEquals(rowCount, dataRows * (skip - 1))
  }

  copyFixture.test("copyOutByRow") { case (con, copyAPI, _) =>
    doCopyInByRow(con, copyAPI) // ensure we have some data
    val sql = "COPY copytest TO STDOUT"
    val cp = copyAPI.copyOut(sql)
    var count = 0
    var buf = cp.readFromCopy()
    while buf != null do
      count += 1
      buf = cp.readFromCopy()
    assert(!cp.isActive())
    assertEquals(count, dataRows)

    val rowCount = cp.getHandledRowCount()
    assertEquals(rowCount, dataRows.toLong)

    assertEquals(getCount(con), dataRows)
  }

  copyFixture.test("copyOut") { case (con, copyAPI, _) =>
    doCopyInByRow(con, copyAPI) // ensure we have some data
    val sql = "COPY copytest TO STDOUT"
    val copydata = new ByteArrayOutputStream()
    copyAPI.copyOut(sql, copydata)
    assertEquals(getCount(con), dataRows)
    // deep comparison of data written and read
    val copybytes = copydata.toByteArray()
    assertNotEquals(copybytes, null)
    var l = 0
    for i <- origData.indices do
      val origBytes = origData(i).getBytes()
      assert(copybytes.length >= l + origBytes.length, "Copy is shorter than original")
      for j <- origBytes.indices do
        assertEquals(copybytes(l), origBytes(j), "content changed at byte#" + j + ": " + origBytes(j) + copybytes(l))
        l += 1
  }

  copyFixture.test("nonCopyOut") { case (con, copyAPI, _) =>
    val sql = "SELECT 1"
    try
      copyAPI.copyOut(sql, new ByteArrayOutputStream())
      fail("Can't use a non-copy query.")
    catch
      case _: SQLException => ()
    // Ensure connection still works.
    assertEquals(getCount(con), 0)
  }

  copyFixture.test("nonCopyIn") { case (con, copyAPI, _) =>
    val sql = "SELECT 1"
    try
      copyAPI.copyIn(sql, new ByteArrayInputStream(new Array[Byte](0)))
      fail("Can't use a non-copy query.")
    catch
      case _: SQLException => ()
    // Ensure connection still works.
    assertEquals(getCount(con), 0)
  }

  copyFixture.test("statementCopyIn") { case (con, _, _) =>
    val stmt = con.createStatement()
    try
      stmt.execute("COPY copytest FROM STDIN")
      fail("Should have failed because copy doesn't work from a Statement.")
    catch
      case _: SQLException => ()
    finally
      stmt.close()

    assertEquals(getCount(con), 0)
  }

  copyFixture.test("statementCopyOut") { case (con, copyAPI, _) =>
    doCopyInByRow(con, copyAPI) // ensure we have some data

    val stmt = con.createStatement()
    try
      stmt.execute("COPY copytest TO STDOUT")
      fail("Should have failed because copy doesn't work from a Statement.")
    catch
      case _: SQLException => ()
    finally
      stmt.close()

    assertEquals(getCount(con), dataRows)
  }

  copyFixture.test("copyQuery") { case (con, copyAPI, _) =>
    doCopyInByRow(con, copyAPI) // ensure we have some data

    val count = copyAPI.copyOut(
      "COPY (SELECT generate_series(1,1000)) TO STDOUT",
      new ByteArrayOutputStream()
    )
    assertEquals(count, 1000L)
  }

  copyFixture.test("copyRollback") { case (con, copyAPI, _) =>
    con.setAutoCommit(false)
    doCopyInByRow(con, copyAPI)
    con.rollback()
    assertEquals(getCount(con), 0)
  }

  copyFixture.test("changeDateStyle") { case (con, copyAPI, copyParams) =>
    try
      con.setAutoCommit(false)
      con.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ)
      val manager = con.unwrap(classOf[PGConnection]).getCopyAPI()

      val stmt = con.createStatement()
      stmt.execute("SET DateStyle = 'ISO, DMY'")

      // I expect an SQLException
      val sql = "COPY copytest FROM STDIN with xxx " + copyParams
      val cp = manager.copyIn(sql)
      for d <- origData do
        val buf = d.getBytes()
        cp.writeToCopy(buf, 0, buf.length)

      val count1 = cp.endCopy()
      val count2 = cp.getHandledRowCount()
      con.commit()
    catch
      case ex: SQLException =>
        // the with xxx is a syntax error which should return a state of 42601
        // if this fails the 'S' command is not being handled in the copy manager query handler
        assertEquals(ex.getSQLState(), "42601")
        con.rollback()
  }

  copyFixture.test("lockReleaseOnCancelFailure") { case (con, _, copyParams) =>
    if !TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4) then
      assume(false, "pg_backend_pid() requires PostgreSQL 8.4+")

    // This is a fairly complex test because it is testing a
    // deadlock that only occurs when the connection to postgres
    // is broken during a copy operation. We'll start a copy
    // operation, use pg_terminate_backend to rudely break it,
    // and then cancel. The test passes if a subsequent operation
    // on the Connection object fails to deadlock.
    con.setAutoCommit(false)

    val manager = con.unwrap(classOf[PGConnection]).getCopyAPI()
    val copyIn = manager.copyIn("COPY copytest FROM STDIN with " + copyParams)
    TestUtil.terminateBackend(con)
    try
      val bunchOfNulls = ",,\n".getBytes()
      while true do
        copyIn.writeToCopy(bunchOfNulls, 0, bunchOfNulls.length)
    catch
      case e: SQLException =>
        acceptIOCause(e)
    finally
      if copyIn.isActive() then
        try
          copyIn.cancelCopy()
          fail("cancelCopy should have thrown an exception")
        catch
          case e: SQLException =>
            acceptIOCause(e)

    // Now we'll execute rollback on another thread so that if the
    // deadlock _does_ occur the case doesn't just hang forever.
    val rollback = new RollbackThread(con)
    rollback.start()
    rollback.join(1000)
    if rollback.isAlive() then
      fail("rollback did not terminate")
    val rollbackException = rollback.exception()
    if rollbackException == null then
      fail("rollback should have thrown an exception")
    acceptIOCause(rollbackException)
  }

  private def acceptIOCause(e: SQLException): Unit =
    if e.getSQLState() == PSQLState.CONNECTION_FAILURE.getState()
      || e.getSQLState() == PSQLState.CONNECTION_DOES_NOT_EXIST.getState() then
      // The test expects network exception, so CONNECTION_FAILURE looks good
      return
    if !e.getCause().isInstanceOf[IOException] then
      throw e

  private class RollbackThread(con: Connection) extends Thread:
    setName("Asynchronous rollback")
    setDaemon(true)
    @volatile private var rollbackException: SQLException = _

    override def run(): Unit =
      try
        con.rollback()
      catch
        case e: SQLException =>
          rollbackException = e

    def exception(): SQLException = rollbackException
