/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.StringReader
import java.sql.*

/** Ported from pgjdbc's CharacterStreamTest.java. */
class CharacterStreamTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val fixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTempTable(c, "charstream", "cs text")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "charstream")
      c.close()
  )

  private val insertSQL = "INSERT INTO charstream (cs) VALUES (?)"
  private val selectSQL = "SELECT cs FROM charstream"

  private def insertStreamKnownIntLength(con: Connection, data: String): Unit =
    val ps = con.prepareStatement(insertSQL)
    try
      val reader = if data != null then new StringReader(data) else null
      val length = if data != null then data.length() else 0
      ps.setCharacterStream(1, reader, length)
      ps.executeUpdate()
    finally
      TestUtil.closeQuietly(ps)

  private def insertStreamKnownLongLength(con: Connection, data: String): Unit =
    val ps = con.prepareStatement(insertSQL)
    try
      val reader = if data != null then new StringReader(data) else null
      val length = if data != null then data.length().toLong else 0L
      try
        ps.setCharacterStream(1, reader, length)
      catch
        case _: SQLFeatureNotSupportedException =>
          assume(false, "PreparedStatement.setCharacterStream(int, Reader, long) is not implemented")
      ps.executeUpdate()
    finally
      TestUtil.closeQuietly(ps)

  private def insertStreamUnknownLength(con: Connection, data: String): Unit =
    val ps = con.prepareStatement(insertSQL)
    try
      val reader = if data != null then new StringReader(data) else null
      ps.setCharacterStream(1, reader)
      ps.executeUpdate()
    finally
      TestUtil.closeQuietly(ps)

  private def validateContent(con: Connection, data: String): Unit =
    val actualData = TestUtil.queryForString(con, selectSQL)
    assertEquals(actualData, data, "Sent and received data are not the same")

  private def getTestData(size: Int): String =
    val buf = new StringBuilder(size)
    val s = "This is a test string.\n"
    val slen = s.length()
    var len = 0
    while len + slen < size do
      buf.append(s)
      len += slen
    while len < size do
      buf.append('.')
      len += 1
    buf.toString()

  // --- Known int length tests ---

  fixture.test("testKnownIntLengthNull") { con =>
    insertStreamKnownIntLength(con, null)
    validateContent(con, null)
  }

  fixture.test("testKnownIntLengthEmpty") { con =>
    insertStreamKnownIntLength(con, "")
    validateContent(con, "")
  }

  fixture.test("testKnownIntLength2Kb") { con =>
    val data = getTestData(2 * 1024)
    insertStreamKnownIntLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testKnownIntLength10Kb") { con =>
    val data = getTestData(10 * 1024)
    insertStreamKnownIntLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testKnownIntLength100Kb") { con =>
    val data = getTestData(100 * 1024)
    insertStreamKnownIntLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testKnownIntLength200Kb") { con =>
    val data = getTestData(200 * 1024)
    insertStreamKnownIntLength(con, data)
    validateContent(con, data)
  }

  // --- Known long length tests ---

  fixture.test("testKnownLongLengthNull") { con =>
    insertStreamKnownLongLength(con, null)
    validateContent(con, null)
  }

  fixture.test("testKnownLongLengthEmpty") { con =>
    insertStreamKnownLongLength(con, "")
    validateContent(con, "")
  }

  fixture.test("testKnownLongLength2Kb") { con =>
    val data = getTestData(2 * 1024)
    insertStreamKnownLongLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testKnownLongLength10Kb") { con =>
    val data = getTestData(10 * 1024)
    insertStreamKnownLongLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testKnownLongLength100Kb") { con =>
    val data = getTestData(100 * 1024)
    insertStreamKnownLongLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testKnownLongLength200Kb") { con =>
    val data = getTestData(200 * 1024)
    insertStreamKnownLongLength(con, data)
    validateContent(con, data)
  }

  // --- Unknown length tests ---

  fixture.test("testUnknownLengthNull") { con =>
    insertStreamUnknownLength(con, null)
    validateContent(con, null)
  }

  fixture.test("testUnknownLengthEmpty") { con =>
    insertStreamUnknownLength(con, "")
    validateContent(con, "")
  }

  fixture.test("testUnknownLength2Kb") { con =>
    val data = getTestData(2 * 1024)
    insertStreamUnknownLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testUnknownLength10Kb") { con =>
    val data = getTestData(10 * 1024)
    insertStreamUnknownLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testUnknownLength100Kb") { con =>
    val data = getTestData(100 * 1024)
    insertStreamUnknownLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testUnknownLength200Kb") { con =>
    val data = getTestData(200 * 1024)
    insertStreamUnknownLength(con, data)
    validateContent(con, data)
  }

end CharacterStreamTests
