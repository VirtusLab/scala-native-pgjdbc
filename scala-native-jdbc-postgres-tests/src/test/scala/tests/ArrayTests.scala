package tests

import java.math.BigDecimal
import java.sql.{Array as SqlArray, Connection, PreparedStatement, ResultSet, ResultSetMetaData, SQLException, Statement, Time, Timestamp, Types}
import java.util.ArrayList

import org.postgresql.PGConnection
import org.postgresql.core.{BaseConnection, Oid}
import org.postgresql.geometric.{PGbox, PGpoint}
import org.postgresql.jdbc.{PgArray, PgConnection, PreferQueryMode}
import org.postgresql.util.PSQLException

/**
 * Ported from pgjdbc's ArrayTest.java.
 * Parameterized across BinaryMode (Regular/Force).
 */
class ArrayTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  private def arrayFixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB(binaryMode.connProps)
      TestUtil.createTempTable(c, "arrtest", "intarr int[], decarr decimal(2,1)[], strarr text[]")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "arrtest")
      c.close()
  )

  private def getPreferQueryMode(con: Connection): PreferQueryMode =
    val pg = con.unwrap(classOf[PgConnection])
    if pg != null then pg.getPreferQueryMode() else PreferQueryMode.EXTENDED

  private def escapeString(con: Connection, value: String): String =
    con match
      case pg: PgConnection => pg.escapeString(value)
      case _ => value

  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do

    arrayFixture(binaryMode).test(s"testSetNull ($binaryMode)".ignore) { conn =>
      val pstmt = conn.prepareStatement("INSERT INTO arrtest VALUES (?,?,?)")
      pstmt.setNull(1, Types.ARRAY)
      pstmt.setNull(2, Types.ARRAY)
      pstmt.setNull(3, Types.ARRAY)
      pstmt.executeUpdate()

      pstmt.setObject(1, null, Types.ARRAY)
      pstmt.setObject(2, null)
      pstmt.setObject(3, null)
      pstmt.executeUpdate()

      pstmt.setArray(1, null)
      pstmt.setArray(2, null)
      pstmt.setArray(3, null)
      pstmt.executeUpdate()

      pstmt.close()
    }

    arrayFixture(binaryMode).test(s"testSetPrimitiveObjects ($binaryMode)".ignore) { conn =>
      val stringWithNonAsciiWhiteSpace = "a\u2001b"
      val pstmt = conn.prepareStatement("INSERT INTO arrtest VALUES (?,?,?)")
      pstmt.setObject(1, scala.Array(1, 2, 3), Types.ARRAY)
      pstmt.setObject(2, scala.Array(3.1d, 1.4d), Types.ARRAY)
      pstmt.setObject(3, scala.Array(stringWithNonAsciiWhiteSpace, "f'a", " \tfa\"b  "), Types.ARRAY)
      pstmt.executeUpdate()
      pstmt.close()

      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT intarr, decarr, strarr FROM arrtest")
      assert(rs.next())

      val arr = rs.getArray(1)
      assertEquals(arr.getBaseType(), Types.INTEGER)
      val intarr = arr.getArray().asInstanceOf[scala.Array[Integer]]
      assertEquals(intarr.length, 3)
      assertEquals(intarr(0).intValue(), 1)
      assertEquals(intarr(1).intValue(), 2)
      assertEquals(intarr(2).intValue(), 3)

      val arr2 = rs.getArray(2)
      assertEquals(arr2.getBaseType(), Types.NUMERIC)
      val decarr = arr2.getArray().asInstanceOf[scala.Array[BigDecimal]]
      assertEquals(decarr.length, 2)
      assertEquals(decarr(0), new BigDecimal("3.1"))
      assertEquals(decarr(1), new BigDecimal("1.4"))

      val arr3 = rs.getArray(3)
      assertEquals(arr3.getBaseType(), Types.VARCHAR)
      val strarr = arr3.getArray(2, 2).asInstanceOf[scala.Array[String]]
      assertEquals(strarr.length, 2)
      assertEquals(strarr(0), "f'a")
      assertEquals(strarr(1), " \tfa\"b  ")

      val strarr2 = arr3.getArray().asInstanceOf[scala.Array[String]]
      assertEquals(strarr2(0), stringWithNonAsciiWhiteSpace)

      rs.close()
    }

    arrayFixture(binaryMode).test(s"testIndexAccess ($binaryMode)".ignore) { conn =>
      val origIntArray = scala.Array.ofDim[Int](2, 2, 2)
      val origDblArray = scala.Array.ofDim[Double](2, 2, 2)
      val origStringArray = scala.Array.ofDim[String](2, 2, 2)
      val origIntObjArray = scala.Array.ofDim[Any](2, 2, 2)
      val origDblObjArray = scala.Array.ofDim[Any](2, 2, 2)
      val origStringObjArray = scala.Array.ofDim[Any](2, 2, 2)
      var i = 0
      for x <- 0 until 2; y <- 0 until 2; z <- 0 until 2 do
        origIntArray(x)(y)(z) = i
        origDblArray(x)(y)(z) = i / 10
        origStringArray(x)(y)(z) = i.toString
        origIntObjArray(x)(y)(z) = i
        origDblObjArray(x)(y)(z) = i / 10
        origStringObjArray(x)(y)(z) = i.toString
        i += 1

      // Test 1: primitive arrays
      var pstmt = conn.prepareStatement("INSERT INTO arrtest VALUES (?,?,?)")
      pstmt.setObject(1, origIntArray(0)(0), Types.ARRAY)
      pstmt.setObject(2, origDblArray(0)(0), Types.ARRAY)
      pstmt.setObject(3, origStringArray(0)(0), Types.ARRAY)
      pstmt.executeUpdate()
      pstmt.close()

      var stmt = conn.createStatement()
      var rs = stmt.executeQuery("SELECT intarr[1], decarr[1], strarr[1] FROM arrtest")
      assert(rs.next())

      assertEquals(rs.getInt(1), origIntArray(0)(0)(0))
      assertEquals(rs.getDouble(2), origDblArray(0)(0)(0), 0.001)
      assertEquals(rs.getString(3), origStringArray(0)(0)(0))
      rs.close()
      stmt.close()

      pstmt = conn.prepareStatement("delete from arrtest")
      pstmt.executeUpdate()
      pstmt.close()

      // Test 2: object arrays via createArrayOf (1D)
      pstmt = conn.prepareStatement("INSERT INTO arrtest VALUES (?,?,?)")
      pstmt.setObject(1, conn.createArrayOf("int4", origIntObjArray(0)(0).asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.setObject(2, conn.createArrayOf("float8", origDblObjArray(0)(0).asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.setObject(3, conn.createArrayOf("varchar", origStringObjArray(0)(0).asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.executeUpdate()
      pstmt.close()

      stmt = conn.createStatement()
      rs = stmt.executeQuery("SELECT intarr[1], decarr[1], strarr[1] FROM arrtest")
      assert(rs.next())

      assertEquals(rs.getInt(1), origIntArray(0)(0)(0))
      assertEquals(rs.getDouble(2), origDblArray(0)(0)(0), 0.001)
      assertEquals(rs.getString(3), origStringArray(0)(0)(0))
      rs.close()
      stmt.close()

      pstmt = conn.prepareStatement("delete from arrtest")
      pstmt.executeUpdate()
      pstmt.close()

      // Test 3: 2D arrays via createArrayOf
      pstmt = conn.prepareStatement("INSERT INTO arrtest VALUES (?,?,?)")
      pstmt.setObject(1, conn.createArrayOf("int4", origIntArray(0).asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.setObject(2, conn.createArrayOf("float8", origDblArray(0).asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.setObject(3, conn.createArrayOf("varchar", origStringArray(0).asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.executeUpdate()
      pstmt.close()

      stmt = conn.createStatement()
      rs = stmt.executeQuery("SELECT intarr[1][1], decarr[1][1], strarr[1][1], intarr[2][1], decarr[2][1], strarr[2][1] FROM arrtest")
      assert(rs.next())

      assertEquals(rs.getInt(1), origIntArray(0)(0)(0))
      assertEquals(rs.getDouble(2), origDblArray(0)(0)(0), 0.001)
      assertEquals(rs.getString(3), origStringArray(0)(0)(0))
      assertEquals(rs.getInt(4), origIntArray(0)(1)(0))
      assertEquals(rs.getDouble(5), origDblArray(0)(1)(0), 0.001)
      assertEquals(rs.getString(6), origStringArray(0)(1)(0))
      rs.close()
      stmt.close()

      pstmt = conn.prepareStatement("delete from arrtest")
      pstmt.executeUpdate()
      pstmt.close()

      // Test 4: 2D object arrays via createArrayOf
      pstmt = conn.prepareStatement("INSERT INTO arrtest VALUES (?,?,?)")
      pstmt.setObject(1, conn.createArrayOf("int4", origIntObjArray(0).asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.setObject(2, conn.createArrayOf("float8", origDblObjArray(0).asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.setObject(3, conn.createArrayOf("varchar", origStringObjArray(0).asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.executeUpdate()
      pstmt.close()

      stmt = conn.createStatement()
      rs = stmt.executeQuery("SELECT intarr[1][1], decarr[1][1], strarr[1][1], intarr[2][1], decarr[2][1], strarr[2][1] FROM arrtest")
      assert(rs.next())

      assertEquals(rs.getInt(1), origIntArray(0)(0)(0))
      assertEquals(rs.getDouble(2), origDblArray(0)(0)(0), 0.001)
      assertEquals(rs.getString(3), origStringArray(0)(0)(0))
      assertEquals(rs.getInt(4), origIntArray(0)(1)(0))
      assertEquals(rs.getDouble(5), origDblArray(0)(1)(0), 0.001)
      assertEquals(rs.getString(6), origStringArray(0)(1)(0))
      rs.close()
      stmt.close()

      pstmt = conn.prepareStatement("delete from arrtest")
      pstmt.executeUpdate()
      pstmt.close()

      // Test 5: 3D primitive arrays via createArrayOf
      pstmt = conn.prepareStatement("INSERT INTO arrtest VALUES (?,?,?)")
      pstmt.setObject(1, conn.createArrayOf("int4", origIntArray.asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.setObject(2, conn.createArrayOf("float8", origDblArray.asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.setObject(3, conn.createArrayOf("varchar", origStringArray.asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.executeUpdate()
      pstmt.close()

      stmt = conn.createStatement()
      rs = stmt.executeQuery("SELECT intarr[1][1][1], decarr[1][1][1], strarr[1][1][1], intarr[2][1][1], decarr[2][1][1], strarr[2][1][1] FROM arrtest")
      assert(rs.next())

      assertEquals(rs.getInt(1), origIntArray(0)(0)(0))
      assertEquals(rs.getDouble(2), origDblArray(0)(0)(0), 0.001)
      assertEquals(rs.getString(3), origStringArray(0)(0)(0))
      assertEquals(rs.getInt(4), origIntArray(1)(0)(0))
      assertEquals(rs.getDouble(5), origDblArray(1)(0)(0), 0.001)
      assertEquals(rs.getString(6), origStringArray(1)(0)(0))
      rs.close()
      stmt.close()

      pstmt = conn.prepareStatement("delete from arrtest")
      pstmt.executeUpdate()
      pstmt.close()

      // Test 6: 3D object arrays via createArrayOf
      pstmt = conn.prepareStatement("INSERT INTO arrtest VALUES (?,?,?)")
      pstmt.setObject(1, conn.createArrayOf("int4", origIntObjArray.asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.setObject(2, conn.createArrayOf("float8", origDblObjArray.asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.setObject(3, conn.createArrayOf("varchar", origStringObjArray.asInstanceOf[scala.Array[Object]]), Types.ARRAY)
      pstmt.executeUpdate()
      pstmt.close()

      stmt = conn.createStatement()
      rs = stmt.executeQuery("SELECT intarr[1][1][1], decarr[1][1][1], strarr[1][1][1], intarr[2][1][1], decarr[2][1][1], strarr[2][1][1] FROM arrtest")
      assert(rs.next())

      assertEquals(rs.getInt(1), origIntArray(0)(0)(0))
      assertEquals(rs.getDouble(2), origDblArray(0)(0)(0), 0.001)
      assertEquals(rs.getString(3), origStringArray(0)(0)(0))
      assertEquals(rs.getInt(4), origIntArray(1)(0)(0))
      assertEquals(rs.getDouble(5), origDblArray(1)(0)(0), 0.001)
      assertEquals(rs.getString(6), origStringArray(1)(0)(0))
      rs.close()
      stmt.close()
    }

    arrayFixture(binaryMode).test(s"testSetPrimitiveArraysObjects ($binaryMode)".ignore) { conn =>
      val pstmt = conn.prepareStatement("INSERT INTO arrtest VALUES (?,?,?)")

      val arraySupport = conn.unwrap(classOf[PGConnection])

      pstmt.setArray(1, arraySupport.createArrayOf("int4", scala.Array(1, 2, 3)))
      pstmt.setObject(2, arraySupport.createArrayOf("float8", scala.Array(3.1d, 1.4d)))
      pstmt.setObject(3, arraySupport.createArrayOf("varchar", scala.Array("abc", "f'a", "fa\"b")))

      pstmt.executeUpdate()
      pstmt.close()

      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT intarr, decarr, strarr FROM arrtest")
      assert(rs.next())

      val arr = rs.getArray(1)
      assertEquals(arr.getBaseType(), Types.INTEGER)
      val intarr = arr.getArray().asInstanceOf[scala.Array[Integer]]
      assertEquals(intarr.length, 3)
      assertEquals(intarr(0).intValue(), 1)
      assertEquals(intarr(1).intValue(), 2)
      assertEquals(intarr(2).intValue(), 3)

      val arr2 = rs.getArray(2)
      assertEquals(arr2.getBaseType(), Types.NUMERIC)
      val decarr = arr2.getArray().asInstanceOf[scala.Array[BigDecimal]]
      assertEquals(decarr.length, 2)
      assertEquals(decarr(0), new BigDecimal("3.1"))
      assertEquals(decarr(1), new BigDecimal("1.4"))

      val arr3 = rs.getArray(3)
      assertEquals(arr3.getBaseType(), Types.VARCHAR)
      val strarr = arr3.getArray(2, 2).asInstanceOf[scala.Array[String]]
      assertEquals(strarr.length, 2)
      assertEquals(strarr(0), "f'a")
      assertEquals(strarr(1), "fa\"b")

      intercept[PSQLException] {
        arraySupport.createArrayOf("int4", Integer.valueOf(1))
      }

      rs.close()
    }

    arrayFixture(binaryMode).test(s"testSetArraysWithAnsiTypeNames ($binaryMode)".ignore) { conn =>
      try
        TestUtil.createTempTable(
          conn,
          "ansiarraytest",
          "floats double precision[], " +
            "reals real[], " +
            "varchars character varying(8)[], " +
            "times time without time zone[], " +
            "timestamps timestamp without time zone[], " +
            "timestampstz timestamp with time zone[]"
        )

        val pstmt = conn.prepareStatement("INSERT INTO ansiarraytest VALUES (?,?,?,?,?,?)")

        val arraySupport = conn.unwrap(classOf[PGConnection])

        pstmt.setArray(1, arraySupport.createArrayOf("double precision", scala.Array[AnyRef](java.lang.Double.valueOf(1d), java.lang.Double.valueOf(4d))))
        pstmt.setArray(2, arraySupport.createArrayOf("real", scala.Array[AnyRef](java.lang.Float.valueOf(0f), java.lang.Float.valueOf(3f))))
        pstmt.setObject(3, arraySupport.createArrayOf("character varying", scala.Array("abc", "f'a", "fa\"b")))
        pstmt.setObject(4, arraySupport.createArrayOf("time without time zone",
          scala.Array[AnyRef](Time.valueOf("12:34:56"), Time.valueOf("03:30:25"))))
        pstmt.setObject(5, arraySupport.createArrayOf("timestamp without time zone",
          scala.Array[AnyRef]("2023-09-05 16:21:50", "2012-01-01 13:02:03")))
        pstmt.setObject(6, arraySupport.createArrayOf("timestamp with time zone",
          scala.Array[AnyRef]("1996-01-23 12:00:00-08", "1997-08-16 16:51:00-04")))

        pstmt.executeUpdate()
        pstmt.close()

        val stmt = conn.createStatement()
        val rs = stmt.executeQuery("SELECT floats, reals, varchars, times, timestamps, timestampstz FROM ansiarraytest")
        assert(rs.next())

        val arr1 = rs.getArray(1)
        assertEquals(arr1.getBaseType(), Types.DOUBLE)
        val doubles = arr1.getArray().asInstanceOf[scala.Array[java.lang.Double]]
        assertEquals(doubles.length, 2)
        assertEquals(doubles(0).doubleValue(), 1d, 0.0)
        assertEquals(doubles(1).doubleValue(), 4d, 0.0)

        val arr2 = rs.getArray(2)
        assertEquals(arr2.getBaseType(), Types.REAL)
        val floats = arr2.getArray().asInstanceOf[scala.Array[java.lang.Float]]
        assertEquals(floats.length, 2)
        assertEquals(floats(0).floatValue().toDouble, 0d, 0.0)
        assertEquals(floats(1).floatValue().toDouble, 3d, 0.0)

        val arr3 = rs.getArray(3)
        assertEquals(arr3.getBaseType(), Types.VARCHAR)
        val strings = arr3.getArray().asInstanceOf[scala.Array[String]]
        assertEquals(strings.length, 3)
        assertEquals(strings(0), "abc")
        assertEquals(strings(1), "f'a")
        assertEquals(strings(2), "fa\"b")

        val arr4 = rs.getArray(4)
        assertEquals(arr4.getBaseType(), Types.TIME)
        val times = arr4.getArray().asInstanceOf[scala.Array[Time]]
        assertEquals(times.length, 2)
        assertEquals(times(0), Time.valueOf("12:34:56"))
        assertEquals(times(1), Time.valueOf("03:30:25"))

        val arr5 = rs.getArray(5)
        assertEquals(arr5.getBaseType(), Types.TIMESTAMP)
        val tzarr = arr5.getArray().asInstanceOf[scala.Array[Timestamp]]
        assertEquals(tzarr.length, 2)
        assertEquals(tzarr(0), Timestamp.valueOf("2023-09-05 16:21:50"))
        assertEquals(tzarr(1), Timestamp.valueOf("2012-01-01 13:02:03"))

        val arr6 = rs.getArray(6)
        assertEquals(arr6.getBaseType(), Types.TIMESTAMP)
        val tzarr2 = arr6.getArray().asInstanceOf[scala.Array[Timestamp]]
        assertEquals(tzarr2.length, 2)
        assertEquals(tzarr2(0).getTime(), 822427200000L)
        assertEquals(tzarr2(1).getTime(), 871764660000L)

        rs.close()
      finally
        TestUtil.dropTable(conn, "ansiarraytest")
    }

    arrayFixture(binaryMode).test(s"testSetNullArrays ($binaryMode)".ignore) { conn =>
      val pstmt = conn.prepareStatement("INSERT INTO arrtest VALUES (?,?,?)")

      val arraySupport = conn.unwrap(classOf[PGConnection])

      pstmt.setArray(1, arraySupport.createArrayOf("int4", null))
      pstmt.setObject(2, conn.createArrayOf("float8", null))
      pstmt.setObject(3, arraySupport.createArrayOf("varchar", null))

      pstmt.executeUpdate()
      pstmt.close()

      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT intarr, decarr, strarr FROM arrtest")
      assert(rs.next())

      val arr1 = rs.getArray(1)
      assert(arr1 == null)

      val arr2 = rs.getArray(2)
      assert(arr2 == null)

      val arr3 = rs.getArray(3)
      assert(arr3 == null)

      rs.close()
    }

    arrayFixture(binaryMode).test(s"testRetrieveArrays ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()

      // you need a lot of backslashes to get a double quote in.
      stmt.executeUpdate("INSERT INTO arrtest VALUES ('{1,2,3}','{3.1,1.4}', '"
        + escapeString(conn, "{abc,f'a,\"fa\\\"b\",def, un  quot\u000B \u2001 \r}") + "')")

      val rs = stmt.executeQuery("SELECT intarr, decarr, strarr FROM arrtest")
      assert(rs.next())

      val arr = rs.getArray(1)
      assertEquals(arr.getBaseType(), Types.INTEGER)
      val intarr = arr.getArray().asInstanceOf[scala.Array[Integer]]
      assertEquals(intarr.length, 3)
      assertEquals(intarr(0).intValue(), 1)
      assertEquals(intarr(1).intValue(), 2)
      assertEquals(intarr(2).intValue(), 3)

      val arr2 = rs.getArray(2)
      assertEquals(arr2.getBaseType(), Types.NUMERIC)
      val decarr = arr2.getArray().asInstanceOf[scala.Array[BigDecimal]]
      assertEquals(decarr.length, 2)
      assertEquals(decarr(0), new BigDecimal("3.1"))
      assertEquals(decarr(1), new BigDecimal("1.4"))

      val arr3 = rs.getArray(3)
      assertEquals(arr3.getBaseType(), Types.VARCHAR)
      val strarr = arr3.getArray(2, 2).asInstanceOf[scala.Array[String]]
      assertEquals(strarr.length, 2)
      assertEquals(strarr(0), "f'a")
      assertEquals(strarr(1), "fa\"b")

      val strarr2 = arr3.getArray().asInstanceOf[scala.Array[String]]
      assertEquals(strarr2.length, 5)
      assertEquals(strarr2(4), "un  quot\u000B \u2001")

      rs.close()
      stmt.close()
    }

    arrayFixture(binaryMode).test(s"testRetrieveResultSets ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()

      val stringWithNonAsciiWhiteSpace = "a\u2001b"
      stmt.executeUpdate("INSERT INTO arrtest VALUES ('{1,2,3}','{3.1,1.4}', '"
        + escapeString(conn, "{\"a\u2001b\",f'a,\"fa\\\"b\",def}") + "')")

      val rs = stmt.executeQuery("SELECT intarr, decarr, strarr FROM arrtest")
      assert(rs.next())

      val arr = rs.getArray(1)
      assertEquals(arr.getBaseType(), Types.INTEGER)
      val arrrs = arr.getResultSet()
      assert(arrrs.next())
      assertEquals(arrrs.getInt(1), 1)
      assertEquals(arrrs.getInt(2), 1)
      assert(arrrs.next())
      assertEquals(arrrs.getInt(1), 2)
      assertEquals(arrrs.getInt(2), 2)
      assert(arrrs.next())
      assertEquals(arrrs.getInt(1), 3)
      assertEquals(arrrs.getInt(2), 3)
      assert(!arrrs.next())
      assert(arrrs.previous())
      assertEquals(arrrs.getInt(2), 3)
      arrrs.first()
      assertEquals(arrrs.getInt(2), 1)
      arrrs.close()

      val arr2 = rs.getArray(2)
      assertEquals(arr2.getBaseType(), Types.NUMERIC)
      val arrrs2 = arr2.getResultSet()
      assert(arrrs2.next())
      assertEquals(arrrs2.getBigDecimal(2), new BigDecimal("3.1"))
      assert(arrrs2.next())
      assertEquals(arrrs2.getBigDecimal(2), new BigDecimal("1.4"))
      arrrs2.close()

      val arr3 = rs.getArray(3)
      assertEquals(arr3.getBaseType(), Types.VARCHAR)
      val arrrs3 = arr3.getResultSet(2, 2)
      assert(arrrs3.next())
      assertEquals(arrrs3.getInt(1), 2)
      assertEquals(arrrs3.getString(2), "f'a")
      assert(arrrs3.next())
      assertEquals(arrrs3.getInt(1), 3)
      assertEquals(arrrs3.getString(2), "fa\"b")
      assert(!arrrs3.next())
      arrrs3.close()

      val arrrs4 = arr3.getResultSet(1, 1)
      assert(arrrs4.next())
      assertEquals(arrrs4.getInt(1), 1)
      assertEquals(arrrs4.getString(2), stringWithNonAsciiWhiteSpace)
      assert(!arrrs4.next())
      arrrs4.close()

      rs.close()
      stmt.close()
    }

    arrayFixture(binaryMode).test(s"testMultiDimensionalArrayRetrieveResultSets ($binaryMode)".ignore) { conn =>
      val origIntArray = scala.Array.ofDim[Int](3, 2, 1)
      var i = 0
      for x <- 0 until 3; y <- 0 until 2; z <- 0 until 1 do
        origIntArray(x)(y)(z) = i
        i += 1

      val pstmt = conn.prepareStatement("INSERT INTO arrtest(intarr) VALUES (?)")
      pstmt.setObject(1, origIntArray, Types.ARRAY)
      pstmt.executeUpdate()
      pstmt.close()

      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT intarr FROM arrtest")
      assert(rs.next())

      // {{{0},{1}},{{2},{3}},{{4},{5}}}
      val arr = rs.getArray(1)
      assertEquals(arr.getBaseType(), Types.INTEGER)
      val arrrs = arr.getResultSet()
      assert(arrrs.next())
      // {{0},{1}}
      assertEquals(arrrs.getInt(1), 1)
      val arr1 = arrrs.getArray(2)
      val arr1rs = arr1.getResultSet()
      assert(arr1rs.next())
      // {0}
      assertEquals(arr1rs.getInt(1), 1)
      val arr11 = arr1rs.getArray(2)
      val arr11rs = arr11.getResultSet()
      assert(arr11rs.next())
      assertEquals(arr11rs.getInt(1), 1)
      assertEquals(arr11rs.getInt(2), 0)
      assert(!arr11rs.next())
      arr11rs.close()
      assert(arr1rs.next())
      // {1}
      assertEquals(arr1rs.getInt(1), 2)
      val arr12 = arr1rs.getArray(2)
      val arr12rs = arr12.getResultSet()
      assert(arr12rs.next())
      assertEquals(arr12rs.getInt(1), 1)
      assertEquals(arr12rs.getInt(2), 1)
      assert(!arr12rs.next())
      arr12rs.close()
      assert(!arr1rs.next())
      arr1rs.close()
      assert(arrrs.next())

      // {{2},{3}}
      assertEquals(arrrs.getInt(1), 2)
      val arr2 = arrrs.getArray(2)
      val arr2rs = arr2.getResultSet()
      assert(arr2rs.next())
      // {2}
      assertEquals(arr2rs.getInt(1), 1)
      val arr21 = arr2rs.getArray(2)
      val arr21rs = arr21.getResultSet()
      assert(arr21rs.next())
      assertEquals(arr21rs.getInt(1), 1)
      assertEquals(arr21rs.getInt(2), 2)
      assert(!arr21rs.next())
      arr21rs.close()
      assert(arr2rs.next())
      // {3}
      assertEquals(arr2rs.getInt(1), 2)
      val arr22 = arr2rs.getArray(2)
      val arr22rs = arr22.getResultSet()
      assert(arr22rs.next())
      assertEquals(arr22rs.getInt(1), 1)
      assertEquals(arr22rs.getInt(2), 3)
      assert(!arr22rs.next())
      arr22rs.close()
      assert(!arr2rs.next())
      arr2rs.close()
      assert(arrrs.next())

      // {{4},{5}}
      assertEquals(arrrs.getInt(1), 3)
      val arr3 = arrrs.getArray(2)
      val arr3rs = arr3.getResultSet()
      assert(arr3rs.next())
      // {4}
      assertEquals(arr3rs.getInt(1), 1)
      val arr31 = arr3rs.getArray(2)
      val arr31rs = arr31.getResultSet()
      assert(arr31rs.next())
      assertEquals(arr31rs.getInt(1), 1)
      assertEquals(arr31rs.getInt(2), 4)
      assert(!arr31rs.next())
      arr31rs.close()
      assert(arr3rs.next())
      // {5}
      assertEquals(arr3rs.getInt(1), 2)
      val arr32 = arr3rs.getArray(2)
      val arr32rs = arr32.getResultSet()
      assert(arr32rs.next())
      assertEquals(arr32rs.getInt(1), 1)
      assertEquals(arr32rs.getInt(2), 5)
      assert(!arr32rs.next())
      arr32rs.close()
      assert(!arr3rs.next())
      arr3rs.close()
      assert(!arrrs.next())
      arrrs.close()

      rs.close()
      stmt.close()
    }

    arrayFixture(binaryMode).test(s"testSetArray ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()
      val arrRS = stmt.executeQuery("SELECT '{1,2,3}'::int4[]")
      assert(arrRS.next())
      val arr = arrRS.getArray(1)
      arrRS.close()
      stmt.close()

      val pstmt = conn.prepareStatement("INSERT INTO arrtest(intarr) VALUES (?)")
      pstmt.setArray(1, arr)
      pstmt.executeUpdate()

      pstmt.setObject(1, arr, Types.ARRAY)
      pstmt.executeUpdate()

      pstmt.setObject(1, arr)
      pstmt.executeUpdate()

      pstmt.close()

      val select = conn.createStatement()
      val rs = select.executeQuery("SELECT intarr FROM arrtest")
      var resultCount = 0
      while rs.next() do
        resultCount += 1
        val result = rs.getArray(1)
        assertEquals(result.getBaseType(), Types.INTEGER)
        assertEquals(result.getBaseTypeName(), "int4")

        val intarr = result.getArray().asInstanceOf[scala.Array[Integer]]
        assertEquals(intarr.length, 3)
        assertEquals(intarr(0).intValue(), 1)
        assertEquals(intarr(1).intValue(), 2)
        assertEquals(intarr(2).intValue(), 3)
      assertEquals(resultCount, 3)
    }

    arrayFixture(binaryMode).test(s"testNonStandardBounds ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()
      stmt.executeUpdate("INSERT INTO arrtest (intarr) VALUES ('{1,2,3}')")
      stmt.executeUpdate("UPDATE arrtest SET intarr[0] = 0")
      val rs = stmt.executeQuery("SELECT intarr FROM arrtest")
      assert(rs.next())
      val result = rs.getArray(1)
      val intarr = result.getArray().asInstanceOf[scala.Array[Integer]]
      assertEquals(intarr.length, 4)
      for i <- 0 until intarr.length do
        assertEquals(intarr(i).intValue(), i)
    }

    arrayFixture(binaryMode).test(s"testMultiDimensionalArray ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT '{{1,2},{3,4}}'::int[]")
      assert(rs.next())
      val arr = rs.getArray(1)
      val oa = arr.getArray().asInstanceOf[scala.Array[Object]]
      assertEquals(oa.length, 2)
      val i0 = oa(0).asInstanceOf[scala.Array[Integer]]
      assertEquals(i0.length, 2)
      assertEquals(i0(0).intValue(), 1)
      assertEquals(i0(1).intValue(), 2)
      val i1 = oa(1).asInstanceOf[scala.Array[Integer]]
      assertEquals(i1.length, 2)
      assertEquals(i1(0).intValue(), 3)
      assertEquals(i1(1).intValue(), 4)
      rs.close()
      stmt.close()
    }

    arrayFixture(binaryMode).test(s"testNullValues ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT ARRAY[1,NULL,3]")
      assert(rs.next())
      val arr = rs.getArray(1)
      val i = arr.getArray().asInstanceOf[scala.Array[Integer]]
      assertEquals(i.length, 3)
      assertEquals(i(0).intValue(), 1)
      assert(i(1) == null)
      assertEquals(i(2).intValue(), 3)
    }

    arrayFixture(binaryMode).test(s"testNullFieldString ($binaryMode)".ignore) { conn =>
      val arr = new PgArray(conn.asInstanceOf[BaseConnection], 1, null.asInstanceOf[String])
      assert(arr.toString() == null)
    }

    arrayFixture(binaryMode).test(s"testDirectFieldString ($binaryMode)".ignore) { conn =>
      val arr = new PgArray(conn.asInstanceOf[BaseConnection], Oid.VARCHAR_ARRAY,
        "{\" lead\t\",  unquot\u000B \u2001 \r, \" \fnew \n \"\t, \f\" \" }")
      val array = arr.getArray().asInstanceOf[scala.Array[String]]
      assertEquals(array.length, 4)
      assertEquals(array(0), " lead\t")
      assertEquals(array(2), " \fnew \n ")
      assertEquals(array(3), " ")

      // PostgreSQL drops leading and trailing whitespace, so does the driver
      assertEquals(array(1), "unquot\u2001")
    }

    arrayFixture(binaryMode).test(s"testStringEscaping ($binaryMode)".ignore) { conn =>
      val stringArray = "{f'a,\"fa\\\"b\",def, un  quot\u000B \u2001 \r, someString }"

      val stmt = conn.createStatement()
      try
        stmt.executeUpdate("INSERT INTO arrtest VALUES (NULL, NULL, '" + escapeString(conn, stringArray) + "')")

        val rs = stmt.executeQuery("SELECT strarr FROM arrtest")
        assert(rs.next())

        val arr = rs.getArray(1)
        assertEquals(arr.getBaseType(), Types.VARCHAR)
        val strarr = arr.getArray().asInstanceOf[scala.Array[String]]
        assertEquals(strarr.length, 5)
        assertEquals(strarr(0), "f'a")
        assertEquals(strarr(1), "fa\"b")
        assertEquals(strarr(2), "def")
        assertEquals(strarr(3), "un  quot\u000B \u2001")
        assertEquals(strarr(4), "someString")

        rs.close()
      finally
        stmt.close()

      val directArray = new PgArray(conn.asInstanceOf[BaseConnection], Oid.VARCHAR_ARRAY, stringArray)
      val actual = directArray.getArray().asInstanceOf[scala.Array[String]]
      assertEquals(actual.length, 5)
      assertEquals(actual(0), "f'a")
      assertEquals(actual(1), "fa\"b")
      assertEquals(actual(2), "def")
      assertEquals(actual(4), "someString")

      // the driver strips out ascii white spaces from an unescaped string
      assertEquals(actual(3), "unquot\u2001")
    }

    arrayFixture(binaryMode).test(s"testUnknownArrayType ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT relacl FROM pg_class WHERE relacl IS NOT NULL LIMIT 1")
      val rsmd = rs.getMetaData()
      assertEquals(rsmd.getColumnType(1), Types.ARRAY)

      assert(rs.next())
      val arr = rs.getArray(1)
      assertEquals(arr.getBaseTypeName(), "aclitem")

      val arrRS = arr.getResultSet()
      val arrRSMD = arrRS.getMetaData()
      assertEquals(arrRSMD.getColumnTypeName(2), "aclitem")
    }

    arrayFixture(binaryMode).test(s"testRecursiveResultSets ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT '{{1,2},{3,4}}'::int[]")
      assert(rs.next())
      val arr = rs.getArray(1)

      val arrRS = arr.getResultSet()
      val arrRSMD = arrRS.getMetaData()
      assertEquals(arrRSMD.getColumnType(2), Types.ARRAY)
      assertEquals(arrRSMD.getColumnTypeName(2), "_int4")

      assert(arrRS.next())
      assertEquals(arrRS.getInt(1), 1)
      val a1 = arrRS.getArray(2)
      val a1RS = a1.getResultSet()
      val a1RSMD = a1RS.getMetaData()
      assertEquals(a1RSMD.getColumnType(2), Types.INTEGER)
      assertEquals(a1RSMD.getColumnTypeName(2), "int4")

      assert(a1RS.next())
      assertEquals(a1RS.getInt(2), 1)
      assert(a1RS.next())
      assertEquals(a1RS.getInt(2), 2)
      assert(!a1RS.next())
      a1RS.close()

      assert(arrRS.next())
      assertEquals(arrRS.getInt(1), 2)
      val a2 = arrRS.getArray(2)
      val a2RS = a2.getResultSet()

      assert(a2RS.next())
      assertEquals(a2RS.getInt(2), 3)
      assert(a2RS.next())
      assertEquals(a2RS.getInt(2), 4)
      assert(!a2RS.next())
      a2RS.close()

      arrRS.close()
      rs.close()
      stmt.close()
    }

    arrayFixture(binaryMode).test(s"testNullString ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT '{a,NULL}'::text[]")
      assert(rs.next())
      val arr = rs.getArray(1)

      val s = arr.getArray().asInstanceOf[scala.Array[String]]
      assertEquals(s.length, 2)
      assertEquals(s(0), "a")
      assert(s(1) == null)
    }

    arrayFixture(binaryMode).test(s"testEscaping ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()
      val sql = "SELECT E'{{c\\\\\"d, ''}, {\"\\\\\\\\\",\"''\"}}'::text[]"

      val rs = stmt.executeQuery(sql)
      assert(rs.next())

      val arr = rs.getArray(1)
      val s = arr.getArray().asInstanceOf[scala.Array[scala.Array[String]]]
      assertEquals(s(0)(0), "c\"d")
      assertEquals(s(0)(1), "'")
      assertEquals(s(1)(0), "\\")
      assertEquals(s(1)(1), "'")

      val arrRS = arr.getResultSet()

      assert(arrRS.next())
      val a1 = arrRS.getArray(2)
      val rs1 = a1.getResultSet()
      assert(rs1.next())
      assertEquals(rs1.getString(2), "c\"d")
      assert(rs1.next())
      assertEquals(rs1.getString(2), "'")
      assert(!rs1.next())

      assert(arrRS.next())
      val a2 = arrRS.getArray(2)
      val rs2 = a2.getResultSet()
      assert(rs2.next())
      assertEquals(rs2.getString(2), "\\")
      assert(rs2.next())
      assertEquals(rs2.getString(2), "'")
      assert(!rs2.next())
    }

    arrayFixture(binaryMode).test(s"testWriteMultiDimensional ($binaryMode)".ignore) { conn =>
      var stmt = conn.createStatement()
      var rs = stmt.executeQuery("SELECT '{{1,2},{3,4}}'::int[]")
      assert(rs.next())
      var arr = rs.getArray(1)
      rs.close()
      stmt.close()

      val preferQueryMode = getPreferQueryMode(conn)
      val sql = if preferQueryMode == PreferQueryMode.SIMPLE then "SELECT ?::int[]" else "SELECT ?"
      val pstmt = conn.prepareStatement(sql)
      pstmt.setArray(1, arr)
      rs = pstmt.executeQuery()
      assert(rs.next())
      arr = rs.getArray(1)

      val i = arr.getArray().asInstanceOf[scala.Array[scala.Array[Integer]]]
      assertEquals(i(0)(0).intValue(), 1)
      assertEquals(i(0)(1).intValue(), 2)
      assertEquals(i(1)(0).intValue(), 3)
      assertEquals(i(1)(1).intValue(), 4)
    }

    arrayFixture(binaryMode).test(s"testNonStandardDelimiter ($binaryMode)".ignore) { conn =>
      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT '{(3,4),(1,2);(7,8),(5,6)}'::box[]")
      assert(rs.next())
      val arr = rs.getArray(1)

      val arrRS = arr.getResultSet()

      assert(arrRS.next())
      val box1 = arrRS.getObject(2).asInstanceOf[PGbox]
      val p1 = box1.point(0)
      assertEquals(p1.x, 3.0, 0.001)
      assertEquals(p1.y, 4.0, 0.001)

      assert(arrRS.next())
      val box2 = arrRS.getObject(2).asInstanceOf[PGbox]
      val p2 = box2.point(1)
      assertEquals(p2.x, 5.0, 0.001)
      assertEquals(p2.y, 6.0, 0.001)

      assert(!arrRS.next())
    }

    arrayFixture(binaryMode).test(s"testEmptyArray ($binaryMode)".ignore) { conn =>
      val pstmt = conn.prepareStatement("SELECT '{}'::int[]")
      val rs = pstmt.executeQuery()

      while rs.next() do
        val array = rs.getArray(1)
        if !rs.wasNull() then
          val ars = array.getResultSet()
          assertEquals(
            ars.getMetaData().getColumnType(1),
            Types.INTEGER,
            "get columntype should return Types.INTEGER"
          )
    }
