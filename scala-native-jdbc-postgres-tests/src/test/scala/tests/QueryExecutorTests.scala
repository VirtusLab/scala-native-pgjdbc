/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.Connection

import org.postgresql.core.BaseConnection
import org.postgresql.core.QueryExecutor

/**
 * Ported from pgjdbc's QueryExecutorTest.java.
 */
class QueryExecutorTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val conn: FunFixture[Connection] = FunFixture[Connection](
    setup = _ => TestUtil.openDB(),
    teardown = c => TestUtil.closeDB(c)
  )

  private def assertBinaryForReceive(con: Connection, oid: Int, expected: Boolean, message: String): Unit =
    assertEquals(
      con.unwrap(classOf[BaseConnection]).getQueryExecutor().useBinaryForReceive(oid),
      expected,
      s"$message, useBinaryForReceive(oid=$oid)"
    )

  private def assertBinaryForSend(con: Connection, oid: Int, expected: Boolean, message: String): Unit =
    assertEquals(
      con.unwrap(classOf[BaseConnection]).getQueryExecutor().useBinaryForSend(oid),
      expected,
      s"$message, useBinaryForSend(oid=$oid)"
    )

  conn.test("testBinaryTransferOids") { con =>
    val queryExecutor = con.unwrap(classOf[BaseConnection]).getQueryExecutor()
    // get current OIDs (make a copy of them)
    val oidsReceive = new java.util.HashSet(queryExecutor.getBinaryReceiveOids())
    val oidsSend = new java.util.HashSet(queryExecutor.getBinarySendOids())

    // add a new OID to be transferred as binary data
    val customTypeOid = 91716
    assertBinaryForReceive(con, customTypeOid, false,
      "Custom type OID should not be binary for receive by default")

    // first for receiving
    queryExecutor.addBinaryReceiveOid(customTypeOid)
    // Verify
    assertBinaryForReceive(con, customTypeOid, true,
      "Just added oid via addBinaryReceiveOid")
    assertBinaryForSend(con, customTypeOid, false,
      "Just added oid via addBinaryReceiveOid")

    val receiveIter = oidsReceive.iterator()
    while receiveIter.hasNext() do
      val oid = receiveIter.next()
      assertBinaryForReceive(con, oid, true,
        s"Previously registered BinaryReceiveOids should be intact after addBinaryReceiveOid($customTypeOid)")

    val sendIter = oidsSend.iterator()
    while sendIter.hasNext() do
      val oid = sendIter.next()
      assertBinaryForSend(con, oid, true,
        s"Previously registered BinarySendOids should be intact after addBinaryReceiveOid($customTypeOid)")

    // then for sending
    queryExecutor.addBinarySendOid(customTypeOid)
    // check new OID
    assertBinaryForReceive(con, customTypeOid, true,
      "added oid via addBinaryReceiveOid and addBinarySendOid")
    assertBinaryForSend(con, customTypeOid, true,
      "added oid via addBinaryReceiveOid and addBinarySendOid")

    val receiveIter2 = oidsReceive.iterator()
    while receiveIter2.hasNext() do
      val oid = receiveIter2.next()
      assertBinaryForReceive(con, oid, true,
        s"Previously registered BinaryReceiveOids should be intact after addBinaryReceiveOid($customTypeOid) and addBinarySendOid($customTypeOid)")

    val sendIter2 = oidsSend.iterator()
    while sendIter2.hasNext() do
      val oid = sendIter2.next()
      assertBinaryForSend(con, oid, true,
        s"Previously registered BinarySendOids should be intact after addBinaryReceiveOid($customTypeOid)")
  }

end QueryExecutorTests
