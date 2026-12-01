/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*

import org.postgresql.PGConnection
import org.postgresql.PGStatement
import org.postgresql.ds.PGSimpleDataSource

/**
 * Ported from pgjdbc's WrapperTest.java.
 *
 * Tests the JDBC 4.0 Wrapper interface on Connection and Statement.
 */
class WrapperTests extends munit.FunSuite:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  /**
   * This interface is private, and so cannot be supported by any wrapper.
   */
  private trait PrivateInterface

  case class ConnAndStmt(conn: Connection, stmt: Statement)

  val fixture: FunFixture[ConnAndStmt] = FunFixture[ConnAndStmt](
    setup = _ => {
      val c = TestUtil.openDB()
      val s = c.prepareStatement("SELECT 1")
      ConnAndStmt(c, s)
    },
    teardown = cs => {
      cs.stmt.close()
      TestUtil.closeDB(cs.conn)
    }
  )

  // --- Connection.isWrapperFor ---

  fixture.test("connectionIsWrapperForPrivate") { cs =>
    assert(!cs.conn.isWrapperFor(classOf[PrivateInterface]))
  }

  fixture.test("connectionIsWrapperForConnection") { cs =>
    assert(cs.conn.isWrapperFor(classOf[Connection]))
  }

  fixture.test("connectionIsWrapperForPGConnection") { cs =>
    assert(cs.conn.isWrapperFor(classOf[PGConnection]))
  }

  // --- Connection.unwrap ---

  fixture.test("connectionUnwrapPrivate") { cs =>
    intercept[SQLException] {
      cs.conn.unwrap(classOf[PrivateInterface])
    }
  }

  fixture.test("connectionUnwrapConnection") { cs =>
    val v = cs.conn.unwrap(classOf[Connection])
    assertNotEquals(v, null, "unwrap(Connection.class) should not return null")
    assert(
      v.isInstanceOf[Connection],
      s"connection.unwrap(Connection.class) should return Connection instance, actual instance is $v"
    )
  }

  fixture.test("connectionUnwrapPGConnection") { cs =>
    val v = cs.conn.unwrap(classOf[PGConnection])
    assertNotEquals(v, null, "unwrap(PGConnection.class) should not return null")
    assert(
      v.isInstanceOf[PGConnection],
      s"connection.unwrap(PGConnection.class) should return PGConnection instance, actual instance is $v"
    )
  }

  fixture.test("connectionUnwrapPGDataSource") { cs =>
    val dataSource = new PGSimpleDataSource()
    dataSource.setDatabaseName(TestUtil.getDatabase())
    dataSource.setServerName(TestUtil.getServer())
    dataSource.setPortNumber(TestUtil.getPort().toInt)
    val connection = dataSource.getConnection(TestUtil.getUser(), TestUtil.getPassword())
    try
      assertNotEquals(connection, null, "Unable to obtain a connection from PGSimpleDataSource")
      val v = connection.unwrap(classOf[PGConnection])
      assert(
        v.isInstanceOf[PGConnection],
        s"connection.unwrap(PGConnection.class) should return PGConnection instance, actual instance is $v"
      )
    finally
      connection.close()
  }

  // --- Statement.isWrapperFor ---

  fixture.test("statementIsWrapperForPrivate") { cs =>
    assert(
      !cs.stmt.isWrapperFor(classOf[PrivateInterface]),
      "Should not be a wrapper for PrivateInterface"
    )
  }

  fixture.test("statementIsWrapperForStatement") { cs =>
    assert(
      cs.stmt.isWrapperFor(classOf[Statement]),
      "Should be a wrapper for Statement"
    )
  }

  fixture.test("statementIsWrapperForPGStatement") { cs =>
    assert(
      cs.stmt.isWrapperFor(classOf[PGStatement]),
      "Should be a wrapper for PGStatement"
    )
  }

  // --- Statement.unwrap ---

  fixture.test("statementUnwrapPrivate") { cs =>
    intercept[SQLException] {
      cs.stmt.unwrap(classOf[PrivateInterface])
    }
  }

  fixture.test("statementUnwrapStatement") { cs =>
    val v = cs.stmt.unwrap(classOf[Statement])
    assertNotEquals(v, null, "unwrap(Statement.class) should not return null")
    assert(
      v.isInstanceOf[Statement],
      s"Should be instance of Statement, actual instance of $v"
    )
  }

  fixture.test("statementUnwrapPGStatement") { cs =>
    val v = cs.stmt.unwrap(classOf[PGStatement])
    assertNotEquals(v, null, "unwrap(PGStatement.class) should not return null")
    assert(
      v.isInstanceOf[PGStatement],
      s"Should be instance of PGStatement, actual instance of $v"
    )
  }
