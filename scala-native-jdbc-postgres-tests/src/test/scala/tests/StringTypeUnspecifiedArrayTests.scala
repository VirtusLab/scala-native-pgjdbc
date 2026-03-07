package tests

import java.sql.Connection

import org.postgresql.PGProperty
import org.postgresql.geometric.PGbox

/** Ported from pgjdbc's StringTypeUnspecifiedArrayTest.java. */
class StringTypeUnspecifiedArrayTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private def fixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val props = binaryMode.connProps
      PGProperty.STRING_TYPE.set(props, "unspecified")
      TestUtil.openDB(props)
    ,
    teardown = c =>
      TestUtil.closeDB(c)
  )

  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do

    fixture(binaryMode).test(s"testCreateArrayWithNonCachedType ($binaryMode)".ignore) { con =>
      val in = new scala.Array[PGbox](0)
      val a = con.createArrayOf("box", in.asInstanceOf[scala.Array[AnyRef]])
      assertEquals(a.getBaseType(), 1111)
    }
