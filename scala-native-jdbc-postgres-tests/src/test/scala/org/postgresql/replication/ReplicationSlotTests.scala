/*
 * Copyright (c) 2016, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication

import java.sql.Connection
import java.sql.SQLFeatureNotSupportedException
import org.postgresql.PGConnection
import org.postgresql.core.BaseConnection
import org.postgresql.core.ServerVersion
import tests.TestUtil

/** Ported from pgjdbc's replication/ReplicationSlotTest.java. */
class ReplicationSlotTests extends munit.FunSuite {
  private var sqlConnection: Connection = null
  private var replConnection: Connection = null

  private var slotName: String = null

  override def beforeEach(context: BeforeEach): Unit = {
    sqlConnection = TestUtil.openPrivilegedDB()
    replConnection = TestUtil.openReplicationConnection()
    //DriverManager.setLogWriter(new PrintWriter(System.out))
  }

  override def afterEach(context: AfterEach): Unit = {
    replConnection.close()
    dropReplicationSlot()
    slotName = null
    sqlConnection.close()
  }

  test("notAvailableCreatePhysicalSlotWithoutSlotName") {
    intercept[IllegalArgumentException] {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      pgConnection
          .getReplicationAPI()
          .createReplicationSlot()
          .physical()
          .make()

      fail("Replication slot name it required parameter and can't be null")
    }
  }

  test("createPhysicalSlot") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    slotName = "pgjdbc_test_create_physical_replication_slot"

    pgConnection
        .getReplicationAPI()
        .createReplicationSlot()
        .physical()
        .withSlotName(slotName)
        .make()

    var result: Boolean = isPhysicalSlotExists(slotName)

    assert(result, "Slot should exist")

    result = isSlotTemporary(slotName)

    assert(!result, "Slot should not be temporary by default")
  }

  test("createTemporaryPhysicalSlotPg10AndHigher") {
    assume(TestUtil.haveMinimumServerVersion(replConnection, ServerVersion.v10))

    val baseConnection = replConnection.asInstanceOf[BaseConnection]

    val slotName = "pgjdbc_test_create_temporary_physical_replication_slot_pg_10_or_higher"

    // PostgreSQL >= 10 should support temporary replication slots
    baseConnection
        .getReplicationAPI()
        .createReplicationSlot()
        .physical()
        .withSlotName(slotName)
        .withTemporaryOption()
        .make()

    val result = isSlotTemporary(slotName)

    assert(result, "Slot is not temporary")
  }

  test("createTemporaryPhysicalSlotPgLowerThan10") {
    assume(!TestUtil.haveMinimumServerVersion(replConnection, ServerVersion.v10))

    val baseConnection = replConnection.asInstanceOf[BaseConnection]

    val slotName = "pgjdbc_test_create_temporary_physical_replication_slot_pg_lower_than_10"

    try {

      baseConnection
          .getReplicationAPI()
          .createReplicationSlot()
          .physical()
          .withSlotName(slotName)
          .withTemporaryOption()
          .make()

      fail("PostgreSQL < 10 does not support temporary replication slots")

    } catch {
      case e: SQLFeatureNotSupportedException =>
        // success
    }
  }

  test("dropPhysicalSlot") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    slotName = "pgjdbc_test_create_physical_replication_slot"

    pgConnection
        .getReplicationAPI()
        .createReplicationSlot()
        .physical()
        .withSlotName(slotName)
        .make()

    pgConnection
        .getReplicationAPI()
        .dropReplicationSlot(slotName)

    val result = isPhysicalSlotExists(slotName)

    slotName = null

    assert(!result)
  }

  test("notAvailableCreateLogicalSlotWithoutSlotName") {
    intercept[IllegalArgumentException] {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      pgConnection
          .getReplicationAPI()
          .createReplicationSlot()
          .logical()
          .withOutputPlugin("test_decoding")
          .make()

      fail("Replication slot name it required parameter and can't be null")
    }
  }

  test("notAvailableCreateLogicalSlotWithoutOutputPlugin") {
    intercept[IllegalArgumentException] {
      val pgConnection = replConnection.asInstanceOf[PGConnection]

      pgConnection
          .getReplicationAPI()
          .createReplicationSlot()
          .logical()
          .withSlotName("pgjdbc_test_create_logical_replication_slot")
          .make()

      fail("output plugin required parameter for logical replication slot and can't be null")
    }
  }

  test("createLogicalSlot") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    slotName = "pgjdbc_test_create_logical_replication_slot"

    pgConnection
        .getReplicationAPI()
        .createReplicationSlot()
        .logical()
        .withSlotName(slotName)
        .withOutputPlugin("test_decoding")
        .make()

    var result: Boolean = isLogicalSlotExists(slotName)

    assert(result, "Slot should exist")

    result = isSlotTemporary(slotName)

    assert(!result, "Slot should not be temporary by default")
  }

  test("createLogicalSlotReturnedInfo") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    slotName = "pgjdbc_test_create_logical_replication_slot_info"

    val info = pgConnection
        .getReplicationAPI()
        .createReplicationSlot()
        .logical()
        .withSlotName(slotName)
        .withOutputPlugin("test_decoding")
        .make()

    assertEquals(info.getSlotName(), slotName)
    assertEquals(info.getReplicationType(), ReplicationType.LOGICAL)
    assert(info.getConsistentPoint() != null)
    assert(info.getSnapshotName() != null)
    assertEquals(info.getOutputPlugin(), "test_decoding")
  }

  test("createPhysicalSlotReturnedInfo") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    slotName = "pgjdbc_test_create_physical_replication_slot_info"

    val info = pgConnection
        .getReplicationAPI()
        .createReplicationSlot()
        .physical()
        .withSlotName(slotName)
        .make()

    assertEquals(info.getSlotName(), slotName)
    assertEquals(info.getReplicationType(), ReplicationType.PHYSICAL)
    assert(info.getConsistentPoint() != null)
    assert(info.getSnapshotName() == null)
    assert(info.getOutputPlugin() == null)
  }

  test("createTemporaryLogicalSlotPg10AndHigher") {
    assume(TestUtil.haveMinimumServerVersion(replConnection, ServerVersion.v10))

    val baseConnection = replConnection.asInstanceOf[BaseConnection]

    val slotName = "pgjdbc_test_create_temporary_logical_replication_slot_pg_10_or_higher"

    // PostgreSQL >= 10 should support temporary replication slots
    baseConnection
        .getReplicationAPI()
        .createReplicationSlot()
        .logical()
        .withSlotName(slotName)
        .withOutputPlugin("test_decoding")
        .withTemporaryOption()
        .make()

    val result = isSlotTemporary(slotName)

    assert(result, "Slot is not temporary")
  }

  test("createTemporaryLogicalSlotPgLowerThan10") {
    assume(!TestUtil.haveMinimumServerVersion(replConnection, ServerVersion.v10))

    val baseConnection = replConnection.asInstanceOf[BaseConnection]

    val slotName = "pgjdbc_test_create_temporary_logical_replication_slot_pg_lower_than_10"

    try {

      baseConnection
          .getReplicationAPI()
          .createReplicationSlot()
          .logical()
          .withSlotName(slotName)
          .withOutputPlugin("test_decoding")
          .withTemporaryOption()
          .make()

      fail("PostgreSQL < 10 does not support temporary replication slots")

    } catch {
      case e: SQLFeatureNotSupportedException =>
        // success
    }
  }

  test("dropLogicalSlot") {
    val pgConnection = replConnection.asInstanceOf[PGConnection]

    slotName = "pgjdbc_test_create_logical_replication_slot"

    pgConnection
        .getReplicationAPI()
        .createReplicationSlot()
        .logical()
        .withSlotName(slotName)
        .withOutputPlugin("test_decoding")
        .make()

    pgConnection
        .getReplicationAPI()
        .dropReplicationSlot(slotName)

    val result = isLogicalSlotExists(slotName)

    slotName = null

    assert(!result)
  }

  private def isPhysicalSlotExists(slotName: String): Boolean = {
    var result: Boolean = false

    val st = sqlConnection.createStatement()
    val resultSet = st.executeQuery(
        "select * from pg_replication_slots where slot_name = '" + slotName
            + "' and slot_type = 'physical'")
    result = resultSet.next()
    resultSet.close()
    st.close()
    result
  }

  private def isLogicalSlotExists(slotName: String): Boolean = {
    var result: Boolean = false

    val st = sqlConnection.createStatement()
    val resultSet = st.executeQuery(
        "select 1 from pg_replication_slots where slot_name = '" + slotName
            + "' and slot_type = 'logical'")
    result = resultSet.next()
    resultSet.close()
    st.close()
    result
  }

  private def isSlotTemporary(slotName: String): Boolean = {
    if (!TestUtil.haveMinimumServerVersion(sqlConnection, ServerVersion.v10)) {
      return false
    }

    var result: Boolean = false

    val st = sqlConnection.createStatement()
    val resultSet = st.executeQuery(
            "select 1 from pg_replication_slots where slot_name = '" + slotName
                    + "' and temporary = true")
    result = resultSet.next()
    resultSet.close()
    st.close()
    result
  }

  private def dropReplicationSlot(): Unit = {
    if (slotName != null) {
      TestUtil.dropReplicationSlot(sqlConnection, slotName)
    }
  }
}
