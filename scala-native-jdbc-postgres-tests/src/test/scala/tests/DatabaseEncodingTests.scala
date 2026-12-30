/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, Statement}
import java.util.Arrays

import org.postgresql.core.Encoding

/**
 * Ported from pgjdbc's DatabaseEncodingTest.java.
 * Tests for encoding round-trip and custom UTF-8 decoder.
 */
class DatabaseEncodingTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(120, "s")

  private val STEP = 100

  private val conn = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTempTable(c, "testdbencoding",
        s"unicode_ordinal integer primary key not null, unicode_string varchar($STEP)")
      c.setAutoCommit(false)
      c,
    teardown = c =>
      c.setAutoCommit(true)
      TestUtil.closeDB(c)
  )

  private def dumpString(s: String): String =
    val sb = new StringBuilder(s.length * 6)
    for i <- 0 until s.length do
      sb.append("\\u")
      val c = s.charAt(i)
      sb.append(Integer.toHexString((c >> 12) & 15))
      sb.append(Integer.toHexString((c >> 8) & 15))
      sb.append(Integer.toHexString((c >> 4) & 15))
      sb.append(Integer.toHexString(c & 15))
    sb.toString()

  conn.test("encoding") { con =>
    val databaseEncoding = TestUtil.queryForString(con, "SELECT getdatabaseencoding()")
    assume(databaseEncoding == "UTF8", "Database encoding must be UTF8")

    val testHighUnicode = true

    // Create data - avoid d800-dfff (surrogates)
    val insert = con.prepareStatement(
      "INSERT INTO testdbencoding(unicode_ordinal, unicode_string) VALUES (?,?)")

    var i = 1
    while i < 0xd800 do
      val count = if (i + STEP) > 0xd800 then 0xd800 - i else STEP
      val testChars = new Array[Char](count)
      for j <- 0 until count do testChars(j) = (i + j).toChar
      insert.setInt(1, i)
      insert.setString(2, new String(testChars))
      assertEquals(insert.executeUpdate(), 1)
      i += STEP

    i = 0xe000
    while i < 0x10000 do
      val count = if (i + STEP) > 0x10000 then 0x10000 - i else STEP
      val testChars = new Array[Char](count)
      for j <- 0 until count do testChars(j) = (i + j).toChar
      insert.setInt(1, i)
      insert.setString(2, new String(testChars))
      assertEquals(insert.executeUpdate(), 1)
      i += STEP

    if testHighUnicode then
      i = 0x10000
      while i < 0x110000 do
        val count = if (i + STEP) > 0x110000 then 0x110000 - i else STEP
        val testChars = new Array[Char](count * 2)
        for j <- 0 until count do
          testChars(j * 2) = (0xd800 + ((i + j - 0x10000) >> 10)).toChar
          testChars(j * 2 + 1) = (0xdc00 + ((i + j - 0x10000) & 0x3ff)).toChar
        insert.setInt(1, i)
        insert.setString(2, new String(testChars))
        assertEquals(insert.executeUpdate(), 1)
        i += STEP

    con.commit()

    // Check data
    val stmt = con.createStatement()
    stmt.setFetchSize(1)
    val rs = stmt.executeQuery(
      "SELECT unicode_ordinal, unicode_string FROM testdbencoding ORDER BY unicode_ordinal")

    i = 1
    while i < 0xd800 do
      assert(rs.next())
      assertEquals(rs.getInt(1), i)
      val count = if (i + STEP) > 0xd800 then 0xd800 - i else STEP
      val testChars = new Array[Char](count)
      for j <- 0 until count do testChars(j) = (i + j).toChar
      val testString = new String(testChars)
      assertEquals(dumpString(rs.getString(2)), dumpString(testString),
        s"Test string: ${dumpString(testString)}")
      i += STEP

    i = 0xe000
    while i < 0x10000 do
      assert(rs.next())
      assertEquals(rs.getInt(1), i)
      val count = if (i + STEP) > 0x10000 then 0x10000 - i else STEP
      val testChars = new Array[Char](count)
      for j <- 0 until count do testChars(j) = (i + j).toChar
      val testString = new String(testChars)
      assertEquals(dumpString(rs.getString(2)), dumpString(testString),
        s"Test string: ${dumpString(testString)}")
      i += STEP

    if testHighUnicode then
      i = 0x10000
      while i < 0x110000 do
        assert(rs.next())
        assertEquals(rs.getInt(1), i)
        val count = if (i + STEP) > 0x110000 then 0x110000 - i else STEP
        val testChars = new Array[Char](count * 2)
        for j <- 0 until count do
          testChars(j * 2) = (0xd800 + ((i + j - 0x10000) >> 10)).toChar
          testChars(j * 2 + 1) = (0xdc00 + ((i + j - 0x10000) & 0x3ff)).toChar
        val testString = new String(testChars)
        assertEquals(dumpString(rs.getString(2)), dumpString(testString),
          s"Test string: ${dumpString(testString)}")
        i += STEP
  }

  test("uTF8Decode") {
    val utf8Encoding = Encoding.getJVMEncoding("UTF-8")

    var ch = 0
    while ch < 0x110000 do
      if ch < 0xd800 || ch >= 0xe000 then
        val testString =
          if ch >= 0x10000 then
            new String(Array((0xd800 + ((ch - 0x10000) >> 10)).toChar,
              (0xdc00 + ((ch - 0x10000) & 0x3ff)).toChar))
          else
            new String(Array(ch.toChar))

        val jvmEncoding = testString.getBytes("UTF-8")
        val jvmDecoding = new String(jvmEncoding, 0, jvmEncoding.length, "UTF-8")
        val ourDecoding = utf8Encoding.decode(jvmEncoding, 0, jvmEncoding.length)

        assertEquals(dumpString(jvmDecoding), dumpString(testString),
          s"Test string: ${dumpString(testString)}")
        assertEquals(dumpString(ourDecoding), dumpString(testString),
          s"Test string: ${dumpString(testString)}")
      ch += 1
  }

  test("truncatedUTF8Decode") {
    val utf8Encoding = Encoding.getJVMEncoding("UTF-8")

    val shortSequences = Array(
      Array(0xc0.toByte),
      Array(0xe0.toByte),
      Array(0xe0.toByte, 0x80.toByte),
      Array(0xf0.toByte),
      Array(0xf0.toByte, 0x80.toByte),
      Array(0xf0.toByte, 0x80.toByte, 0x80.toByte)
    )

    val paddedSequence = new Array[Byte](32)
    for i <- shortSequences.indices do
      val sequence = shortSequences(i)
      var expected = "\uFFFD"
      for j <- 1 until sequence.length do
        expected += "\uFFFD"

      val str = utf8Encoding.decode(sequence, 0, sequence.length)
      assertEquals(str, expected, s"itr:$i")

      Arrays.fill(paddedSequence, 0.toByte)
      System.arraycopy(sequence, 0, paddedSequence, 0, sequence.length)

      val str2 = utf8Encoding.decode(paddedSequence, 0, sequence.length)
      assertEquals(str2, expected, s"itr:$i")
  }

end DatabaseEncodingTests
