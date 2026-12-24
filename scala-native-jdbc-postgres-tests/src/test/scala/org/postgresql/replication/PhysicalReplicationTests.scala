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
import java.sql.ResultSet
import java.sql.Statement
import java.util.Arrays
import org.postgresql.PGConnection
import org.postgresql.core.BaseConnection
import org.postgresql.core.ServerVersion
import tests.TestUtil

/** Ported from pgjdbc's replication/PhysicalReplicationTest.java. */
class PhysicalReplicationTests extends munit.FunSuite {

  private val SLOT_NAME = "pgjdbc_physical_replication_slot"

  private var replConnection: Connection = null
  private var sqlConnection: Connection = null

  override def beforeEach(context: BeforeEach): Unit = {
    sqlConnection = TestUtil.openPrivilegedDB()
    //DriverManager.setLogWriter(new PrintWriter(System.out))
    replConnection = TestUtil.openReplicationConnection()
    TestUtil.createTable(sqlConnection, "test_physic_table",
        "pk serial primary key, name varchar(100)")
    TestUtil.recreatePhysicalReplicationSlot(sqlConnection, SLOT_NAME)
  }

  override def afterEach(context: AfterEach): Unit = {
    replConnection.close()
    TestUtil.dropTable(sqlConnection, "test_physic_table")
    TestUtil.dropReplicationSlot(sqlConnection, SLOT_NAME)
    sqlConnection.close()
  }

  test("receiveChangesWithoutReplicationSlot") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    val lsn = getCurrentLSN()

    val st = sqlConnection.createStatement()
    st.execute("insert into test_physic_table(name) values('previous value')")
    st.close()

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .physical()
            .withStartPosition(lsn)
            .start()

    val read = stream.read()

    assert(read != null, "Physical replication can be start without replication slot")
  }

  test("receiveChangesWithReplicationSlot") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    val lsn = getCurrentLSN()

    val st = sqlConnection.createStatement()
    st.execute("insert into test_physic_table(name) values('previous value')")
    st.close()

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .physical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(lsn)
            .start()

    val read = stream.read()

    assert(read != null)
  }

  test("afterStartStreamingDBSlotStatusActive") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    val lsn = getCurrentLSN()

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .physical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(lsn)
            .start()

    val isActive = isActiveOnView()
    stream.close()

    assert(isActive, "After start streaming, database status should be update on view pg_replication_slots to active")
  }

  test("afterCloseReplicationStreamDBSlotStatusNotActive") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    val lsn = getCurrentLSN()

    val stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .physical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(lsn)
            .start()

    var isActive: Boolean = isActiveOnView()
    assume(isActive, "isActive")

    stream.close()

    isActive = isActiveOnView()
    assert(!isActive, "Execute close method on PGREplicationStream should lead to stop replication, "
            + "as result we wait that on view pg_replication_slots status for slot will change to no active")
  }

  test("walRecordCanBeRepeatBeRestartReplication") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    val lsn = getCurrentLSN()

    val st = sqlConnection.createStatement()
    st.execute("insert into test_physic_table(name) values('previous value')")
    st.close()

    var stream: PGReplicationStream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .physical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(lsn)
            .start()

    val first = toByteArray(stream.read())
    stream.close()

    //reopen stream
    stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .physical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(lsn)
            .start()

    val second = toByteArray(stream.read())
    stream.close()

    val arrayEquals = Arrays.equals(first, second)
    assert(arrayEquals, "On same replication connection we can restart replication from already "
            + "received LSN if they not recycled yet on backend")
  }

  test("restartPhysicalReplicationWithoutRepeatMessage") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    val lsn = getCurrentLSN()

    var st: Statement = sqlConnection.createStatement()
    st.execute("insert into test_physic_table(name) values('first value')")
    st.close()

    var stream: PGReplicationStream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .physical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(lsn)
            .start()

    val streamOneFirstPart = toByteArray(stream.read())
    val restartLSN = stream.getLastReceiveLSN()

    st = sqlConnection.createStatement()
    st.execute("insert into test_physic_table(name) values('second value')")
    st.close()

    val streamOneSecondPart = toByteArray(stream.read())
    stream.close()

    //reopen stream
    stream =
        pgConnection
            .getReplicationAPI()
            .replicationStream()
            .physical()
            .withSlotName(SLOT_NAME)
            .withStartPosition(restartLSN)
            .start()

    val streamTwoFirstPart = toByteArray(stream.read())
    stream.close()

    val arrayEquals = Arrays.equals(streamOneSecondPart, streamTwoFirstPart)
    assert(arrayEquals, "Interrupt physical replication and restart from lastReceiveLSN should not "
            + "lead to repeat messages skip part of them")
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

  private def toByteArray(buffer: ByteBuffer): Array[Byte] = {
    val offset = buffer.arrayOffset()
    val source = buffer.array()
    Arrays.copyOfRange(source, offset, source.length)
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
