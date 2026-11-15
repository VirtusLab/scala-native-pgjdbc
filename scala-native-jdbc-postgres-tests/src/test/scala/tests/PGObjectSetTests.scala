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

  // Test data: (Class, typeName, expected)
  private case class PGObjectTestCase(
    tpe: Class[_ <: PGobject],
    typeName: String,
    expected: String
  )

  private val testCases: List[PGObjectTestCase] = List(
    PGObjectTestCase(classOf[PGobject], "inet", "PGobject(type=inet, value=null)"),
    PGObjectTestCase(classOf[PGbox], "box", "PGbox(type=box, value=null)"),
    PGObjectTestCase(classOf[PGcircle], "circle", "PGcircle(type=circle, value=null)"),
    PGObjectTestCase(classOf[PGline], "line", "PGline(type=line, value=null)"),
    PGObjectTestCase(classOf[PGlseg], "lseg", "PGlseg(type=lseg, value=null)"),
    PGObjectTestCase(classOf[PGpath], "path", "PGpath(type=path, value=null)"),
    PGObjectTestCase(classOf[PGpoint], "point", "PGpoint(type=point, value=null)"),
    PGObjectTestCase(classOf[PGpolygon], "polygon", "PGpolygon(type=polygon, value=null)"),
    PGObjectTestCase(classOf[PGmoney], "money", "PGmoney(type=money, value=null)"),
    PGObjectTestCase(classOf[PGInterval], "interval", "PGInterval(type=interval, value=null)")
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
      fix.test(s"setNullAsPGobject ${tc.typeName} $suffix".ignore) { con =>
        val obj = new PGobject()
        obj.setType(tc.typeName)
        obj.setValue(null)
        assert(obj.isNull(), "IsNull should return true")
        testSet(con, obj, tc.expected, classOf[PGobject])
      }

      // --- setNullAsPGobjectSubtype ---
      if tc.tpe != classOf[PGobject] then
        fix.test(s"setNullAsPGobjectSubtype ${tc.typeName} $suffix".ignore) { con =>
          val obj = tc.tpe.getConstructor().newInstance()
          obj.setValue(null)
          testSet(con, obj, tc.expected, tc.tpe)
        }

  // end for binaryMode
