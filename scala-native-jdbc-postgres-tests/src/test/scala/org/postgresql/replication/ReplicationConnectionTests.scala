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
import java.sql.ResultSet
import java.sql.Statement
import org.postgresql.PGConnection
import tests.TestUtil

/** Ported from pgjdbc's replication/ReplicationConnectionTest.java. */
class ReplicationConnectionTests extends munit.FunSuite {
  private var replConnection: Connection = null

  override def beforeEach(context: BeforeEach): Unit = {
    replConnection = TestUtil.openReplicationConnection()
    //DriverManager.setLogWriter(new PrintWriter(System.out))
  }

  override def afterEach(context: AfterEach): Unit = {
    replConnection.close()
  }

  test("isValid") {
    val result = replConnection.isValid(3)

    val connection = replConnection.asInstanceOf[PGConnection]
    connection.getBackendPID()

    assert(result, "Replication connection as Simple connection can be check on valid")
  }

  test("connectionNotValidWhenSessionTerminated") {
    TestUtil.terminateBackend(replConnection)

    val result = replConnection.isValid(3)

    assert(!result, "When postgresql terminate session with replication connection, "
            + "isValid() should return false, because next query on this connection will fail")
  }

  test("replicationCommandResultSetAccessByIndex") {
    val statement = replConnection.createStatement()
    val resultSet = statement.executeQuery("IDENTIFY_SYSTEM")

    var xlogpos: String = null
    if (resultSet.next()) {
      xlogpos = resultSet.getString(3)
    }

    resultSet.close()
    statement.close()

    assert(xlogpos != null, "Replication protocol supports a limited number of commands, "
            + "and it command can be execute via Statement(simple query protocol), "
            + "and result fetch via ResultSet")
  }

  test("replicationCommandResultSetAccessByName") {
    val statement = replConnection.createStatement()
    val resultSet = statement.executeQuery("IDENTIFY_SYSTEM")

    var xlogpos: String = null
    if (resultSet.next()) {
      xlogpos = resultSet.getString("xlogpos")
    }

    resultSet.close()
    statement.close()

    assert(xlogpos != null, "Replication protocol supports a limited number of commands, "
            + "and it command can be execute via Statement(simple query protocol), "
            + "and result fetch via ResultSet")
  }
}
