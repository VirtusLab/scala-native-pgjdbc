/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication

import java.nio.ByteBuffer
import java.sql.Connection
import java.sql.ResultSet
import java.util.concurrent.TimeUnit
import org.postgresql.PGConnection
import org.postgresql.copy.CopyDual
import org.postgresql.core.BaseConnection
import org.postgresql.core.ServerVersion
import tests.TestUtil

/** Ported from pgjdbc's replication/CopyBothResponseTest.java. */
class CopyBothResponseTests extends munit.FunSuite {
  private var sqlConnection: Connection = null
  private var replConnection: Connection = null

  override def beforeAll(): Unit = {
    val con = TestUtil.openDB()
    TestUtil.createTable(con, "testreplication", "pk serial primary key, name varchar(100)")
    con.close()
  }

  override def afterAll(): Unit = {
    val con = TestUtil.openDB()
    TestUtil.dropTable(con, "testreplication")
    con.close()
  }

  override def beforeEach(context: BeforeEach): Unit = {
    sqlConnection = TestUtil.openDB()
    replConnection = TestUtil.openReplicationConnection()
    replConnection.setAutoCommit(true)
  }

  override def afterEach(context: AfterEach): Unit = {
    sqlConnection.close()
    replConnection.close()
  }

  test("openConnectByReplicationProtocol") {
    val cm = replConnection.asInstanceOf[PGConnection].getCopyAPI()

    val logSequenceNumber = getCurrentLSN()
    val copyDual = cm.copyDual(
        "START_REPLICATION " + logSequenceNumber.asString())
    try {
      assert(copyDual != null, "Replication protocol work via copy protocol and initialize as CopyBothResponse, "
              + "we want that first initialize will work")
    } finally {
      copyDual.endCopy()
    }
  }

  test("receiveKeepAliveMessage") {
    val cm = replConnection.asInstanceOf[PGConnection].getCopyAPI()

    val logSequenceNumber = getCurrentLSN()
    val copyDual = cm.copyDual(
        "START_REPLICATION " + logSequenceNumber.asString())

    sendStandByUpdate(copyDual, logSequenceNumber, logSequenceNumber, logSequenceNumber, true)
    val buf = ByteBuffer.wrap(copyDual.readFromCopy())

    val code: Int = buf.get()
    copyDual.endCopy()

    assertEquals(code, 'k'.toInt, "Streaming replication start with swap keep alive message, we want that first get package will be keep alive")
  }

  test("keedAliveContainsCorrectLSN") {
    val cm = replConnection.asInstanceOf[PGConnection].getCopyAPI()

    val startLsn = getCurrentLSN()
    val copyDual =
        cm.copyDual("START_REPLICATION " + startLsn.asString())
    sendStandByUpdate(copyDual, startLsn, startLsn, startLsn, true)

    val buf = ByteBuffer.wrap(copyDual.readFromCopy())

    val code = buf.get()
    val lastLSN = LogSequenceNumber.valueOf(buf.getLong())
    copyDual.endCopy()

    assertEquals(lastLSN, startLsn, "Keep alive message contain last lsn on server, we want that before start replication "
            + "and get keep alive message not occurs wal modifications")
  }

  test("receiveXLogData") {
    val cm = replConnection.asInstanceOf[PGConnection].getCopyAPI()

    val startLsn = getCurrentLSN()

    val st = sqlConnection.createStatement()
    st.execute("insert into testreplication(name) values('testing get changes')")
    st.close()

    val copyDual =
        cm.copyDual("START_REPLICATION " + startLsn.asString())
    sendStandByUpdate(copyDual, startLsn, startLsn, startLsn, false)

    val buf = ByteBuffer.wrap(copyDual.readFromCopy())

    val code = buf.get().toChar
    copyDual.endCopy()

    assertEquals(code, 'w', "When replication starts via slot and specify LSN that lower than last LSN on server, "
            + "we should get all changes that occurs between two LSN")
  }

  private def sendStandByUpdate(copyDual: CopyDual, received: LogSequenceNumber, flushed: LogSequenceNumber, applied: LogSequenceNumber, replyRequired: Boolean): Unit = {
    val response = ByteBuffer.allocate(1 + 8 + 8 + 8 + 8 + 1)
    response.put('r'.toByte)
    response.putLong(received.asLong()) //received
    response.putLong(flushed.asLong()) //flushed
    response.putLong(applied.asLong()) //applied
    response.putLong(TimeUnit.MICROSECONDS.convert((System.currentTimeMillis() - 946674000000L),
        TimeUnit.MICROSECONDS))
    response.put((if (replyRequired) 1 else 0).toByte) //reply soon as possible

    val standbyUpdate = response.array()
    copyDual.writeToCopy(standbyUpdate, 0, standbyUpdate.length)
    copyDual.flushCopy()
  }

  private def getCurrentLSN(): LogSequenceNumber = {
    val st = sqlConnection.createStatement()
    var rs: ResultSet = null
    try {
      rs = st.executeQuery("select "
          + (if (sqlConnection.asInstanceOf[BaseConnection].haveMinimumServerVersion(ServerVersion.v10)) "pg_current_wal_lsn()" else "pg_current_xlog_location()"))

      if (rs.next()) {
        val lsn = rs.getString(1)
        return LogSequenceNumber.valueOf(lsn)
      } else {
        return LogSequenceNumber.INVALID_LSN
      }
    } finally {
      if (rs != null) {
        rs.close()
      }
      st.close()
    }
  }
}
