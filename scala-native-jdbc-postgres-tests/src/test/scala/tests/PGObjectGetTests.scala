/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, SQLException}

import org.postgresql.geometric.{PGbox, PGcircle, PGline, PGlseg, PGpath, PGpoint, PGpolygon}
import org.postgresql.util.{PGInterval, PGmoney, PGobject}

/** Ported from pgjdbc's jdbc2/PGObjectGetTest.java. */
class PGObjectGetTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  // Test data: (sqlExpression, type, expected, stringValue)
  private case class TestData(
    sqlExpression: String,
    tpe: Class[_ <: PGobject],
    expected: String,
    stringValue: String | Null
  )

  private val testDataEntries: List[TestData] = List(
    TestData("null::inet", classOf[PGobject], "PGobject(type=inet, value=null)", null),
    TestData("null::box", classOf[PGbox], "PGbox(type=box, value=null)", null),
    TestData("null::circle", classOf[PGcircle], "PGcircle(type=circle, value=null)", null),
    TestData("null::line", classOf[PGline], "PGline(type=line, value=null)", null),
    TestData("null::lseg", classOf[PGlseg], "PGlseg(type=lseg, value=null)", null),
    TestData("null::path", classOf[PGpath], "PGpath(type=path, value=null)", null),
    TestData("null::point", classOf[PGpoint], "PGpoint(type=point, value=null)", null),
    TestData("null::polygon", classOf[PGpolygon], "PGpolygon(type=polygon, value=null)", null),
    TestData("null::money", classOf[PGmoney], "PGmoney(type=money, value=null)", null),
    TestData("null::interval", classOf[PGInterval], "PGInterval(type=interval, value=null)", null)
  )

  private def printObject(obj: Any): String = obj match
    case null => "null"
    case pg: PGobject =>
      s"${pg.getClass.getSimpleName}(type=${pg.getType()}, value=${pg.getValue()})"
    case other => String.valueOf(other)

  private def testGet(
    con: Connection,
    sqlExpr: String,
    expected: String,
    tpe: Class[_ <: PGobject]
  ): Unit =
    val ps = con.prepareStatement(s"select $sqlExpr")
    val rs = ps.executeQuery()
    rs.next()
    assertEquals(
      printObject(rs.getObject(1, tpe)),
      expected,
      s"'$sqlExpr'.getObject(1, ${tpe.getSimpleName}.class)"
    )
    if expected.contains("value=null)") then
      // For some reason we return objects as nulls
      assertEquals(
        rs.getObject(1),
        null,
        s"'select $sqlExpr'.getObject(1)"
      )
    else
      assertEquals(
        printObject(rs.getObject(1)),
        expected,
        s"'select $sqlExpr'.getObject(1)"
      )
    rs.close()
    ps.close()

  for binaryMode <- BinaryMode.values do
    val fixture = FunFixture[Connection](
      setup = _ => TestUtil.openDB(binaryMode.connProps),
      teardown = c => TestUtil.closeDB(c)
    )

    for data <- testDataEntries do
      val typeName = data.tpe.getSimpleName

      // --- getAsPGobject ---
      fixture.test(s"getAsPGobject: ${data.sqlExpression} ($binaryMode)") { con =>
        testGet(con, data.sqlExpression, data.expected, classOf[PGobject])
      }

      // --- getAsPGobjectSubtype ---
      fixture.test(s"getAsPGobjectSubtype: ${data.sqlExpression} as $typeName ($binaryMode)") { con =>
        testGet(con, data.sqlExpression, data.expected, data.tpe)
      }

      // --- getAsString ---
      fixture.test(s"getAsString: ${data.sqlExpression} ($binaryMode)") { con =>
        val ps = con.prepareStatement(s"select ${data.sqlExpression}")
        val rs = ps.executeQuery()
        rs.next()
        assertEquals(
          rs.getString(1),
          data.stringValue,
          s"'${data.sqlExpression}'.getString(1)"
        )
        rs.close()
        ps.close()
      }
