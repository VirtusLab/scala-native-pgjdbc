/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication

import java.nio.ByteBuffer
import java.sql.Connection
import java.sql.Statement
import java.util.ArrayList
import java.util.List
import java.util.concurrent.TimeUnit
import org.postgresql.PGConnection
import org.postgresql.PGProperty
import org.postgresql.core.BaseConnection
import org.postgresql.core.ServerVersion
import scala.util.Using
import tests.TestUtil

/** Ported from pgjdbc's replication/LogicalReplicationStatusTest.java. */
class LogicalReplicationStatusTests extends munit.FunSuite {
  private val SLOT_NAME = "pgjdbc_logical_replication_slot"

  private var replicationConnection: Connection = null
  private var sqlConnection: Connection = null
  private var secondSqlConnection: Connection = null

  override def beforeEach(context: BeforeEach): Unit = {
    //statistic available only for privileged user
    sqlConnection = TestUtil.openPrivilegedDB()
    secondSqlConnection = TestUtil.openPrivilegedDB(props => {
      TestUtil.setTestUrlProperty(props, PGProperty.PG_DBNAME, "test_2")
    })
    //DriverManager.setLogWriter(new PrintWriter(System.out))
    replicationConnection = TestUtil.openReplicationConnection()
    TestUtil.createTable(sqlConnection, "test_logic_table",
        "pk serial primary key, name varchar(100)")
    TestUtil.createTable(secondSqlConnection, "test_logic_table",
        "pk serial primary key, name varchar(100)")

    TestUtil.recreateLogicalReplicationSlot(sqlConnection, SLOT_NAME, "test_decoding")
  }

  override def afterEach(context: AfterEach): Unit = {
    replicationConnection.close()
    TestUtil.dropTable(sqlConnection, "test_logic_table")
    TestUtil.dropTable(secondSqlConnection, "test_logic_table")
    TestUtil.dropReplicationSlot(sqlConnection, SLOT_NAME)
    secondSqlConnection.close()
    sqlConnection.close()
  }

  test("sentLocationEqualToLastReceiveLSN") {
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    insertPreviousChanges(sqlConnection)

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .start()

    val countMessage = 3

    val received = receiveMessageWithoutBlock(stream, countMessage)
    val lastReceivedLSN = stream.getLastReceiveLSN()
    stream.forceUpdateStatus()

    val sentByServer = getSentLocationOnView()

    assertEquals(sentByServer, lastReceivedLSN, "When changes absent on server last receive by stream LSN "
            + "should be equal to last sent by server LSN")
  }

  /**
   * Test fail on PG version 9.4.5 because postgresql have bug.
   */
  test("receivedLSNDependentOnProcessMessage") {
    TestUtil.assumeHaveMinimumServerVersion(ServerVersion.from("9.4.8"))
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    insertPreviousChanges(sqlConnection)

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .start()

    receiveMessageWithoutBlock(stream, 1)
    val firstLSN = stream.getLastReceiveLSN()

    receiveMessageWithoutBlock(stream, 1)
    val secondLSN = stream.getLastReceiveLSN()

    assertNotEquals(firstLSN, secondLSN, "After receive each new message current LSN updates in stream")
  }

  test("lastReceiveLSNCorrectOnView") {
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    insertPreviousChanges(sqlConnection)

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .start()

    receiveMessageWithoutBlock(stream, 2)
    val lastReceivedLSN = stream.getLastReceiveLSN()
    stream.forceUpdateStatus()

    assertEquals(lastReceivedLSN, getWriteLocationOnView(), "Replication stream by execute forceUpdateStatus should send to view actual received position "
            + "that allow monitoring lag")
  }

  test("writeLocationCanBeLessThanSendLocation") {
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    insertPreviousChanges(sqlConnection)

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .start()

    receiveMessageWithoutBlock(stream, 2)
    stream.forceUpdateStatus()

    val writeLocation = getWriteLocationOnView()
    val sentLocation = getSentLocationOnView()

    assertNotEquals(writeLocation, sentLocation, "In view pg_stat_replication column write_location define which position consume client "
            + "but sent_location define which position was sent to client, so in current test we have 1 pending message, "
            + "so write and sent can't be equals")
  }

  test("flushLocationEqualToSetLocation") {
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    insertPreviousChanges(sqlConnection)

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .start()

    receiveMessageWithoutBlock(stream, 1)

    val flushLSN = stream.getLastReceiveLSN()
    stream.setFlushedLSN(flushLSN)

    //consume another messages
    receiveMessageWithoutBlock(stream, 2)

    stream.forceUpdateStatus()

    val result = getFlushLocationOnView()

    assertEquals(result, flushLSN, "Flush LSN use for define which wal can be recycled and it parameter should be "
            + "specify manually on replication stream, because only client "
            + "of replication stream now which wal not necessary. We wait that it status correct "
            + "send to backend and available via view, because if status will "
            + "not send it lead to problem when WALs never recycled")
  }

  test("flushLocationDoNotChangeDuringReceiveMessage") {
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    insertPreviousChanges(sqlConnection)

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .start()

    receiveMessageWithoutBlock(stream, 1)
    val flushLSN = stream.getLastReceiveLSN()
    stream.setFlushedLSN(flushLSN)
    receiveMessageWithoutBlock(stream, 2)

    assertEquals(stream.getLastFlushedLSN(), flushLSN, "Flush LSN it parameter that specify manually on stream and they can not automatically "
            + "change during receive another messages, "
            + "because auto update can lead to problem when WAL recycled on postgres "
            + "because we send feedback that current position successfully flush, but in real they not flush yet")
  }

  test("applyLocationEqualToSetLocation") {
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    insertPreviousChanges(sqlConnection)

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .start()

    receiveMessageWithoutBlock(stream, 1)
    val applyLSN = stream.getLastReceiveLSN()

    stream.setAppliedLSN(applyLSN)
    stream.setFlushedLSN(applyLSN)

    receiveMessageWithoutBlock(stream, 2)
    stream.forceUpdateStatus()

    val result = getReplayLocationOnView()

    assertEquals(result, applyLSN, "During receive message from replication stream all feedback parameter "
            + "that we set to stream should be sent to backend"
            + "because it allow monitoring replication status and also recycle old WALs")
  }

  /**
   * Test fail on PG version 9.4.5 because postgresql have bug.
   */
  test("applyLocationDoNotDependOnFlushLocation") {
    TestUtil.assumeHaveMinimumServerVersion(ServerVersion.from("9.4.8"))
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    insertPreviousChanges(sqlConnection)

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .start()

    receiveMessageWithoutBlock(stream, 1)
    stream.setAppliedLSN(stream.getLastReceiveLSN())
    stream.setFlushedLSN(stream.getLastReceiveLSN())

    receiveMessageWithoutBlock(stream, 1)
    stream.setFlushedLSN(stream.getLastReceiveLSN())

    receiveMessageWithoutBlock(stream, 1)
    stream.forceUpdateStatus()

    val flushed = getFlushLocationOnView()
    val applied = getReplayLocationOnView()

    assertNotEquals(applied, flushed, "Last applied LSN and last flushed LSN it two not depends parameters and they can be not equal between")
  }

  test("applyLocationDoNotChangeDuringReceiveMessage") {
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    insertPreviousChanges(sqlConnection)

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .start()

    receiveMessageWithoutBlock(stream, 1)
    val applyLSN = stream.getLastReceiveLSN()
    stream.setAppliedLSN(applyLSN)
    receiveMessageWithoutBlock(stream, 2)

    assertEquals(stream.getLastAppliedLSN(), applyLSN, "Apply LSN it parameter that specify manually on stream and they can not automatically "
            + "change during receive another messages, "
            + "because auto update can lead to problem when WAL recycled on postgres "
            + "because we send feedback that current position successfully flush, but in real they not flush yet")
  }

  test("statusCanBeSentToBackendAsynchronously") {
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val intervalTime = 100
    val timeFormat = TimeUnit.MILLISECONDS

    val startLSN = getCurrentLSN()

    insertPreviousChanges(sqlConnection)

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .withStatusInterval(intervalTime, timeFormat)
            .start()

    receiveMessageWithoutBlock(stream, 3)

    val waitLSN = stream.getLastReceiveLSN()

    stream.setAppliedLSN(waitLSN)
    stream.setFlushedLSN(waitLSN)

    timeFormat.sleep(intervalTime + 1)

    //get pending message and trigger update status by timeout
    stream.readPending()

    val flushLSN = getFlushLocationOnView()

    assertEquals(flushLSN, waitLSN, "Status can be sent to backend by some time interval, "
            + "by default it parameter equals to 10 second, but in current test we change it on few millisecond "
            + "and wait that set status on stream will be auto send to backend")
  }

  private def insertPreviousChanges(sqlConnection: Connection): Unit = {
    Using.resource(sqlConnection.createStatement()) { st =>
      st.execute("insert into test_logic_table(name) values('previous changes')")
    }
  }

  test("keepAliveServerLSNCanBeUsedToAdvanceFlushLSN") {
    val pgConnection = replicationConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .withStatusInterval(1, TimeUnit.SECONDS)
            .start()

    // create replication changes and poll for messages
    insertPreviousChanges(sqlConnection)

    receiveMessageWithoutBlock(stream, 3)

    // client confirms flush of these changes. At this point we're in sync with server
    val confirmedClientFlushLSN = stream.getLastReceiveLSN()
    stream.setFlushedLSN(confirmedClientFlushLSN)
    stream.forceUpdateStatus()

    // now insert something into other DB (without replication) to generate WAL
    insertPreviousChanges(secondSqlConnection)

    TimeUnit.SECONDS.sleep(1)

    // read KeepAlive messages - lastServerLSN will have advanced and we can safely confirm it
    stream.readPending()

    val lastFlushedLSN = stream.getLastFlushedLSN()
    val lastReceivedLSN = stream.getLastReceiveLSN()

    assertNotEquals(confirmedClientFlushLSN, lastReceivedLSN, "Activity in other database will generate WAL but no XLogData "
            + " messages. Received LSN will begin to advance beyond of confirmed flushLSN")

    assertEquals(lastFlushedLSN, lastReceivedLSN, "When all XLogData messages have been processed, we can confirm "
            + " flush of Server LSNs in the KeepAlive messages")
  }

  private def getSentLocationOnView(): LogSequenceNumber = {
    return getLSNFromView(
      if (sqlConnection.asInstanceOf[BaseConnection].haveMinimumServerVersion(ServerVersion.v10)) "sent_lsn" else "sent_location")
  }

  private def getWriteLocationOnView(): LogSequenceNumber = {
    return getLSNFromView(
      if (sqlConnection.asInstanceOf[BaseConnection].haveMinimumServerVersion(ServerVersion.v10)) "write_lsn" else "write_location")
  }

  private def getFlushLocationOnView(): LogSequenceNumber = {
    return getLSNFromView(
      if (sqlConnection.asInstanceOf[BaseConnection].haveMinimumServerVersion(ServerVersion.v10)) "flush_lsn" else "flush_location")
  }

  private def getReplayLocationOnView(): LogSequenceNumber = {
    return getLSNFromView(
      if (sqlConnection.asInstanceOf[BaseConnection].haveMinimumServerVersion(ServerVersion.v10)) "replay_lsn" else "replay_location")
  }

  private def receiveMessageWithoutBlock(stream: PGReplicationStream, count: Int): List[String] = {
    val result = new ArrayList[String](3)
    for (index <- 0 until count) {
      var message: ByteBuffer = stream.readPending()
      while (message == null) {
        TimeUnit.MILLISECONDS.sleep(2)
        message = stream.readPending()
      }

      result.add(toString(message))
    }

    result
  }

  private def toString(buffer: ByteBuffer): String = {
    val offset = buffer.arrayOffset()
    val source = buffer.array()
    val length = source.length - offset

    new String(source, offset, length)
  }

  private def getLSNFromView(columnName: String): LogSequenceNumber = {
    val pid = replicationConnection.asInstanceOf[PGConnection].getBackendPID()

    var repeatCount: Int = 0
    while (true) {
      val result = Using.resource(sqlConnection.createStatement()) { st =>
        Using.resource(st.executeQuery("select * from pg_stat_replication where pid = " + pid)) { rs =>
          if (rs.next()) rs.getString(columnName) else null
        }
      }

      if (result == null || result.isEmpty()) {
        //replication monitoring view updates with some delay, wait some time and try again
        TimeUnit.MILLISECONDS.sleep(100L)
        repeatCount += 1
        if (repeatCount == 10) {
          return null
        }
      } else {
        return LogSequenceNumber.valueOf(result)
      }
    }
    null
  }

  private def getCurrentLSN(): LogSequenceNumber =
    Using.resource(sqlConnection.createStatement()) { st =>
      val function =
        if (sqlConnection.asInstanceOf[BaseConnection].haveMinimumServerVersion(ServerVersion.v10)) "pg_current_wal_lsn()"
        else "pg_current_xlog_location()"
      Using.resource(st.executeQuery("select " + function)) { rs =>
        if (rs.next()) LogSequenceNumber.valueOf(rs.getString(1)) else LogSequenceNumber.INVALID_LSN
      }
    }
}
