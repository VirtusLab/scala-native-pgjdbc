/*
 * Copyright (c) 2013, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*

import org.postgresql.core.ServerVersion
import org.postgresql.util.{PSQLException, PSQLState, ServerErrorMessage}

/** Ported from pgjdbc's ServerErrorTest.java. */
class ServerErrorTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val serverErrConn: FunFixture[Connection] = FunFixture[Connection](
    setup = _ => {
      val c = TestUtil.openDB()
      assume(
        TestUtil.haveMinimumServerVersion(c, ServerVersion.v9_3),
        "Server version must be >= 9.3"
      )
      val stmt = c.createStatement()
      stmt.execute("CREATE DOMAIN testdom AS int4 CHECK (value < 10)")
      TestUtil.createTable(c, "testerr", "id int not null, val testdom not null")
      stmt.execute("ALTER TABLE testerr ADD CONSTRAINT testerr_pk PRIMARY KEY (id)")
      stmt.close()
      c
    },
    teardown = c => {
      TestUtil.dropTable(c, "testerr")
      val stmt = c.createStatement()
      stmt.execute("DROP DOMAIN IF EXISTS testdom")
      stmt.close()
      TestUtil.closeDB(c)
    }
  )

  serverErrConn.test("primaryKey - duplicate key returns correct error metadata") { con =>
    val stmt = con.createStatement()
    stmt.executeUpdate("INSERT INTO testerr (id, val) VALUES (1, 1)")
    try {
      stmt.executeUpdate("INSERT INTO testerr (id, val) VALUES (1, 1)")
      fail("Should have thrown a duplicate key exception.")
    } catch {
      case sqle: SQLException =>
        val err = sqle.asInstanceOf[PSQLException].getServerErrorMessage()
        assertEquals(err.getSchema(), "public")
        assertEquals(err.getTable(), "testerr")
        assertEquals(err.getConstraint(), "testerr_pk")
        assertEquals(err.getSQLState(), PSQLState.UNIQUE_VIOLATION.getState())
        assertEquals(err.getDatatype(), null)
        assertEquals(err.getColumn(), null)
    }
    stmt.close()
  }

  serverErrConn.test("column - not null constraint violation returns column name") { con =>
    val stmt = con.createStatement()
    try {
      stmt.executeUpdate("INSERT INTO testerr (id, val) VALUES (1, NULL)")
      fail("Should have thrown a not null constraint violation.")
    } catch {
      case sqle: SQLException =>
        val err = sqle.asInstanceOf[PSQLException].getServerErrorMessage()
        assertEquals(err.getSchema(), "public")
        assertEquals(err.getTable(), "testerr")
        assertEquals(err.getColumn(), "val")
        assertEquals(err.getDatatype(), null)
        assertEquals(err.getConstraint(), null)
    }
    stmt.close()
  }

  serverErrConn.test("datatype - domain check violation returns datatype info") { con =>
    val stmt = con.createStatement()
    try {
      stmt.executeUpdate("INSERT INTO testerr (id, val) VALUES (1, 20)")
      fail("Should have thrown a constraint violation.")
    } catch {
      case sqle: SQLException =>
        val err = sqle.asInstanceOf[PSQLException].getServerErrorMessage()
        assertEquals(err.getSchema(), "public")
        assertEquals(err.getDatatype(), "testdom")
        assertEquals(err.getConstraint(), "testdom_check")
    }
    stmt.close()
  }

  serverErrConn.test("notNullConstraint - missing required column returns correct metadata") { con =>
    val stmt = con.createStatement()
    try {
      stmt.executeUpdate("INSERT INTO testerr (val) VALUES (1)")
      fail("Should have thrown a not-null exception.")
    } catch {
      case sqle: SQLException =>
        val err = sqle.asInstanceOf[PSQLException].getServerErrorMessage()
        assertEquals(err.getSchema(), "public")
        assertEquals(err.getTable(), "testerr")
        assertEquals(err.getColumn(), "id")
        assertEquals(err.getSQLState(), PSQLState.NOT_NULL_VIOLATION.getState())
        assertEquals(err.getDatatype(), null)
    }
    stmt.close()
  }

  serverErrConn.test("foreignKeyConstraint - FK violation returns correct metadata") { con =>
    TestUtil.createTable(
      con, "testerr_foreign",
      "id int not null, testerr_id int, CONSTRAINT testerr FOREIGN KEY (testerr_id) references testerr(id)"
    )
    val stmt = con.createStatement()
    stmt.executeUpdate("INSERT INTO testerr (id, val) VALUES (1, 1)")
    try {
      stmt.executeUpdate("INSERT INTO testerr_foreign (id, testerr_id) VALUES (1, 2)")
      fail("Should have thrown a foreign key exception.")
    } catch {
      case sqle: SQLException =>
        val err = sqle.asInstanceOf[PSQLException].getServerErrorMessage()
        assertEquals(err.getSchema(), "public")
        assertEquals(err.getTable(), "testerr_foreign")
        assertEquals(err.getSQLState(), PSQLState.FOREIGN_KEY_VIOLATION.getState())
        assertEquals(err.getDatatype(), null)
        assertEquals(err.getColumn(), null)
    }
    TestUtil.dropTable(con, "testerr_foreign")
    stmt.close()
  }

  serverErrConn.test("checkConstraint - CHECK violation returns correct metadata") { con =>
    TestUtil.createTable(con, "testerr_check", "id int not null, max10 int CHECK (max10 < 11)")
    val stmt = con.createStatement()
    stmt.executeUpdate("INSERT INTO testerr_check (id, max10) VALUES (1, 5)")
    try {
      stmt.executeUpdate("INSERT INTO testerr_check (id, max10) VALUES (2, 11)")
      fail("Should have thrown a check exception.")
    } catch {
      case sqle: SQLException =>
        val err = sqle.asInstanceOf[PSQLException].getServerErrorMessage()
        assertEquals(err.getSchema(), "public")
        assertEquals(err.getTable(), "testerr_check")
        assertEquals(err.getSQLState(), PSQLState.CHECK_VIOLATION.getState())
        assertEquals(err.getDatatype(), null)
        assertEquals(err.getColumn(), null)
    }
    TestUtil.dropTable(con, "testerr_check")
    stmt.close()
  }

  serverErrConn.test("exclusionConstraint - EXCLUDE violation returns correct metadata") { con =>
    TestUtil.createTable(con, "testerr_exclude", "id int, EXCLUDE (id WITH =)")
    val stmt = con.createStatement()
    stmt.executeUpdate("INSERT INTO testerr_exclude (id) VALUES (1108)")
    try {
      stmt.executeUpdate("INSERT INTO testerr_exclude (id) VALUES (1108)")
      fail("Should have thrown an exclusion exception.")
    } catch {
      case sqle: SQLException =>
        val err = sqle.asInstanceOf[PSQLException].getServerErrorMessage()
        assertEquals(err.getSchema(), "public")
        assertEquals(err.getTable(), "testerr_exclude")
        assertEquals(err.getSQLState(), PSQLState.EXCLUSION_VIOLATION.getState())
        assertEquals(err.getDatatype(), null)
        assertEquals(err.getColumn(), null)
    }
    TestUtil.dropTable(con, "testerr_exclude")
    stmt.close()
  }
