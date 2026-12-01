/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.PGConnection
import org.postgresql.core.ServerVersion
import org.postgresql.largeobject.{LargeObject, LargeObjectManager}
import org.postgresql.util.{PSQLException, PSQLState}

import org.postgresql.test.util.{StrangeInputStream, StrangeOutputStream}
import tests.TestUtil

import java.security.MessageDigest
import java.util.{Arrays, Random}
import java.util.concurrent.{ThreadLocalRandom, TimeUnit}

/**
 * Ported from pgjdbc's jdbc/LargeObjectManagerTest.java.
 */
class LargeObjectManagerTests extends munit.FunSuite:

  /*
   * It is possible for PostgreSQL to send a ParameterStatus message after an ErrorResponse
   * Receiving such a message should not lead to an invalid connection state
   * See https://github.com/pgjdbc/pgjdbc/issues/2237
   *
   * Note: This test is skipped when autosave is enabled because with autosave, a savepoint
   * is created before the SET statement. When a subsequent error occurs, PostgreSQL doesn't
   * send ParameterStatus to reset the parameter because it expects the client might
   * ROLLBACK TO SAVEPOINT to recover. This is expected autosave behavior - protecting
   * previous successful statements from being rolled back.
   */
  test("openWithErrorAndSubsequentParameterStatusMessageShouldLeaveConnectionInUsableStateAndUpdateParameterStatus") {
    val con = TestUtil.openDB().asInstanceOf[PgConnection]
    try
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0))
      assume(con.getAutosave() == AutoSave.NEVER,
        "Test requires autosave=never because autosave creates savepoints that prevent "
          + "PostgreSQL from sending ParameterStatus on error")
      con.setAutoCommit(false)
      val originalApplicationName = con.getParameterStatus("application_name")
      val statement = con.createStatement()
      try
        statement.execute("begin;")
        // Set transaction application_name to trigger ParameterStatus message after error
        // https://www.postgresql.org/docs/14/protocol-flow.html#PROTOCOL-ASYNC
        val updatedApplicationName = "LargeObjectManagerTest-application-name"
        statement.execute("set application_name to '" + updatedApplicationName + "'")

        val loManager = con.getLargeObjectAPI()
        val e = intercept[PSQLException] {
          loManager.open(0, false)
          // pgjdbc: fail("Succeeded in opening a nonexistent large object"); intercept already fails when nothing
          // is thrown.
        }
        assertEquals(e.getSQLState(), PSQLState.UNDEFINED_OBJECT.getState())

        // Should be reset to original application name
        assertEquals(con.getParameterStatus("application_name"), originalApplicationName)
      finally statement.close()
    finally con.close()
  }

  /**
   * Writes data into a large object and reads it back.
   * The verifications are:
   *  1) input size should match the output size
   *  2) input checksum should match the output checksum
   */
  test("objectWriteThenRead") {
    val con = TestUtil.openDB().asInstanceOf[PgConnection]
    try
      // LO is not supported in auto-commit mode
      con.setAutoCommit(false)
      val lom = con.unwrap(classOf[PGConnection]).getLargeObjectAPI()
      val md = MessageDigest.getInstance("SHA-256")
      val deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(10)
      var i = 0
      while i < 100000 && System.currentTimeMillis() < deadline do
        val seed = ThreadLocalRandom.current().nextLong()
        objectWriteThenRead(lom, seed, md)
        // Creating too many large objects in a single transaction might lead to "ERROR: out of shared memory"
        if i % 1000 == 0 then
          con.commit()
        i += 1
    finally con.close()
  }

  private val buffers: Array[Array[Byte]] = Array(new Array[Byte](1024), new Array[Byte](8192), new Array[Byte](128 * 1024))

  private def objectWriteThenRead(lom: LargeObjectManager, seed: Long, md: MessageDigest): Unit =
    val loId = lom.createLO()
    try
      val lo: LargeObject = lom.open(loId)
      try
        val rnd = new Random(seed)
        val expectedLength = rnd.nextInt(1000000)
        // Write data to the stream
        // We do not use try-with-resources as closing the output stream would close the large object
        val os = lo.getOutputStream()
        locally {
          val buf = new Array[Byte](Math.min(256 * 1024, expectedLength))
          // Do not use try-with-resources to avoid closing the large object
          val fs = new StrangeOutputStream(os, rnd.nextLong(), 0.1)
          locally {
            var len = expectedLength
            while len > 0 do
              val writeSize = Math.min(buf.length, len)
              rnd.nextBytes(buf)
              md.update(buf, 0, writeSize)
              fs.write(buf, 0, writeSize)
              len -= writeSize
            fs.flush()
          }
        }
        // Verify the size of the resulting blob
        assertEquals(lo.tell(), expectedLength, "Lob position after writing the data")

        // Rewing the position to the beginning
        // Ideally, .getInputStream should start reading from the beginning, however, it is not the
        // case yet
        lo.seek(0)

        // Read out the data and verify its contents
        val expectedChecksum = md.digest()
        md.reset()
        var actualLength = 0
        // Do not use try-with-resources to avoid closing the large object
        val is = lo.getInputStream()
        locally {
          val fs = new StrangeInputStream(rnd.nextLong(), is)
          try
            var done = false
            while !done do
              val bufferIndex = rnd.nextInt(buffers.length)
              val buf = buffers(bufferIndex)
              val read = fs.read(buf)
              if read == -1 then
                done = true
              else
                actualLength += read
                md.update(buf, 0, read)
          finally fs.close()
          val actualChecksum = md.digest()
          if !Arrays.equals(expectedChecksum, actualChecksum) then
            fail("Checksum of the input and output streams mismatch."
              + " Input actualLength: " + expectedLength
              + ", output actualLength: " + actualLength
              + ", test seed: " + seed
              + ", large object id: " + loId
            )
        }
      finally lo.close()
    catch
      case t: Throwable =>
        val message = "Test seed is " + seed
        t.addSuppressed(new Throwable(message) {
          override def fillInStackTrace(): Throwable = this
        })
        throw t
    finally
      lom.delete(loId)

