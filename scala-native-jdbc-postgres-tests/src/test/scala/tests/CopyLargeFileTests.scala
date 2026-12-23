/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{BufferedOutputStream, File, FileOutputStream, FilterInputStream, InputStream}
import java.sql.{CallableStatement, Connection, PreparedStatement, SQLException}
import java.util.{Date, Random}

import org.postgresql.PGConnection
import org.postgresql.copy.CopyManager

/**
 * Ported from pgjdbc's CopyLargeFileTest.java.
 * Tests COPY API with a large generated file using BufferGenerator and StrangeInputStream.
 */
class CopyLargeFileTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(120, "s")

  private val FEED_COUNT = 10
  private val ROW_COUNT = 100000

  /** Generates a large buffer file for COPY testing (inline port of BufferGenerator). */
  private def generateBuffer(): Unit =
    val random = new Random()
    random.setSeed(new Date().getTime())
    val outFile = new File("target", "buffer.txt")
    outFile.getParentFile().mkdir()
    val out = new BufferedOutputStream(new FileOutputStream(outFile))
    try
      for i <- 0L until ROW_COUNT do
        val line = new StringBuilder()
        line.append("VERY_LONG_LINE_TO_ASSIST_IN_DETECTION_OF_ISSUE_366_#_").append(i).append('\t')
        val letter = random.nextInt(26)
        val character = ('A' + letter).toChar
        line.append("VERY_LONG_STRING_TO_REPRODUCE_ISSUE_366_").append(character).append(character)
        line.append(character).append('\t').append(random.nextDouble()).append('\n')
        out.write(line.toString().getBytes("UTF-8"))
    finally out.close()

  /**
   * Inline port of StrangeInputStream: reads less data than provided to stress test COPY.
   */
  private class StrangeInputStream(seed: Long, is: InputStream) extends FilterInputStream(is):
    private val rand = new Random()
    rand.setSeed(seed)

    override def read(b: Array[Byte]): Int =
      if rand.nextInt(10) > 4 then
        super.read(b)
      else
        val maxRead = rand.nextInt(b.length + 1)
        read(b, 0, maxRead)

    override def read(b: Array[Byte], off: Int, len: Int): Int =
      if len > 0 && rand.nextInt(10) > 7 then
        val next = super.read()
        if next == -1 then return -1
        b(off) = next.toByte
        return 1
      var n = 0
      var remaining = len
      var offset = off
      while remaining > 0 do
        val maxRead = rand.nextInt(remaining + 1)
        val bytesRead = super.read(b, offset, maxRead)
        if bytesRead == -1 then
          return if n == 0 then -1 else n
        n += bytesRead
        offset += bytesRead
        remaining -= bytesRead
      n

    override def skip(n: Long): Long =
      val maxSkip = Math.abs(rand.nextLong() % (n + 1))
      super.skip(maxSkip)

    override def available(): Int =
      val avail = super.available()
      rand.nextInt(avail + 1)

  private val conn = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTable(c, "pgjdbc_issue366_test_glossary",
        "id SERIAL, text_id VARCHAR(1000) NOT NULL UNIQUE, name VARCHAR(10) NOT NULL UNIQUE")
      TestUtil.createTable(c, "pgjdbc_issue366_test_data",
        """id SERIAL,
          |data_text_id VARCHAR(1000) NOT NULL,
          |glossary_text_id VARCHAR(1000) NOT NULL,
          |value DOUBLE PRECISION NOT NULL""".stripMargin)
      feedGlossaryTable(c)
      generateBuffer()
      c,
    teardown = c =>
      try
        TestUtil.dropTable(c, "pgjdbc_issue366_test_data")
        TestUtil.dropTable(c, "pgjdbc_issue366_test_glossary")
        new File("target/buffer.txt").delete()
      finally c.close()
  )

  private def feedGlossaryTable(con: Connection): Unit =
    val stmt = con.prepareStatement(
      TestUtil.insertSQL("pgjdbc_issue366_test_glossary", "text_id, name", "?, ?"))
    for i <- 0 until 26 do
      val ch = ('A' + i).toChar
      stmt.setString(1, s"VERY_LONG_STRING_TO_REPRODUCE_ISSUE_366_$ch$ch$ch")
      stmt.setString(2, s"$ch$ch$ch")
      stmt.executeUpdate()

  private def feedTableAndCheck(con: Connection, copyAPI: CopyManager): Unit =
    var seed = Option(System.getProperty("StrangeInputStream.seed")).map(_.toLong)
    if seed.isEmpty then seed = Some(new Random().nextLong())
    val s = seed.get
    var in: InputStream = null
    try
      in = new StrangeInputStream(s,
        new java.io.BufferedInputStream(new java.io.FileInputStream("target/buffer.txt")))
      val size = copyAPI.copyIn(
        "COPY pgjdbc_issue366_test_data(data_text_id, glossary_text_id, value) FROM STDIN", in)
      assertEquals(size, ROW_COUNT.toLong)
    catch
      case t: Throwable =>
        t.addSuppressed(new Throwable(
          s"Using seed = $s for StrangeInputStream. Set -DStrangeInputStream.seed=$s to reproduce") {
          override def fillInStackTrace(): Throwable = this
        })
        // Not as in pgjdbc, which swallows every failure here (it never rethrows) and passes
        throw t
    finally
      if in != null then in.close()

  private def cleanupTable(con: Connection): Unit =
    val stmt = con.prepareCall("TRUNCATE pgjdbc_issue366_test_data;")
    try stmt.execute()
    finally stmt.close()

  conn.test("feedTableSeveralTimesTest") { con =>
    val copyAPI = con.asInstanceOf[PGConnection].getCopyAPI()
    for i <- 1 to FEED_COUNT do
      feedTableAndCheck(con, copyAPI)
      cleanupTable(con)
  }

end CopyLargeFileTests
