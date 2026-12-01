/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*

import org.postgresql.geometric.*
import org.postgresql.util.{PGInterval, PGmoney, PGobject}

/** Ported from pgjdbc's jdbc2/PGObjectSetTest.java. */
class PGObjectSetTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private def connFixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ => TestUtil.openDB(binaryMode.connProps),
    teardown = c => TestUtil.closeDB(c)
  )

  // Test data: (Class, typeName, expected). `create` stands in for pgjdbc's
  // `type.getConstructor().newInstance()`: Scala Native has no java.lang.reflect.Constructor.
  private case class PGObjectTestCase(
    tpe: Class[_ <: PGobject],
    typeName: String,
    expected: String,
    create: () => PGobject
  )

  private val testCases: List[PGObjectTestCase] = List(
    PGObjectTestCase(classOf[PGobject], "inet", "PGobject(type=inet, value=null)", () => new PGobject()),
    PGObjectTestCase(classOf[PGbox], "box", "PGbox(type=box, value=null)", () => new PGbox()),
    PGObjectTestCase(classOf[PGcircle], "circle", "PGcircle(type=circle, value=null)", () => new PGcircle()),
    PGObjectTestCase(classOf[PGline], "line", "PGline(type=line, value=null)", () => new PGline()),
    PGObjectTestCase(classOf[PGlseg], "lseg", "PGlseg(type=lseg, value=null)", () => new PGlseg()),
    PGObjectTestCase(classOf[PGpath], "path", "PGpath(type=path, value=null)", () => new PGpath()),
    PGObjectTestCase(classOf[PGpoint], "point", "PGpoint(type=point, value=null)", () => new PGpoint()),
    PGObjectTestCase(classOf[PGpolygon], "polygon", "PGpolygon(type=polygon, value=null)", () => new PGpolygon()),
    PGObjectTestCase(classOf[PGmoney], "money", "PGmoney(type=money, value=null)", () => new PGmoney()),
    PGObjectTestCase(classOf[PGInterval], "interval", "PGInterval(type=interval, value=null)", () => new PGInterval())
  )

  private def printObject(obj: Any): String = obj match
    case pg: PGobject =>
      s"${pg.getClass.getSimpleName}(type=${pg.getType()}, value=${pg.getValue()})"
    case other =>
      String.valueOf(other)

  private def testSet(con: Connection, value: PGobject, expected: String, tpe: Class[_ <: PGobject]): Unit =
    val ps = con.prepareStatement(s"select ?::${value.getType()}")
    ps.setObject(1, value)
    val rs = ps.executeQuery()
    rs.next()
    assertEquals(
      printObject(rs.getObject(1, tpe)),
      expected,
      s"'select ?::${value.getType()}'.withParam(${printObject(value)}).getObject(1, ${tpe.getSimpleName}.class)"
    )
    if expected.contains("value=null)") then
      assertEquals(
        rs.getObject(1),
        null,
        s"'select ?::${value.getType()}'.withParam(${printObject(value)}).getObject(1)"
      )
    else
      assertEquals(
        printObject(rs.getObject(1)),
        expected,
        s"'select ?::${value.getType()}'.withParam(${printObject(value)}).getObject(1)"
      )
    rs.close()
    ps.close()

  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do
    val suffix = s"($binaryMode)"
    val fix = connFixture(binaryMode)

    for tc <- testCases do
      // --- setNullAsPGobject ---
      fix.test(s"setNullAsPGobject ${tc.typeName} $suffix") { con =>
        val obj = new PGobject()
        obj.setType(tc.typeName)
        obj.setValue(null)
        assert(obj.isNull(), "IsNull should return true")
        testSet(con, obj, tc.expected, classOf[PGobject])
      }

      // --- setNullAsPGobjectSubtype ---
      if tc.tpe != classOf[PGobject] then
        fix.test(s"setNullAsPGobjectSubtype ${tc.typeName} $suffix") { con =>
          val obj = tc.create()
          // `create` replaces pgjdbc's reflective construction: check it built the class under test
          assert(obj.getClass eq tc.tpe, s"create() built ${obj.getClass.getName}, expected ${tc.tpe.getName}")
          obj.setValue(null)
          testSet(con, obj, tc.expected, tc.tpe)
        }

  // end for binaryMode
