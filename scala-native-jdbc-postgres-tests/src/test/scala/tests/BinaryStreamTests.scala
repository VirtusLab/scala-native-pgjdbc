/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.sql.{Connection, PreparedStatement, ResultSet, SQLException}
import java.util.Random

/** Ported from pgjdbc's BinaryStreamTest.java. */
class BinaryStreamTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val testData: ByteBuffer =
    val random = new Random(31459)
    val buf = ByteBuffer.allocate(200 * 1024)
    while buf.remaining() > 0 do
      buf.putLong(random.nextLong())
    buf

  val fixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTable(c, "images", "img bytea")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "images")
      c.close()
  )

  private def insertStreamKnownLength(con: Connection, data: Array[Byte]): Unit =
    val ps = con.prepareStatement(TestUtil.insertSQL("images", "img", "?"))
    try
      ps.setBinaryStream(1, new ByteArrayInputStream(data), data.length)
      ps.executeUpdate()
    finally
      ps.close()

  private def insertStreamUnknownLength(con: Connection, data: Array[Byte]): Unit =
    val ps = con.prepareStatement(TestUtil.insertSQL("images", "img", "?"))
    try
      ps.setBinaryStream(1, new ByteArrayInputStream(data))
      ps.executeUpdate()
    finally
      ps.close()

  private def validateContent(con: Connection, data: Array[Byte]): Unit =
    val selectPS = con.prepareStatement(TestUtil.selectSQL("images", "img"))
    try
      val rs = selectPS.executeQuery()
      try
        rs.next()
        val actualData = rs.getBytes(1)
        assert(java.util.Arrays.equals(data, actualData), "Sent and received data are not the same")
      finally
        rs.close()
    finally
      selectPS.close()

    val deletePS = con.prepareStatement("DELETE FROM images")
    try deletePS.executeUpdate()
    finally deletePS.close()

  private def getTestData(size: Int): Array[Byte] =
    testData.rewind()
    val data = new Array[Byte](size)
    testData.get(data)
    data

  // Known length tests
  fixture.test("testKnownLengthEmpty") { con =>
    val data = new Array[Byte](0)
    insertStreamKnownLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testKnownLength2Kb") { con =>
    val data = getTestData(2 * 1024)
    insertStreamKnownLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testKnownLength10Kb") { con =>
    val data = getTestData(10 * 1024)
    insertStreamKnownLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testKnownLength100Kb") { con =>
    val data = getTestData(100 * 1024)
    insertStreamKnownLength(con, data)
    validateContent(con, data)
  }

  fixture.test("testKnownLength200Kb") { con =>
    val data = getTestData(200 * 1024)
    insertStreamKnownLength(con, data)
    validateContent(con, data)
  }

  // Unknown length tests
  fixture.test("testUnknownLengthEmpty") { con =>
    val data = getTestData(2 * 1024)
    insertStreamUnknownLength(con, data)
    validateContent(con, data)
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

end BinaryStreamTests
