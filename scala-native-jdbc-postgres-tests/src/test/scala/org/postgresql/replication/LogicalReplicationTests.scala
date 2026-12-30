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
import scala.concurrent.duration.Duration
import java.sql.ResultSet
import java.sql.Statement
import java.util.ArrayList
import java.util.Arrays
import java.util.List
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.postgresql.PGConnection
import org.postgresql.core.BaseConnection
import org.postgresql.core.ServerVersion
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState
import tests.TestUtil

/** Ported from pgjdbc's replication/LogicalReplicationTest.java. */
class LogicalReplicationTests extends munit.FunSuite {
  private val SLOT_NAME = "pgjdbc_logical_replication_slot"

  // The tests without a JUnit @Timeout need more than munit's default 30 s on a slow machine
  override val munitTimeout: Duration = Duration(90, TimeUnit.SECONDS)

  private var replConnection: Connection = null
  private var sqlConnection: Connection = null

  private def toString(buffer: ByteBuffer): String = {
    val offset = buffer.arrayOffset()
    val source = buffer.array()
    val length = source.length - offset

    new String(source, offset, length)
  }

  /** JUnit's `@Timeout(seconds)`: fails when the test body took longer (munit has one timeout per suite). */
  private def timeout(seconds: Int)(body: => Unit): Unit = {
    val start = System.nanoTime()
    body
    val millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
    assert(millis <= seconds * 1000L, s"timed out after $seconds s: took $millis ms")
  }

  override def beforeEach(context: BeforeEach): Unit = {
    sqlConnection = TestUtil.openPrivilegedDB()
    //DriverManager.setLogWriter(new PrintWriter(System.out))
    replConnection = TestUtil.openReplicationConnection()
    TestUtil.createTable(sqlConnection, "test_logic_table",
        "pk serial primary key, name varchar(100)")

    TestUtil.recreateLogicalReplicationSlot(sqlConnection, SLOT_NAME, "test_decoding")
  }

  override def afterEach(context: AfterEach): Unit = {
    replConnection.close()
    TestUtil.dropTable(sqlConnection, "test_logic_table")
    TestUtil.dropReplicationSlot(sqlConnection, SLOT_NAME)
    sqlConnection.close()
  }

  test("notAvailableStartNotExistReplicationSlot") {
    timeout(1) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val lsn = getCurrentLSN()

      try {
        val stream =
            pgConnection
                .getReplicationAPI()
                .replicationStream()
                .logical()
                .withSlotName("notExistSlotName")
                .withStartPosition(lsn)
                .withAutomaticFlush(true)
                .start()

        fail("For logical decoding replication slot name it required parameter "
            + "that should be create on server before start replication")

      } catch {
        case e: PSQLException =>
          val state = e.getSQLState()

          assertEquals(state, PSQLState.UNDEFINED_OBJECT.getState(), "When replication slot doesn't exists, server can't start replication "
                  + "and should throw exception about it")
      }
    }
  }

  test("receiveChangesOccursBeforeStartReplication") {
    timeout(1) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val lsn = getCurrentLSN()

      val st = sqlConnection.createStatement()
      st.execute("insert into test_logic_table(name) values('previous value')")
      st.close()

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withStartPosition(lsn)
              .withSlotOption("include-xids", false)
              // Scala Native: not in pgjdbc's test; without it, a background transaction (autovacuum) adds BEGIN and COMMIT
              .withSlotOption("skip-empty-xacts", true)
              .start()

      val result = group(receiveMessage(stream, 3))

      val wait = group(
          Arrays.asList(
              "BEGIN",
              "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'previous value'",
              "COMMIT"
          )
      )

      assertEquals(result, wait, "Logical replication can be start from some LSN position and all changes that "
              + "occurs between last server LSN and specified LSN position should be available to read "
              + "via stream in correct order")
    }
  }

  test("receiveChangesAfterStartReplication") {
    timeout(1) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val lsn = getCurrentLSN()

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withStartPosition(lsn)
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      val result = new ArrayList[String]()

      var st: Statement = sqlConnection.createStatement()
      st.execute(
          "insert into test_logic_table(name) values('first message after start replication')")
      st.close()

      result.addAll(receiveMessage(stream, 3))

      st = sqlConnection.createStatement()
      st.execute(
          "insert into test_logic_table(name) values('second message after start replication')")
      st.close()

      result.addAll(receiveMessage(stream, 3))

      val groupedResult = group(result)

      val wait = group(Arrays.asList(
          "BEGIN",
          "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'first message after start replication'",
          "COMMIT",
          "BEGIN",
          "table public.test_logic_table: INSERT: pk[integer]:2 name[character varying]:'second message after start replication'",
          "COMMIT"
      ))

      assertEquals(groupedResult, wait, "After starting replication, from stream should be available also new changes that occurs after start replication")
    }
  }

  test("startFromCurrentServerLSNWithoutSpecifyLSNExplicitly") {
    timeout(1) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      val st = sqlConnection.createStatement()
      st.execute("insert into test_logic_table(name) values('last server message')")
      st.close()

      val result = group(receiveMessage(stream, 3))

      val wait = group(Arrays.asList(
          "BEGIN",
          "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'last server message'",
          "COMMIT"
      ))

      assertEquals(result, wait, "When start LSN position not specify explicitly, wal should be stream from actual server position")
    }
  }

  test("afterStartStreamingDBSlotStatusActive") {
    timeout(1) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      val isActive = isActiveOnView()

      assert(isActive, "After start streaming, database status should be update on view pg_replication_slots to active")
    }
  }

  /**
   * Bug in postgreSQL that should be fixed in 10 version after code review patch <a
   * href="http://www.postgresql.org/message-id/CAFgjRd3hdYOa33m69TbeOfNNer2BZbwa8FFjt2V5VFzTBvUU3w@mail.gmail.com">
   * Stopping logical replication protocol</a>.
   *
   * <p>If you try to run it test on version before 10 they fail with time out, because postgresql
   * wait new changes and until waiting messages from client ignores.</p>
   */
  test("afterCloseReplicationStreamDBSlotStatusNotActive") {
    TestUtil.assumeHaveMinimumServerVersion(ServerVersion.from("11.1"))
    timeout(1) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      var isActive: Boolean = isActiveOnView()
      assume(isActive, "isActive")

      stream.close()

      isActive = isActiveOnView()
      assert(!isActive, "Execute close method on PGREplicationStream should lead to stop replication, "
              + "as result we wait that on view pg_replication_slots status for slot will change to no active")
    }
  }

  test("afterCloseConnectionDBSLotStatusNotActive") {
    timeout(1) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val lsn = getCurrentLSN()

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withStartPosition(lsn)
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      var isActive: Boolean = isActiveOnView()
      assume(isActive, "isActive")

      replConnection.close()

      isActive = isActiveOnView()
      //we doesn't wait replay from server about stop connection that why some delay exists on update view and should wait some time before check view
      if (isActive) {
        TimeUnit.MILLISECONDS.sleep(200L)
        isActive = isActiveOnView()
      }

      assert(!isActive, "Execute close method on Connection should lead to stop replication as fast as possible, "
              + "as result we wait that on view pg_replication_slots status for slot will change to no active")
    }
  }

  /**
   * Bug in postgreSQL that should be fixed in 10 version after code review patch <a
   * href="http://www.postgresql.org/message-id/CAFgjRd3hdYOa33m69TbeOfNNer2BZbwa8FFjt2V5VFzTBvUU3w@mail.gmail.com">
   * Stopping logical replication protocol</a>.
   *
   * <p>If you try to run it test on version before 10 they fail with time out, because postgresql
   * wait new changes and until waiting messages from client ignores.</p>
   */
  test("duringSendBigTransactionConnectionCloseSlotStatusNotActive") {
    TestUtil.assumeHaveMinimumServerVersion(ServerVersion.from("12.1"))
    timeout(10) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val lsn = getCurrentLSN()

      val st = sqlConnection.createStatement()
      st.execute("insert into test_logic_table\n"
          + "  select id, md5(random()::text) as name from generate_series(1, 200000) as id;")
      st.close()

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withStartPosition(lsn)
              .withSlotName(SLOT_NAME)
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      //wait first message
      stream.read()

      replConnection.close()

      var isActive: Boolean = isActiveOnView()

      /*
       * we don't wait for replay from server about stop connection that's why some
       * delay exists on update view and should wait some time before check view
       */
      if (isActive) {
        TimeUnit.SECONDS.sleep(2L)
        isActive = isActiveOnView()
      }

      assert(!isActive, "Execute close method on Connection should lead to stop replication as fast as possible, "
              + "as result we wait that on view pg_replication_slots status for slot will change to no active")
    }
  }

  /**
   * Bug in postgreSQL that should be fixed in 10 version after code review patch <a
   * href="http://www.postgresql.org/message-id/CAFgjRd3hdYOa33m69TbeOfNNer2BZbwa8FFjt2V5VFzTBvUU3w@mail.gmail.com">
   * Stopping logical replication protocol</a>.
   *
   * <p>If you try to run it test on version before 10 they fail with time out, because postgresql
   * wait new changes and until waiting messages from client ignores.</p>
   */
  test("duringSendBigTransactionReplicationStreamCloseNotActive") {
    TestUtil.assumeHaveMinimumServerVersion(ServerVersion.from("11.1"))
    timeout(60) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val lsn = getCurrentLSN()

      val st = sqlConnection.createStatement()
      st.execute("insert into test_logic_table\n"
          + "  select id, md5(random()::text) as name from generate_series(1, 200000) as id;")
      st.close()

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withStartPosition(lsn)
              .withSlotName(SLOT_NAME)
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      //wait first message
      stream.read()

      stream.close()
      //after replay from server that replication stream stopped, view already should be updated
      val isActive = isActiveOnView()
      assert(!isActive, "Execute close method on PGREplicationStream should lead to stop replication, "
              + "as result we wait that on view pg_replication_slots status for slot will change to no active")
    }
  }

  //todo fix, fail because backend for logical decoding not reply with CommandComplate & ReadyForQuery
  test("repeatWalPositionTwice") {
    timeout(5) {
      var pgConnection: PGConnection = replConnection.asInstanceOf[PGConnection]

      val startLSN = getCurrentLSN()

      val st = sqlConnection.createStatement()
      st.execute("insert into test_logic_table(name) values('message to repeat')")
      st.close()

      var stream: PGReplicationStream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withStartPosition(startLSN)
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      val result = new ArrayList[String]()
      result.addAll(receiveMessage(stream, 3))

      replConnection.close()
      waitStopReplicationSlot()

      replConnection = TestUtil.openReplicationConnection()
      pgConnection = replConnection.asInstanceOf[PGConnection]

      stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withStartPosition(startLSN)
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      result.addAll(receiveMessage(stream, 3))

      val groupedResult = group(result)
      val wait = group(Arrays.asList(
          "BEGIN",
          "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'message to repeat'",
          "COMMIT",
          "BEGIN",
          "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'message to repeat'",
          "COMMIT"
      ))

      assertEquals(groupedResult, wait, "Logical replication stream after start streaming can be close and "
              + "reopen on previous LSN, that allow reply wal logs, if they was not recycled yet")
    }
  }

  test("doesNotHavePendingMessageWhenStartFromLastLSN") {
    timeout(3) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withStartPosition(getCurrentLSN())
              // Scala Native: not in pgjdbc's test; without it, a background transaction (autovacuum) is a pending BEGIN
              .withSlotOption("skip-empty-xacts", true)
              .start()

      val result = stream.readPending()

      assertEquals(result, null, "Read pending message allow without lock on socket read message, "
              + "and if message absent return null. In current test we start replication from last LSN on server, "
              + "so changes absent on server and readPending message will always lead to null ByteBuffer")
    }
  }

  test("readPreviousChangesWithoutBlock") {
    timeout(3) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val startLSN = getCurrentLSN()

      val st = sqlConnection.createStatement()
      st.execute("insert into test_logic_table(name) values('previous changes')")
      st.close()

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withStartPosition(startLSN)
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      val received = group(receiveMessageWithoutBlock(stream, 3))

      val wait = group(Arrays.asList(
          "BEGIN",
          "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'previous changes'",
          "COMMIT"
      ))

      assertEquals(received, wait, "Messages from stream can be read by readPending method for avoid long block on Socket, "
              + "in current test we wait that behavior will be same as for read message with block")
    }
  }

  test("readActualChangesWithoutBlock") {
    timeout(3) {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      val stream =
          pgConnection
              .getReplicationAPI()
              .replicationStream()
              .logical()
              .withSlotName(SLOT_NAME)
              .withStartPosition(getCurrentLSN())
              .withSlotOption("include-xids", false)
              .withSlotOption("skip-empty-xacts", true)
              .start()

      val st = sqlConnection.createStatement()
      st.execute("insert into test_logic_table(name) values('actual changes')")
      st.close()

      val received = group(receiveMessageWithoutBlock(stream, 3))

      val wait = group(Arrays.asList(
          "BEGIN",
          "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'actual changes'",
          "COMMIT"
      ))

      assertEquals(received, wait, "Messages from stream can be read by readPending method for avoid long block on Socket, "
              + "in current test we wait that behavior will be same as for read message with block")
    }
  }

  test("avoidTimeoutDisconnectWithDefaultStatusInterval") {
    timeout(10) {
      val statusInterval = getKeepAliveTimeout()

      val executor = Executors.newSingleThreadExecutor()
      var future: Future[AnyRef] = null
      var done: Boolean = false
      try {
        future =
            executor.submit(new Callable[AnyRef]() {
              override def call(): AnyRef = {
                val pgConnection = replConnection.asInstanceOf[PGConnection]

                val stream =
                    pgConnection
                        .getReplicationAPI()
                        .replicationStream()
                        .logical()
                        .withSlotName(SLOT_NAME)
                        .withStartPosition(getCurrentLSN())
                        .withStatusInterval(Math.round((statusInterval / 3).toFloat), TimeUnit.MILLISECONDS)
                        .start()

                while (!Thread.interrupted()) {
                  stream.read()
                }

                null
              }
            })

        future.get(5, TimeUnit.SECONDS)
        done = future.isDone()
      } catch {
        case timeout: TimeoutException =>
          done = future.isDone()
      } finally {
        executor.shutdownNow()
      }

      assert(!done, "ReplicationStream should periodically send keep alive message to postgresql to avoid disconnect from server")
    }
  }

  test("restartReplicationFromRestartSlotLSNWhenFeedbackAbsent") {
    var pgConnection: PGConnection = replConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    var stream: PGReplicationStream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .withSlotOption("include-xids", false)
            .withSlotOption("skip-empty-xacts", true)
            .start()

    var st: Statement = sqlConnection.createStatement()
    st.execute("insert into test_logic_table(name) values('first tx changes')")
    st.close()

    st = sqlConnection.createStatement()
    st.execute("insert into test_logic_table(name) values('second tx change')")
    st.close()

    val consumedData = new ArrayList[String]()
    consumedData.addAll(receiveMessageWithoutBlock(stream, 3))

    //emulate replication break
    replConnection.close()
    waitStopReplicationSlot()

    replConnection = TestUtil.openReplicationConnection()
    pgConnection = replConnection.asInstanceOf[PGConnection]
    stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(LogSequenceNumber.INVALID_LSN) /* Invalid LSN indicate for start from restart lsn */
            .withSlotOption("include-xids", false)
            .withSlotOption("skip-empty-xacts", true)
            .start()

    consumedData.addAll(receiveMessageWithoutBlock(stream, 3))
    val result = group(consumedData)

    val wait = group(Arrays.asList(
        "BEGIN",
        "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'first tx changes'",
        "COMMIT",
        "BEGIN",
        "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'first tx changes'",
        "COMMIT"
    ))

    assertEquals(result, wait, "If was consume message via logical replication stream but wasn't send feedback about apply and flush "
            + "consumed LSN, if replication crash, server should restart from last success applied lsn, "
            + "in this case it lsn of start replication slot, so we should consume first 3 message twice")
  }

  test("replicationRestartFromLastFeedbackPosition") {
    var pgConnection: PGConnection = replConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    var stream: PGReplicationStream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .withSlotOption("include-xids", false)
            .withSlotOption("skip-empty-xacts", true)
            .start()

    var st: Statement = sqlConnection.createStatement()
    st.execute("insert into test_logic_table(name) values('first tx changes')")
    st.close()

    st = sqlConnection.createStatement()
    st.execute("insert into test_logic_table(name) values('second tx change')")
    st.close()

    val consumedData = new ArrayList[String]()
    consumedData.addAll(receiveMessageWithoutBlock(stream, 3))
    stream.setFlushedLSN(stream.getLastReceiveLSN())
    stream.setAppliedLSN(stream.getLastReceiveLSN())
    stream.forceUpdateStatus()

    //emulate replication break
    replConnection.close()
    waitStopReplicationSlot()

    replConnection = TestUtil.openReplicationConnection()
    pgConnection = replConnection.asInstanceOf[PGConnection]
    stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(LogSequenceNumber.INVALID_LSN) /* Invalid LSN indicate for start from restart lsn */
            .withSlotOption("include-xids", false)
            .withSlotOption("skip-empty-xacts", true)
            .start()

    consumedData.addAll(receiveMessageWithoutBlock(stream, 3))
    val result = group(consumedData)

    val wait = group(Arrays.asList(
        "BEGIN",
        "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'first tx changes'",
        "COMMIT",
        "BEGIN",
        "table public.test_logic_table: INSERT: pk[integer]:2 name[character varying]:'second tx change'",
        "COMMIT"
    ))

    assertEquals(result, wait, "When we add feedback about applied lsn to replication stream(in this case it's force update status)"
            + "after restart consume changes via this slot should be started from last success lsn that "
            + "we send before via force status update, that why we wait consume both transaction without duplicates")
  }

  test("replicationRestartFromLastFeedbackPositionParallelTransaction") {
    var pgConnection: PGConnection = replConnection.asInstanceOf[PGConnection]

    val startLSN = getCurrentLSN()

    var stream: PGReplicationStream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(startLSN)
            .withSlotOption("include-xids", false)
            .withSlotOption("skip-empty-xacts", true)
            .start()

    val tx1Connection = TestUtil.openPrivilegedDB()
    tx1Connection.setAutoCommit(false)

    val tx2Connection = TestUtil.openPrivilegedDB()
    tx2Connection.setAutoCommit(false)

    val stTx1 = tx1Connection.createStatement()
    val stTx2 = tx2Connection.createStatement()

    stTx1.execute("BEGIN")
    stTx2.execute("BEGIN")

    stTx1.execute("insert into test_logic_table(name) values('first tx changes')")
    stTx2.execute("insert into test_logic_table(name) values('second tx changes')")

    tx1Connection.commit()
    tx2Connection.commit()

    tx1Connection.close()
    tx2Connection.close()

    val consumedData = new ArrayList[String]()
    consumedData.addAll(receiveMessageWithoutBlock(stream, 3))
    stream.setFlushedLSN(stream.getLastReceiveLSN())
    stream.setAppliedLSN(stream.getLastReceiveLSN())

    stream.forceUpdateStatus()

    //emulate replication break
    replConnection.close()
    waitStopReplicationSlot()

    replConnection = TestUtil.openReplicationConnection()
    pgConnection = replConnection.asInstanceOf[PGConnection]
    stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .logical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(LogSequenceNumber.INVALID_LSN) /* Invalid LSN indicate for start from restart lsn */
            .withSlotOption("include-xids", false)
            .withSlotOption("skip-empty-xacts", true)
            .start()

    val st = sqlConnection.createStatement()
    st.execute("insert into test_logic_table(name) values('third tx changes')")
    st.close()

    consumedData.addAll(receiveMessageWithoutBlock(stream, 3))
    val result = group(consumedData)

    val wait = group(Arrays.asList(
        "BEGIN",
        "table public.test_logic_table: INSERT: pk[integer]:1 name[character varying]:'first tx changes'",
        "COMMIT",
        "BEGIN",
        "table public.test_logic_table: INSERT: pk[integer]:2 name[character varying]:'second tx changes'",
        "COMMIT"
    ))

    assertEquals(result, wait, "When we add feedback about applied lsn to replication stream(in this case it's force update status)"
            + "after restart consume changes via this slot should be started from last success lsn that "
            + "we send before via force status update, that why we wait consume both transaction without duplicates")
  }

  private def waitStopReplicationSlot(): Unit = {
    while (true) {
      val statement =
          sqlConnection.prepareStatement(
              "select 1 from pg_replication_slots where slot_name = ? and active = true"
          )
      statement.setString(1, SLOT_NAME)
      val rs = statement.executeQuery()
      var active: Boolean = rs.next()
      rs.close()
      statement.close()

      if (!active) {
        return
      }

      TimeUnit.MILLISECONDS.sleep(10)
    }
  }

  private def getKeepAliveTimeout(): Int = {
    val statement = sqlConnection.createStatement()
    val resultSet = statement.executeQuery(
        "select setting, unit from pg_settings where name = 'wal_sender_timeout'")
    var result: Int = 0
    if (resultSet.next()) {
      result = resultSet.getInt(1)
      val unit = resultSet.getString(2)
      if ("sec".equals(unit)) {
        result = TimeUnit.SECONDS.toMillis(result).toInt
      }
    }

    result
  }

  private def isActiveOnView(): Boolean = {
    var result: Boolean = false
    val st = sqlConnection.createStatement()
    val rs =
        st.executeQuery("select * from pg_replication_slots where slot_name = '" + SLOT_NAME + "'")
    if (rs.next()) {
      result = rs.getBoolean("active")
    }
    rs.close()
    st.close()
    result
  }

  private def group(messages: List[String]): String = {
    val builder = new StringBuilder()
    var isFirst: Boolean = true
    messages.forEach { str =>
      if (isFirst) {
        isFirst = false
      } else {
        builder.append("\n")
      }

      builder.append(str)
    }

    builder.toString()
  }

  private def receiveMessage(stream: PGReplicationStream, count: Int): List[String] = {
    val result = new ArrayList[String](count)
    for (index <- 0 until count) {
      result.add(toString(stream.read()))
    }

    result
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
