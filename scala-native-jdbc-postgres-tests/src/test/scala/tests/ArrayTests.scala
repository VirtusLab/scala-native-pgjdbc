/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.math.BigDecimal
import java.sql.{Array as SqlArray, Connection, PreparedStatement, ResultSet, ResultSetMetaData, SQLException, Statement, Time, Timestamp, Types}
import java.util.{ArrayList, UUID}

import org.postgresql.PGConnection
import org.postgresql.core.{BaseConnection, Oid, ServerVersion}
import org.postgresql.geometric.{PGbox, PGpoint}
import org.postgresql.jdbc.{PgArray, PgConnection, PreferQueryMode}
import org.postgresql.util.{PGobject, PGtokenizer, PSQLException}

/**
 * Ported from pgjdbc's ArrayTest.java (jdbc2 package), followed by the tests of pgjdbc's
 * org.postgresql.test.jdbc4.ArrayTest (same class name, merged here as BlobTests merges jdbc4.BlobTest).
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

    arrayFixture(binaryMode).test(s"testSetNull ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testSetPrimitiveObjects ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testIndexAccess ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testSetPrimitiveArraysObjects ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testSetArraysWithAnsiTypeNames ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testSetNullArrays ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testRetrieveArrays ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testRetrieveResultSets ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testMultiDimensionalArrayRetrieveResultSets ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testSetArray ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testNonStandardBounds ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testMultiDimensionalArray ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testNullValues ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testNullFieldString ($binaryMode)") { conn =>
      val arr = new PgArray(conn.asInstanceOf[BaseConnection], 1, null.asInstanceOf[String])
      assert(arr.toString() == null)
    }

    arrayFixture(binaryMode).test(s"testDirectFieldString ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testStringEscaping ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testUnknownArrayType ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testRecursiveResultSets ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testNullString ($binaryMode)") { conn =>
      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT '{a,NULL}'::text[]")
      assert(rs.next())
      val arr = rs.getArray(1)

      val s = arr.getArray().asInstanceOf[scala.Array[String]]
      assertEquals(s.length, 2)
      assertEquals(s(0), "a")
      assert(s(1) == null)
    }

    arrayFixture(binaryMode).test(s"testEscaping ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testWriteMultiDimensional ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testNonStandardDelimiter ($binaryMode)") { conn =>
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

    arrayFixture(binaryMode).test(s"testEmptyArray ($binaryMode)") { conn =>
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

  // --- JDBC4 tests (from org.postgresql.test.jdbc4.ArrayTest) ---

  private def jdbc4Fixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB(binaryMode.connProps)
      TestUtil.createTable(
        c,
        "arrtest",
        "intarr int[], decarr decimal(2,1)[], strarr text[]"
          + (if TestUtil.haveMinimumServerVersion(c, ServerVersion.v8_3) then ", uuidarr uuid[]" else "")
          + ", floatarr float8[]"
          + ", intarr2 int4[][]"
      )
      TestUtil.createTable(c, "arrcompprnttest", "id serial, name character(10)")
      TestUtil.createTable(
        c,
        "arrcompchldttest",
        "id serial, name character(10), description character varying, parent integer"
      )
      TestUtil.createTable(c, "\"CorrectCasing\"", "id serial")
      TestUtil.createTable(c, "\"Evil.Table\"", "id serial")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "arrtest")
      TestUtil.dropTable(c, "arrcompprnttest")
      TestUtil.dropTable(c, "arrcompchldttest")
      TestUtil.dropTable(c, "\"CorrectCasing\"")
      // pgjdbc leaves "Evil.Table" behind (createTable drops it first on the next run); drop it here so
      // the shared database stays clean.
      TestUtil.dropTable(c, "\"Evil.Table\"")
      c.close()
  )

  private def assertBytesEquals(actual: scala.Array[Byte], expected: scala.Array[Byte]): Unit =
    assert(
      java.util.Arrays.equals(expected, actual),
      s"expected: ${java.util.Arrays.toString(expected)} but was: ${java.util.Arrays.toString(actual)}"
    )

  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do

    jdbc4Fixture(binaryMode).test(s"testCreateArrayOfBool ($binaryMode)") { conn =>
      val pstmt = conn.prepareStatement("SELECT ?::bool[]")
      pstmt.setArray(1, conn.unwrap(classOf[PgConnection]).createArrayOf("boolean", scala.Array(true, true, false)))

      val rs = pstmt.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)
      val out = arr.getArray().asInstanceOf[scala.Array[java.lang.Boolean]]

      assertEquals(out.length, 3)
      assertEquals(out(0), java.lang.Boolean.TRUE)
      assertEquals(out(1), java.lang.Boolean.TRUE)
      assertEquals(out(2), java.lang.Boolean.FALSE)
    }

    jdbc4Fixture(binaryMode).test(s"testCreateArrayOfInt ($binaryMode)") { conn =>
      val pstmt = conn.prepareStatement("SELECT ?::int[]")
      val in = new scala.Array[Integer](3)
      in(0) = 0
      in(1) = -1
      in(2) = 2
      pstmt.setArray(1, conn.createArrayOf("int4", in.asInstanceOf[scala.Array[Object]]))

      val rs = pstmt.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)
      val out = arr.getArray().asInstanceOf[scala.Array[Integer]]

      assertEquals(out.length, 3)
      assertEquals(out(0).intValue(), 0)
      assertEquals(out(1).intValue(), -1)
      assertEquals(out(2).intValue(), 2)
    }

    jdbc4Fixture(binaryMode).test(s"testCreateArrayOfBytes ($binaryMode)") { conn =>
      val pstmt = conn.prepareStatement("SELECT ?::bytea[]")
      val in: scala.Array[scala.Array[Byte]] =
        scala.Array(scala.Array[Byte](0x01, 0xff.toByte, 0x12), scala.Array[Byte](), scala.Array[Byte](0xac.toByte, 0xe4.toByte), null)
      val createdArray = conn.createArrayOf("bytea", in.asInstanceOf[scala.Array[Object]])

      val inCopy = createdArray.getArray().asInstanceOf[scala.Array[scala.Array[Byte]]]

      assertEquals(inCopy.length, 4)

      assertBytesEquals(inCopy(0), in(0))
      assertBytesEquals(inCopy(1), in(1))
      assertBytesEquals(inCopy(2), in(2))
      assertBytesEquals(inCopy(3), in(3))
      assert(inCopy(3) == null)

      pstmt.setArray(1, createdArray)

      val rs = pstmt.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)

      val out = arr.getArray().asInstanceOf[scala.Array[scala.Array[Byte]]]

      assertEquals(out.length, 4)

      assertBytesEquals(out(0), in(0))
      assertBytesEquals(out(1), in(1))
      assertBytesEquals(out(2), in(2))
      assertBytesEquals(out(3), in(3))
      assert(out(3) == null)
    }

    jdbc4Fixture(binaryMode).test(s"testCreateArrayOfBytesFromString ($binaryMode)") { conn =>
      assume(
        TestUtil.haveMinimumServerVersion(conn, ServerVersion.v9_0),
        "support for bytea[] as string requires hex string support from 9.0"
      )

      val pstmt = conn.prepareStatement("SELECT ?::bytea[]")
      val in: scala.Array[scala.Array[Byte]] =
        scala.Array(scala.Array[Byte](0x01, 0xff.toByte, 0x12), scala.Array[Byte](), scala.Array[Byte](0xac.toByte, 0xe4.toByte), null)

      pstmt.setString(1, "{\"\\\\x01ff12\",\"\\\\x\",\"\\\\xace4\",NULL}")

      val rs = pstmt.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)

      val out = arr.getArray().asInstanceOf[scala.Array[scala.Array[Byte]]]

      assertEquals(out.length, 4)

      assertBytesEquals(out(0), in(0))
      assertBytesEquals(out(1), in(1))
      assertBytesEquals(out(2), in(2))
      assertBytesEquals(out(3), in(3))
      assert(out(3) == null)
    }

    jdbc4Fixture(binaryMode).test(s"testCreateArrayOfSmallInt ($binaryMode)") { conn =>
      val pstmt = conn.prepareStatement("SELECT ?::smallint[]")
      val in = new scala.Array[java.lang.Short](3)
      in(0) = 0.toShort
      in(1) = (-1).toShort
      in(2) = 2.toShort
      pstmt.setArray(1, conn.createArrayOf("int2", in.asInstanceOf[scala.Array[Object]]))

      val rs = pstmt.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)
      val out = arr.getArray().asInstanceOf[scala.Array[java.lang.Short]]

      assertEquals(out.length, 3)
      assertEquals(out(0).shortValue(), 0.toShort)
      assertEquals(out(1).shortValue(), (-1).toShort)
      assertEquals(out(2).shortValue(), 2.toShort)
    }

    jdbc4Fixture(binaryMode).test(s"testCreateArrayOfMultiString ($binaryMode)") { conn =>
      val pstmt = conn.prepareStatement("SELECT ?::text[]")
      val in = scala.Array.ofDim[String](2, 2)
      in(0)(0) = "a"
      in(0)(1) = ""
      in(1)(0) = "\\"
      in(1)(1) = "\"\\'z"
      pstmt.setArray(1, conn.createArrayOf("text", in.asInstanceOf[scala.Array[Object]]))

      val rs = pstmt.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)
      val out = arr.getArray().asInstanceOf[scala.Array[scala.Array[String]]]

      assertEquals(out.length, 2)
      assertEquals(out(0).length, 2)
      assertEquals(out(0)(0), "a")
      assertEquals(out(0)(1), "")
      assertEquals(out(1)(0), "\\")
      assertEquals(out(1)(1), "\"\\'z")
    }

    jdbc4Fixture(binaryMode).test(s"testCreateArrayOfMultiJson ($binaryMode)") { conn =>
      if TestUtil.haveMinimumServerVersion(conn, ServerVersion.v9_2) then
        val pstmt = conn.prepareStatement("SELECT ?::json[]")
        val p1 = new PGobject()
        p1.setType("json")
        p1.setValue("{\"x\": 10}")

        val p2 = new PGobject()
        p2.setType("json")
        p2.setValue("{\"x\": 20}")
        val in: scala.Array[PGobject] = scala.Array(p1, p2)
        pstmt.setArray(1, conn.createArrayOf("json", in.asInstanceOf[scala.Array[Object]]))

        val rs = pstmt.executeQuery()
        assert(rs.next())
        val arr = rs.getArray(1)
        val arrRs = arr.getResultSet()
        assert(arrRs.next())
        TestUtil.assertObjectEquals(arrRs.getObject(2), in(0): Object)

        assert(arrRs.next())
        TestUtil.assertObjectEquals(arrRs.getObject(2), in(1): Object)
    }

    jdbc4Fixture(binaryMode).test(s"testCreateArrayWithNonStandardDelimiter ($binaryMode)") { conn =>
      val in = new scala.Array[PGbox](2)
      in(0) = new PGbox(1, 2, 3, 4)
      in(1) = new PGbox(5, 6, 7, 8)

      val pstmt = conn.prepareStatement("SELECT ?::box[]")
      pstmt.setArray(1, conn.createArrayOf("box", in.asInstanceOf[scala.Array[Object]]))
      val rs = pstmt.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)
      val arrRs = arr.getResultSet()
      assert(arrRs.next())
      TestUtil.assertObjectEquals(arrRs.getObject(2), in(0): Object)
      assert(arrRs.next())
      TestUtil.assertObjectEquals(arrRs.getObject(2), in(1): Object)
      assert(!arrRs.next())
    }

    jdbc4Fixture(binaryMode).test(s"testCreateArrayOfNull ($binaryMode)") { conn =>
      // We must provide the type information for V2 protocol
      val sql = if getPreferQueryMode(conn) == PreferQueryMode.SIMPLE then "SELECT ?::int8[]" else "SELECT ?"

      val pstmt = conn.prepareStatement(sql)
      val in = new scala.Array[String](2)
      in(0) = null
      in(1) = null
      pstmt.setArray(1, conn.createArrayOf("int8", in.asInstanceOf[scala.Array[Object]]))

      val rs = pstmt.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)
      val out = arr.getArray().asInstanceOf[scala.Array[java.lang.Long]]

      assertEquals(out.length, 2)
      assert(out(0) == null)
      assert(out(1) == null)
    }

    jdbc4Fixture(binaryMode).test(s"testCreateEmptyArrayOfIntViaAlias ($binaryMode)") { conn =>
      val pstmt = conn.prepareStatement("SELECT ?::int[]")
      val in = new scala.Array[Integer](0)
      pstmt.setArray(1, conn.createArrayOf("integer", in.asInstanceOf[scala.Array[Object]]))

      val rs = pstmt.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)
      val out = arr.getArray().asInstanceOf[scala.Array[Integer]]

      assertEquals(out.length, 0)

      val arrRs = arr.getResultSet()
      assert(!arrRs.next())
    }

    jdbc4Fixture(binaryMode).test(s"testCreateArrayWithoutServer ($binaryMode)") { conn =>
      val in = scala.Array.ofDim[String](2, 2)
      in(0)(0) = "a"
      in(0)(1) = ""
      in(1)(0) = "\\"
      in(1)(1) = "\"\\'z"

      val arr = conn.createArrayOf("varchar", in.asInstanceOf[scala.Array[Object]])
      val out = arr.getArray().asInstanceOf[scala.Array[scala.Array[String]]]

      assertEquals(out.length, 2)
      assertEquals(out(0).length, 2)
      assertEquals(out(0)(0), "a")
      assertEquals(out(0)(1), "")
      assertEquals(out(1)(0), "\\")
      assertEquals(out(1)(1), "\"\\'z")
    }

    jdbc4Fixture(binaryMode).test(s"testCreatePrimitiveArray ($binaryMode)") { conn =>
      val in = scala.Array.ofDim[Double](2, 2)
      in(0)(0) = 3.5
      in(0)(1) = -4.5
      in(1)(0) = 10.0 / 3
      in(1)(1) = 77

      val arr = conn.createArrayOf("float8", in.asInstanceOf[scala.Array[Object]])
      val out = arr.getArray().asInstanceOf[scala.Array[scala.Array[java.lang.Double]]]

      assertEquals(out.length, 2)
      assertEquals(out(0).length, 2)
      assertEqualsDouble(out(0)(0), 3.5, 0.00001)
      assertEqualsDouble(out(0)(1), -4.5, 0.00001)
      assertEqualsDouble(out(1)(0), 10.0 / 3, 0.00001)
      assertEqualsDouble(out(1)(1), 77, 0.00001)
    }

    jdbc4Fixture(binaryMode).test(s"testUUIDArray ($binaryMode)") { conn =>
      assume(getPreferQueryMode(conn) != PreferQueryMode.SIMPLE, "UUID is not supported in PreferQueryMode.SIMPLE")
      assume(TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_3), "UUID requires PostgreSQL 8.3+")
      val uuid1 = UUID.randomUUID()
      val uuid2 = UUID.randomUUID()
      val uuid3 = UUID.randomUUID()

      // insert a uuid array, and check
      val pstmt1 = conn.prepareStatement("INSERT INTO arrtest(uuidarr) VALUES (?)")
      pstmt1.setArray(1, conn.createArrayOf("uuid", scala.Array[Object](uuid1, uuid2, uuid3)))
      pstmt1.executeUpdate()

      val pstmt2 = conn.prepareStatement("SELECT uuidarr FROM arrtest WHERE uuidarr @> ?")
      pstmt2.setObject(1, conn.createArrayOf("uuid", scala.Array[Object](uuid1)), Types.OTHER)
      var rs = pstmt2.executeQuery()
      assert(rs.next())
      var arr = rs.getArray(1)
      var out = arr.getArray().asInstanceOf[scala.Array[UUID]]

      assertEquals(out.length, 3)
      assertEquals(out(0), uuid1)
      assertEquals(out(1), uuid2)
      assertEquals(out(2), uuid3)

      // concatenate a uuid, and check
      val uuid4 = UUID.randomUUID()
      val pstmt3 = conn.prepareStatement("UPDATE arrtest SET uuidarr = uuidarr || ? WHERE uuidarr @> ?")
      pstmt3.setObject(1, uuid4, Types.OTHER)
      pstmt3.setArray(2, conn.createArrayOf("uuid", scala.Array[Object](uuid1)))
      pstmt3.executeUpdate()

      // --
      pstmt2.setObject(1, conn.createArrayOf("uuid", scala.Array[Object](uuid4)), Types.OTHER)
      rs = pstmt2.executeQuery()
      assert(rs.next())
      arr = rs.getArray(1)
      out = arr.getArray().asInstanceOf[scala.Array[UUID]]

      assertEquals(out.length, 4)
      assertEquals(out(0), uuid1)
      assertEquals(out(1), uuid2)
      assertEquals(out(2), uuid3)
      assertEquals(out(3), uuid4)
    }

    jdbc4Fixture(binaryMode).test(s"testSetObjectFromJavaArray ($binaryMode)") { conn =>
      val strArray = scala.Array[String]("a", "b", "c")
      val objCopy: scala.Array[Object] =
        java.util.Arrays.copyOf(strArray.asInstanceOf[scala.Array[Object]], strArray.length, classOf[scala.Array[Object]])

      val pstmt = conn.prepareStatement("INSERT INTO arrtest(strarr) VALUES (?)")

      if !TestUtil.referenceArrayTypesErased then
        // cannot handle generic Object[]
        try
          pstmt.setObject(1, objCopy, Types.ARRAY)
          pstmt.executeUpdate()
          fail("setObject() with a Java array parameter and Types.ARRAY shouldn't succeed")
        catch
          case _: PSQLException => // Expected failure.

        try
          pstmt.setObject(1, objCopy)
          pstmt.executeUpdate()
          fail("setObject() with a Java array parameter and no Types argument shouldn't succeed")
        catch
          case _: PSQLException => // Expected failure.
      else
        // Scala Native: reference arrays carry no element type (TestUtil.NoTypedReferenceArrays), so
        // the Object[] copy is indistinguishable from the String[] that must be accepted. The driver
        // infers the element class from the elements (Strings) and accepts it, as it does the String[]
        // below. See docs/ARRAYS.md sections 6.7 and 7.
        pstmt.setObject(1, objCopy, Types.ARRAY)
        assertEquals(pstmt.executeUpdate(), 1)

        pstmt.setObject(1, objCopy)
        assertEquals(pstmt.executeUpdate(), 1)

      pstmt.setObject(1, strArray)
      pstmt.executeUpdate()

      pstmt.setObject(1, strArray, Types.ARRAY)
      pstmt.executeUpdate()

      // Correct way, though the use of "text" as a type is non-portable.
      // Only supported for JDK 1.6 and JDBC4
      val sqlArray = conn.createArrayOf("text", strArray.asInstanceOf[scala.Array[Object]])
      pstmt.setArray(1, sqlArray)
      pstmt.executeUpdate()

      pstmt.close()
    }

    jdbc4Fixture(binaryMode).test(s"testGetArrayOfComposites ($binaryMode)") { conn =>
      assume(
        TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_4),
        "array_agg(expression) requires PostgreSQL 8.4+"
      )

      val insertParentPstmt =
        conn.prepareStatement("INSERT INTO arrcompprnttest (name) " + "VALUES ('aParent');")
      insertParentPstmt.execute()

      val children = scala.Array("November 5, 2013", "\"A Book Title\"", "4\" by 6\"", "5\",3\"")

      val insertChildrenPstmt =
        conn.prepareStatement(
          "INSERT INTO arrcompchldttest (name,description,parent) "
            + "VALUES ('child1',?,1),"
            + "('child2',?,1),"
            + "('child3',?,1),"
            + "('child4',?,1);"
        )

      insertChildrenPstmt.setString(1, children(0))
      insertChildrenPstmt.setString(2, children(1))
      insertChildrenPstmt.setString(3, children(2))
      insertChildrenPstmt.setString(4, children(3))

      insertChildrenPstmt.execute()

      val pstmt = conn.prepareStatement(
        "SELECT arrcompprnttest.name, "
          + "array_agg("
          + "DISTINCT(arrcompchldttest.id, "
          + "arrcompchldttest.name, "
          + "arrcompchldttest.description)) "
          + "AS children "
          + "FROM arrcompprnttest "
          + "LEFT JOIN arrcompchldttest "
          + "ON (arrcompchldttest.parent = arrcompprnttest.id) "
          + "WHERE arrcompprnttest.id=? "
          + "GROUP BY arrcompprnttest.name;"
      )
      pstmt.setInt(1, 1)
      val rs = pstmt.executeQuery()

      assert(rs != null)
      assert(rs.next())

      val childrenArray = rs.getArray("children")
      assert(childrenArray != null)

      val rsChildren = childrenArray.getResultSet()
      assert(rsChildren != null)
      while rsChildren.next() do
        val comp = rsChildren.getString(2)
        val token = new PGtokenizer(PGtokenizer.removePara(comp), ',')
        token.remove("\"", "\"") // remove surrounding double quotes
        if 2 < token.getSize() then
          val childID = Integer.parseInt(token.getToken(0))
          // remove double quotes escaping with double quotes
          val value = token.getToken(2).replace("\"\"", "\"")
          assertEquals(value, children(childID - 1))
        else fail("Needs to have 3 tokens")
    }

    jdbc4Fixture(binaryMode).test(s"testCasingComposite ($binaryMode)") { conn =>
      assume(
        TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_3),
        "Arrays of composite types requires PostgreSQL 8.3+"
      )

      val cc = new PGobject()
      cc.setType("\"CorrectCasing\"")
      cc.setValue("(1)")
      val in = new scala.Array[Object](1)
      in(0) = cc

      val arr = conn.createArrayOf("\"CorrectCasing\"", in)
      val pstmt = conn.prepareStatement("SELECT ?::\"CorrectCasing\"[]")
      pstmt.setArray(1, arr)
      val rs = pstmt.executeQuery()

      assert(rs.next())
      val resArr = rs.getArray(1).getArray().asInstanceOf[scala.Array[Object]]

      assert(resArr(0).isInstanceOf[PGobject], s"expected PGobject, got ${resArr(0)}")
      val resObj = resArr(0).asInstanceOf[PGobject]
      assertEquals(resObj.getValue(), "(1)")
    }

    jdbc4Fixture(binaryMode).test(s"testCasingBuiltinAlias ($binaryMode)") { conn =>
      val arr = conn.createArrayOf("INT", scala.Array[Integer](1, 2, 3).asInstanceOf[scala.Array[Object]])
      val pstmt = conn.prepareStatement("SELECT ?::INT[]")
      pstmt.setArray(1, arr)
      val rs = pstmt.executeQuery()

      assert(rs.next())
      val resArr = rs.getArray(1).getArray().asInstanceOf[scala.Array[Integer]]

      // Object.equals per element (as pgjdbc's assertArrayEquals), so a wrong boxed type fails
      val expected = scala.Array[Object](Integer.valueOf(1), Integer.valueOf(2), Integer.valueOf(3))
      assert(
        java.util.Arrays.equals(resArr.asInstanceOf[scala.Array[Object]], expected),
        java.util.Arrays.toString(resArr.asInstanceOf[scala.Array[Object]])
      )
    }

    jdbc4Fixture(binaryMode).test(s"testCasingBuiltinNonAlias ($binaryMode)") { conn =>
      val arr = conn.createArrayOf("INT4", scala.Array[Integer](1, 2, 3).asInstanceOf[scala.Array[Object]])
      val pstmt = conn.prepareStatement("SELECT ?::INT4[]")
      pstmt.setArray(1, arr)
      val rs = pstmt.executeQuery()

      assert(rs.next())
      val resArr = rs.getArray(1).getArray().asInstanceOf[scala.Array[Integer]]

      // Object.equals per element (as pgjdbc's assertArrayEquals), so a wrong boxed type fails
      val expected = scala.Array[Object](Integer.valueOf(1), Integer.valueOf(2), Integer.valueOf(3))
      assert(
        java.util.Arrays.equals(resArr.asInstanceOf[scala.Array[Object]], expected),
        java.util.Arrays.toString(resArr.asInstanceOf[scala.Array[Object]])
      )
    }

    jdbc4Fixture(binaryMode).test(s"testEvilCasing ($binaryMode)") { conn =>
      assume(
        TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_3),
        "Arrays of composite types requires PostgreSQL 8.3+"
      )

      val cc = new PGobject()
      cc.setType("\"Evil.Table\"")
      cc.setValue("(1)")
      val in = new scala.Array[Object](1)
      in(0) = cc

      val arr = conn.createArrayOf("\"Evil.Table\"", in)
      val pstmt = conn.prepareStatement("SELECT ?::\"Evil.Table\"[]")
      pstmt.setArray(1, arr)
      val rs = pstmt.executeQuery()

      assert(rs.next())
      val resArr = rs.getArray(1).getArray().asInstanceOf[scala.Array[Object]]

      assert(resArr(0).isInstanceOf[PGobject], s"expected PGobject, got ${resArr(0)}")
      val resObj = resArr(0).asInstanceOf[PGobject]
      assertEquals(resObj.getValue(), "(1)")
    }

    jdbc4Fixture(binaryMode).test(s"testToString ($binaryMode)") { con =>
      val d = new scala.Array[java.lang.Double](4)

      d(0) = 3.5
      d(1) = -4.5
      d(2) = null
      d(3) = 77.0

      val arr = con.createArrayOf("float8", d.asInstanceOf[scala.Array[Object]])
      val pstmt = con.prepareStatement("INSERT INTO arrtest(floatarr) VALUES (?)")
      var rs: ResultSet = null

      try
        pstmt.setArray(1, arr)
        pstmt.execute()
      finally TestUtil.closeQuietly(pstmt)

      var stmt: Statement = null
      try
        stmt = con.createStatement()

        rs = stmt.executeQuery("select floatarr from arrtest")

        while rs.next() do
          val doubles = rs.getArray(1)
          var actual = doubles.toString()
          if actual != null then
            // if a binary array is provided, the string representation looks like [0:1][0:1]={{1,2},{3,4}}
            val idx = actual.indexOf('=')
            if idx > 0 then actual = actual.substring(idx + 1)
            // Remove all double quotes. They do not make a difference here.
            actual = actual.replaceAll("\"", "")
          // the string format may vary based on how data stored
          assert(
            actual != null && actual.matches("""\{3\.5,-4\.5,NULL,77(.0)?\}"""),
            s"$actual does not match the expected array string"
          )
      finally
        TestUtil.closeQuietly(rs)
        TestUtil.closeQuietly(stmt)
    }

    jdbc4Fixture(binaryMode).test(s"nullArray ($binaryMode)") { con =>
      var ps = con.prepareStatement("INSERT INTO arrtest(floatarr) VALUES (?)")

      ps.setNull(1, Types.ARRAY, "float8[]")
      ps.execute()

      ps.close()
      ps = con.prepareStatement("select floatarr from arrtest")
      val rs = ps.executeQuery()
      assert(rs.next(), "arrtest should contain a row")
      val getArray = rs.getArray(1)
      assert(getArray == null, "null array should return null value on getArray")
      val getObject = rs.getObject(1)
      assert(getObject == null, "null array should return null on getObject")
    }

    jdbc4Fixture(binaryMode).test(s"createNullArray ($binaryMode)") { con =>
      val arr = con.createArrayOf("float8", null)
      assert(arr != null)
      assert(arr.getArray() == null)
    }

    jdbc4Fixture(binaryMode).test(s"multiDimIntArray ($binaryMode)") { con =>
      val arr = con.createArrayOf("int4", scala.Array(scala.Array(1, 2), scala.Array(3, 4)).asInstanceOf[scala.Array[Object]])
      val ps = con.prepareStatement("select ?::int4[][]")
      ps.setArray(1, arr)
      val rs = ps.executeQuery()
      rs.next()
      val resArray = rs.getArray(1)
      var stringValue = resArray.toString()
      // if a binary array is provided, the string representation looks like [0:1][0:1]={{1,2},{3,4}}
      val idx = stringValue.indexOf('=')
      if idx > 0 then stringValue = stringValue.substring(idx + 1)
      // Both {{"1","2"},{"3","4"}} and {{1,2},{3,4}} are the same array representation
      stringValue = stringValue.replaceAll("\"", "")
      assertEquals(stringValue, "{{1,2},{3,4}}")
      TestUtil.closeQuietly(rs)
      TestUtil.closeQuietly(ps)
    }

    jdbc4Fixture(binaryMode).test(s"insertAndQueryMultiDimArray ($binaryMode)") { con =>
      val arr = con.createArrayOf("int4", scala.Array(scala.Array(1, 2), scala.Array(3, 4)).asInstanceOf[scala.Array[Object]])
      val insertPs = con.prepareStatement("INSERT INTO arrtest(intarr2) VALUES (?)")
      insertPs.setArray(1, arr)
      insertPs.execute()
      insertPs.close()

      val selectPs = con.prepareStatement("SELECT intarr2 FROM arrtest")
      val rs = selectPs.executeQuery()
      rs.next()

      val array = rs.getArray(1)
      val secondRowValues = array.getArray(2, 1).asInstanceOf[scala.Array[scala.Array[Integer]]]

      assertEquals(secondRowValues(0)(0).intValue(), 3)
      assertEquals(secondRowValues(0)(1).intValue(), 4)
    }

    jdbc4Fixture(binaryMode).test(s"testJsonbArray ($binaryMode)") { con =>
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_4), "jsonb requires PostgreSQL 9.4+")
      TestUtil.createTempTable(con, "jsonbarray", "jbarray jsonb[]")
      val stmt = con.createStatement()
      try
        stmt.executeUpdate("insert into jsonbarray values( ARRAY['{\"a\":\"a\"}'::jsonb, '{\"b\":\"b\"}'::jsonb] )")
        val rs = stmt.executeQuery("select jbarray from jsonbarray")
        try
          assert(rs.next())
          val jsonArray = rs.getArray(1)
          assert(jsonArray != null)
          assertEquals(jsonArray.getBaseTypeName(), "jsonb")
        finally rs.close()
      finally stmt.close()
    }
