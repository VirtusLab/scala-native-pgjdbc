/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.nio.ByteBuffer
import java.sql.*
import org.postgresql.{PGConnection, PGResultSetMetaData, PGStatement}
import org.postgresql.core.Field
import org.postgresql.jdbc.PgStatement

/** Ported from pgjdbc's BinaryTest.java. */
class BinaryTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val fixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.assumeNotSimpleQueryMode(
        c,
        "Server-prepared statements are not supported in 'simple protocol only'"
      )
      c
    ,
    teardown = c =>
      c.close()
  )

  private def getFormat(rs: ResultSet): Int =
    rs.getMetaData().asInstanceOf[PGResultSetMetaData].getFormat(1)

  fixture.test("testPreparedStatement_3") { con =>
    val stmt = con.prepareStatement("select 1")
    stmt.asInstanceOf[PGStatement].setPrepareThreshold(3)

    var rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.TEXT_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.TEXT_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.TEXT_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.BINARY_FORMAT)

    stmt.close()
  }

  fixture.test("testPreparedStatement_1") { con =>
    val stmt = con.prepareStatement("select 1")
    stmt.asInstanceOf[PGStatement].setPrepareThreshold(1)

    var rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.TEXT_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.BINARY_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.BINARY_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.BINARY_FORMAT)

    stmt.close()
  }

  fixture.test("testPreparedStatement_0") { con =>
    val stmt = con.prepareStatement("select 1")
    stmt.asInstanceOf[PGStatement].setPrepareThreshold(0)

    var rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.TEXT_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.TEXT_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.TEXT_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.TEXT_FORMAT)

    stmt.close()
  }

  fixture.test("testPreparedStatement_negative1") { con =>
    val stmt = con.prepareStatement("select 1")
    stmt.asInstanceOf[PGStatement].setPrepareThreshold(-1)

    var rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.BINARY_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.BINARY_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.BINARY_FORMAT)
    rs = stmt.executeQuery()
    assertEquals(getFormat(rs), Field.BINARY_FORMAT)

    stmt.close()
  }

  fixture.test("testReceiveBinary") { con =>
    val ps = con.prepareStatement("select ?")
    for i <- 0 until 10 do
      ps.setInt(1, 42 + i)
      val rs = ps.executeQuery()
      assert(rs.next(), "One row should be returned")
      assertEquals(rs.getInt(1), 42 + i)
      rs.close()
    ps.close()
  }

  fixture.test("testGetMetaDataBeforeExecuteQuery") { con =>
    val ps = con.prepareStatement("select ?::int8")
    val unwrap = ps.unwrap(classOf[PgStatement])
    unwrap.setPrepareThreshold(-1)
    ps.getMetaData()
    val paramsLong = 1000L
    ps.setLong(1, paramsLong)
    val rs = ps.executeQuery()
    assert(rs.next(), "One row should be returned")
    val bytes = rs.getBytes(1)
    val bf = ByteBuffer.wrap(bytes)
    val longResult = bf.getLong()
    assertEquals(getFormat(rs), Field.BINARY_FORMAT)
    assertEquals(longResult, paramsLong)
    rs.close()
    ps.close()
  }

end BinaryTests
