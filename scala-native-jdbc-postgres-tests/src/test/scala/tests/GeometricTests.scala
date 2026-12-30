/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, SQLException, Statement}

import org.postgresql.core.ServerVersion
import org.postgresql.geometric.{PGbox, PGcircle, PGline, PGlseg, PGpath, PGpoint, PGpolygon}
import org.postgresql.util.{PGobject, PSQLException}

/**
 * Ported from pgjdbc's GeometricTest.java.
 * Parameterized across BinaryMode (Regular/Force).
 */
class GeometricTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  private def geomFixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB(binaryMode.connProps)
      TestUtil.createTable(c, "testgeometric",
        "boxval box, circleval circle, lsegval lseg, pathval path, polygonval polygon, pointval point, lineval line")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "testgeometric")
      c.close()
  )

  private def checkReadWrite(con: Connection, obj: PGobject, column: String): Unit =
    val insert = con.prepareStatement(s"INSERT INTO testgeometric($column) VALUES (?)")
    insert.setObject(1, obj)
    insert.executeUpdate()
    insert.close()

    val stmt = con.createStatement()
    val rs = stmt.executeQuery(s"SELECT $column FROM testgeometric")
    assert(rs.next())
    TestUtil.assertObjectEquals(rs.getObject(1), obj, "PGObject#equals(rs.getObject)")
    val obj2 = obj.clone().asInstanceOf[PGobject]
    obj2.setValue(rs.getString(1))
    assertEquals(obj2, obj, "PGobject.toString vs rs.getString")
    rs.close()

    stmt.executeUpdate("DELETE FROM testgeometric")
    stmt.close()

  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do

    geomFixture(binaryMode).test(s"testPGbox ($binaryMode)") { con =>
      checkReadWrite(con, new PGbox(1.0, 2.0, 3.0, 4.0), "boxval")
      checkReadWrite(con, new PGbox(-1.0, 2.0, 3.0, 4.0), "boxval")
      checkReadWrite(con, new PGbox(1.0, -2.0, 3.0, 4.0), "boxval")
      checkReadWrite(con, new PGbox(1.0, 2.0, -3.0, 4.0), "boxval")
      checkReadWrite(con, new PGbox(1.0, 2.0, 3.0, -4.0), "boxval")
    }

    geomFixture(binaryMode).test(s"testPGcircle ($binaryMode)") { con =>
      checkReadWrite(con, new PGcircle(1.0, 2.0, 3.0), "circleval")
      checkReadWrite(con, new PGcircle(-1.0, 2.0, 3.0), "circleval")
      checkReadWrite(con, new PGcircle(1.0, -2.0, 3.0), "circleval")
    }

    geomFixture(binaryMode).test(s"testPGlseg ($binaryMode)") { con =>
      checkReadWrite(con, new PGlseg(1.0, 2.0, 3.0, 4.0), "lsegval")
      checkReadWrite(con, new PGlseg(-1.0, 2.0, 3.0, 4.0), "lsegval")
      checkReadWrite(con, new PGlseg(1.0, -2.0, 3.0, 4.0), "lsegval")
      checkReadWrite(con, new PGlseg(1.0, 2.0, -3.0, 4.0), "lsegval")
      checkReadWrite(con, new PGlseg(1.0, 2.0, 3.0, -4.0), "lsegval")
    }

    geomFixture(binaryMode).test(s"testPGpath ($binaryMode)") { con =>
      val points = scala.Array(
        new PGpoint(0.0, 0.0), new PGpoint(0.0, 5.0), new PGpoint(5.0, 5.0),
        new PGpoint(5.0, -5.0), new PGpoint(-5.0, -5.0), new PGpoint(-5.0, 5.0)
      )
      checkReadWrite(con, new PGpath(points, true), "pathval")
      checkReadWrite(con, new PGpath(points, false), "pathval")
    }

    geomFixture(binaryMode).test(s"testPGpolygon ($binaryMode)") { con =>
      val points = scala.Array(
        new PGpoint(0.0, 0.0), new PGpoint(0.0, 5.0), new PGpoint(5.0, 5.0),
        new PGpoint(5.0, -5.0), new PGpoint(-5.0, -5.0), new PGpoint(-5.0, 5.0)
      )
      checkReadWrite(con, new PGpolygon(points), "polygonval")
    }

    geomFixture(binaryMode).test(s"testPGline ($binaryMode)") { con =>
      val columnName = "lineval"

      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_4) then
        // No-arg PGline has A=0, B=0 which PostgreSQL rejects
        val ex = intercept[PSQLException] {
          checkReadWrite(con, new PGline(), columnName)
        }
        assertEquals(ex.getSQLState(), "22P02")

        // Generate a dataset for testing
        val linesToTest = scala.collection.mutable.ListBuffer.empty[PGline]
        var i = 1.0
        while i <= 3.0 do
          // Test the 3-arg constructor (coefficients+constant)
          linesToTest += new PGline(i, 0 - i, 1 / i)
          linesToTest += new PGline(s"{$i,${0 - i},${1 / i}}")
          // Test the 4-arg constructor (x/y coords of two points on the line)
          linesToTest += new PGline(i, 0 - i, 1 / i, 1 / i / i)
          linesToTest += new PGline(i, 0 - i, i, 1 / i / i) // tests vertical line
          // Test 2-arg constructor (2 PGpoints on the line)
          linesToTest += new PGline(new PGpoint(i, 0 - i), new PGpoint(1 / i, 1 / i / i))
          // tests vertical line
          linesToTest += new PGline(new PGpoint(i, 0 - i), new PGpoint(i, 1 / i / i))
          // Test 1-arg constructor (PGlseg on the line)
          linesToTest += new PGline(new PGlseg(i, 0 - i, 1 / i, 1 / i / i))
          linesToTest += new PGline(new PGlseg(i, 0 - i, i, 1 / i / i))
          linesToTest += new PGline(new PGlseg(new PGpoint(i, 0 - i), new PGpoint(1 / i, 1 / i / i)))
          linesToTest += new PGline(new PGlseg(new PGpoint(i, 0 - i), new PGpoint(i, 1 / i / i)))
          i += 0.25

        for testLine <- linesToTest do
          checkReadWrite(con, testLine, columnName)
    }

    geomFixture(binaryMode).test(s"testPGpoint ($binaryMode)") { con =>
      checkReadWrite(con, new PGpoint(1.0, 2.0), "pointval")
    }
