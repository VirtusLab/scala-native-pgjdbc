package tests

import java.math.BigDecimal
import java.sql.{Connection, PreparedStatement, ResultSet, SQLException, Statement, Timestamp}
import java.util.{Locale, Properties}
import java.util.concurrent.{Callable, ExecutorService, Executors, Future, TimeUnit, TimeoutException}

import org.postgresql.PGConnection
import org.postgresql.core.ServerVersion
import org.postgresql.jdbc.PreferQueryMode
import org.postgresql.util.{PGobject, PSQLException, PSQLState}

/**
 * Ported from pgjdbc's jdbc2/ResultSetTest.java.
 * Parameterized across BinaryMode (Regular/Force).
 */
class ResultSetTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  // --- Per-BinaryMode fixture ---
  private def rsFixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB(binaryMode.connProps)
      val stmt = c.createStatement()

      TestUtil.createTempTable(c, "testrs", "id integer")
      stmt.executeUpdate("INSERT INTO testrs VALUES (1)")
      stmt.executeUpdate("INSERT INTO testrs VALUES (2)")
      stmt.executeUpdate("INSERT INTO testrs VALUES (3)")
      stmt.executeUpdate("INSERT INTO testrs VALUES (4)")
      stmt.executeUpdate("INSERT INTO testrs VALUES (6)")
      stmt.executeUpdate("INSERT INTO testrs VALUES (9)")

      TestUtil.createTempTable(c, "teststring", "a text")
      stmt.executeUpdate("INSERT INTO teststring VALUES ('12345')")

      TestUtil.createTempTable(c, "testint", "a int")
      stmt.executeUpdate("INSERT INTO testint VALUES (12345)")

      // Boolean Tests
      TestUtil.createTempTable(c, "testbool", "a boolean, b int")
      stmt.executeUpdate("INSERT INTO testbool VALUES(true, 1)")
      stmt.executeUpdate("INSERT INTO testbool VALUES(false, 0)")

      TestUtil.createTempTable(c, "testboolstring", "a varchar(30), b boolean")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('1 ', true)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('0', false)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES(' t', true)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('f', false)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('True', true)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('      False   ', false)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('yes', true)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('  no  ', false)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('y', true)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('n', false)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('oN', true)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('oFf', false)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('OK', null)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('NOT', null)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('not a boolean', null)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('1.0', null)")
      stmt.executeUpdate("INSERT INTO testboolstring VALUES('0.0', null)")

      TestUtil.createTempTable(c, "testboolfloat", "i int, a float4, b boolean")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(1, '1.0'::real, true)")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(2, '0.0'::real, false)")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(3, 1.000::real, true)")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(4, 0.000::real, false)")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(5, '1.001'::real, null)")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(6, '-1.001'::real, null)")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(7, 123.4::real, null)")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(8, 1.234e2::real, null)")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(9, 100.00e-2::real, true)")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(10, '9223371487098961921', null)")
      stmt.executeUpdate("INSERT INTO testboolfloat VALUES(11, '10223372036850000000', null)")
      // Java: Float.toString(StrictMath.nextDown((float)(Long.MAX_VALUE - 1)))
      // Note: in Java, (float)(Long.MAX_VALUE - 1) casts int64 to float. Must replicate exactly.
      val floatVal12 = java.lang.Float.toString(StrictMath.nextDown((Long.MaxValue - 1).toFloat))
      stmt.executeUpdate(s"INSERT INTO testboolfloat VALUES(12, $floatVal12, null)")
      // Java: Float.toString(StrictMath.nextDown((float)(Long.MAX_VALUE + 1)))
      // In Java, Long.MAX_VALUE + 1 overflows to Long.MIN_VALUE, then cast to float
      val floatVal13 = java.lang.Float.toString(StrictMath.nextDown((Long.MaxValue + 1).toFloat))
      stmt.executeUpdate(s"INSERT INTO testboolfloat VALUES(13, $floatVal13, null)")
      // Java: Float.toString(StrictMath.nextUp((float)(Long.MIN_VALUE - 1)))
      // In Java, Long.MIN_VALUE - 1 overflows to Long.MAX_VALUE, then cast to float
      val floatVal14 = java.lang.Float.toString(StrictMath.nextUp((Long.MinValue - 1).toFloat))
      stmt.executeUpdate(s"INSERT INTO testboolfloat VALUES(14, $floatVal14, null)")
      // Java: Float.toString(StrictMath.nextUp((float)(Long.MIN_VALUE + 1)))
      val floatVal15 = java.lang.Float.toString(StrictMath.nextUp((Long.MinValue + 1).toFloat))
      stmt.executeUpdate(s"INSERT INTO testboolfloat VALUES(15, $floatVal15, null)")

      TestUtil.createTempTable(c, "testboolint", "a bigint, b boolean")
      stmt.executeUpdate("INSERT INTO testboolint VALUES(1, true)")
      stmt.executeUpdate("INSERT INTO testboolint VALUES(0, false)")
      stmt.executeUpdate("INSERT INTO testboolint VALUES(-1, null)")
      stmt.executeUpdate("INSERT INTO testboolint VALUES(9223372036854775807, null)")
      stmt.executeUpdate("INSERT INTO testboolint VALUES(-9223372036854775808, null)")

      // End Boolean Tests

      TestUtil.createTempTable(c, "testnumeric", "t text, a numeric")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('1.0', '1.0')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('0.0', '0.0')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('-1.0', '-1.0')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('1.2', '1.2')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('-2.5', '-2.5')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('0.000000000000000000000000000990', '0.000000000000000000000000000990')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('10.0000000000099', '10.0000000000099')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('.10000000000000', '.10000000000000')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('.10', '.10')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('1.10000000000000', '1.10000000000000')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('99999.2', '99999.2')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('99999', '99999')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('-99999.2', '-99999.2')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('-99999', '-99999')")
      // Integer.MaxValue
      stmt.execute("INSERT INTO testnumeric VALUES('2147483647', '2147483647')")
      // Integer.MinValue
      stmt.execute("INSERT INTO testnumeric VALUES('-2147483648', '-2147483648')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('2147483648', '2147483648')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('-2147483649', '-2147483649')")
      // Long.MaxValue
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('9223372036854775807','9223372036854775807')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('9223372036854775807.9', '9223372036854775807.9')")
      // Long.MinValue
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('-9223372036854775808', '-9223372036854775808')")
      // Long.MaxValue +1
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('9223372036854775808', '9223372036854775808')")
      // Long.MinValue -1
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('-9223372036854775809', '-9223372036854775809')")
      stmt.executeUpdate("INSERT INTO testnumeric VALUES('10223372036850000000', '10223372036850000000')")

      TestUtil.createTempTable(c, "testpgobject", "id integer NOT NULL, d date, PRIMARY KEY (id)")
      stmt.execute("INSERT INTO testpgobject VALUES(1, '2010-11-3')")

      stmt.close()
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "testrs")
      TestUtil.dropTable(c, "teststring")
      TestUtil.dropTable(c, "testint")
      TestUtil.dropTable(c, "testboolstring")
      TestUtil.dropTable(c, "testboolfloat")
      TestUtil.dropTable(c, "testboolint")
      TestUtil.dropTable(c, "testnumeric")
      TestUtil.dropTable(c, "testpgobject")
      c.close()
  )

  private def getPreferQueryMode(con: Connection): PreferQueryMode =
    val pg = con.unwrap(classOf[org.postgresql.jdbc.PgConnection])
    if pg != null then pg.getPreferQueryMode() else PreferQueryMode.EXTENDED

  // Helper to test boolean for a given table and prepareThreshold
  private def testBoolean(con: Connection, table: String, prepareThreshold: Int): Unit =
    val pstmt = con.prepareStatement(s"select a, b from $table")
    pstmt.asInstanceOf[org.postgresql.PGStatement].setPrepareThreshold(prepareThreshold)
    val rs = pstmt.executeQuery()
    while rs.next() do
      rs.getBoolean(2)
      val expected: java.lang.Boolean = if rs.wasNull() then null else rs.getBoolean(2)
      if expected != null then
        assertEquals(expected.booleanValue(), rs.getBoolean(1))
      else
        // expected value with null are bad values
        val e = intercept[SQLException] {
          rs.getBoolean(1)
        }
        assertEquals(PSQLState.CANNOT_COERCE.getState(), e.getSQLState())
    rs.close()
    pstmt.close()

  // Helper to test getBoolean JDBC compliance for a given data type
  private def testgetBoolean(con: Connection, dataType: String): Unit =
    val stmt = con.createStatement()
    val rs = stmt.executeQuery(s"select 1::$dataType, 0::$dataType, 2::$dataType")
    assert(rs.next())
    assert(rs.getBoolean(1))
    assert(!rs.getBoolean(2))

    try
      // The JDBC ResultSet JavaDoc states that only 1 and 0 are valid values, so 2 should return error.
      rs.getBoolean(3)
      fail("Expected exception")
    catch
      case e: SQLException =>
        assertEquals(PSQLState.CANNOT_COERCE.getState(), e.getSQLState())
        // message can be 2 or 2.0 depending on whether binary or text
        val message = e.getMessage()
        if !"Cannot cast to boolean: \"2.0\"".equals(message) then
          assertEquals("Cannot cast to boolean: \"2\"", message)
    rs.close()
    stmt.close()

  // Helper to test bad boolean conversions
  private def testBadBoolean(con: Connection, select: String, value: String): Unit =
    val stmt = con.createStatement()
    val rs = stmt.executeQuery(s"select $select")
    assert(rs.next())
    try
      rs.getBoolean(1)
      fail("Expected exception")
    catch
      case e: SQLException =>
        // binary transfer gets different error code and message
        if PSQLState.DATA_TYPE_MISMATCH.getState().equals(e.getSQLState()) then
          val message = e.getMessage()
          if !message.startsWith("Cannot convert the column of type ") then
            fail(message)
          if !message.endsWith(" to requested type boolean.") then
            fail(message)
        else
          assertEquals(PSQLState.CANNOT_COERCE.getState(), e.getSQLState())
          assertEquals(s"""Cannot cast to boolean: "$value"""", e.getMessage())
    rs.close()
    stmt.close()

  // Generate tests for each BinaryMode
  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do
    val suffix = s"($binaryMode)"
    val fix = rsFixture(binaryMode)

    // --- testBackward ---
    fix.test(s"backward $suffix") { con =>
      val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)
      val rs = stmt.executeQuery("SELECT * FROM testrs")
      rs.afterLast()
      assert(rs.previous())
      rs.close()
      stmt.close()
    }

    // --- testAbsolute ---
    fix.test(s"absolute $suffix") { con =>
      val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)
      val rs = stmt.executeQuery("SELECT * FROM testrs")

      assert(!rs.absolute(0))
      assertEquals(0, rs.getRow())

      assert(rs.absolute(-1))
      assertEquals(6, rs.getRow())

      assert(rs.absolute(1))
      assertEquals(1, rs.getRow())

      assert(!rs.absolute(-10))
      assertEquals(0, rs.getRow())
      assert(rs.next())
      assertEquals(1, rs.getRow())

      assert(!rs.absolute(10))
      assertEquals(0, rs.getRow())
      assert(rs.previous())
      assertEquals(6, rs.getRow())

      stmt.close()
    }

    // --- testRelative ---
    fix.test(s"relative $suffix") { con =>
      val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)
      val rs = stmt.executeQuery("SELECT * FROM testrs")

      assert(!rs.relative(0))
      assertEquals(0, rs.getRow())
      assert(rs.isBeforeFirst())

      assert(rs.relative(2))
      assertEquals(2, rs.getRow())

      assert(rs.relative(1))
      assertEquals(3, rs.getRow())

      assert(rs.relative(0))
      assertEquals(3, rs.getRow())

      assert(!rs.relative(-3))
      assertEquals(0, rs.getRow())
      assert(rs.isBeforeFirst())

      assert(rs.relative(4))
      assertEquals(4, rs.getRow())

      assert(rs.relative(-1))
      assertEquals(3, rs.getRow())

      assert(!rs.relative(6))
      assertEquals(0, rs.getRow())
      assert(rs.isAfterLast())

      assert(rs.relative(-4))
      assertEquals(3, rs.getRow())

      assert(!rs.relative(-6))
      assertEquals(0, rs.getRow())
      assert(rs.isBeforeFirst())

      stmt.close()
    }

    // --- testEmptyResult ---
    fix.test(s"emptyResult $suffix") { con =>
      val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)
      val rs = stmt.executeQuery("SELECT * FROM testrs where id=100")
      rs.beforeFirst()
      rs.afterLast()
      assert(!rs.first())
      assert(!rs.last())
      assert(!rs.next())
    }

    // --- testMaxFieldSize ---
    fix.test(s"maxFieldSize $suffix") { con =>
      val stmt = con.createStatement()
      stmt.setMaxFieldSize(2)

      var rs = stmt.executeQuery("select * from testint")

      // max should not apply to the following since per the spec
      // it should apply only to binary and char/varchar columns
      rs.next()
      assertEquals("12345", rs.getString(1))
      // getBytes returns 5 bytes for txt transfer, 4 for bin transfer
      assert(rs.getBytes(1).length >= 4)

      // max should apply to the following since the column is a varchar column
      rs = stmt.executeQuery("select * from teststring")
      rs.next()
      assertEquals("12", rs.getString(1))
      assertEquals("12", new String(rs.getBytes(1)))
    }

    // --- testBooleanBool ---
    fix.test(s"booleanBool $suffix") { con =>
      testBoolean(con, "testbool", 0)
      testBoolean(con, "testbool", 1)
      testBoolean(con, "testbool", 5)
      testBoolean(con, "testbool", -1)
    }

    // --- testBooleanString ---
    fix.test(s"booleanString $suffix") { con =>
      testBoolean(con, "testboolstring", 0)
      testBoolean(con, "testboolstring", 1)
      testBoolean(con, "testboolstring", 5)
      testBoolean(con, "testboolstring", -1)
    }

    // --- testBooleanFloat ---
    fix.test(s"booleanFloat $suffix") { con =>
      testBoolean(con, "testboolfloat", 0)
      testBoolean(con, "testboolfloat", 1)
      testBoolean(con, "testboolfloat", 5)
      testBoolean(con, "testboolfloat", -1)
    }

    // --- testBooleanInt ---
    fix.test(s"booleanInt $suffix") { con =>
      testBoolean(con, "testboolint", 0)
      testBoolean(con, "testboolint", 1)
      testBoolean(con, "testboolint", 5)
      testBoolean(con, "testboolint", -1)
    }

    // --- testGetBooleanJDBCCompliance ---
    fix.test(s"getBooleanJDBCCompliance $suffix") { con =>
      testgetBoolean(con, "int2")   // SMALLINT
      testgetBoolean(con, "int4")   // INTEGER
      testgetBoolean(con, "int8")   // BIGINT
      testgetBoolean(con, "float4") // REAL
      testgetBoolean(con, "float8") // FLOAT, DOUBLE
      testgetBoolean(con, "numeric") // DECIMAL, NUMERIC
      testgetBoolean(con, "bpchar") // CHAR
      testgetBoolean(con, "varchar") // VARCHAR
      testgetBoolean(con, "text")   // LONGVARCHAR
    }

    // --- testgetBadBoolean ---
    fix.test(s"getBadBoolean $suffix") { con =>
      testBadBoolean(con, "'2017-03-13 14:25:48.130861'::timestamp", "2017-03-13 14:25:48.130861")
      testBadBoolean(con, "'2017-03-13'::date", "2017-03-13")
      testBadBoolean(con, "'2017-03-13 14:25:48.130861'::time", "14:25:48.130861")
      testBadBoolean(con, "ARRAY[[1,0],[0,1]]", "{{1,0},{0,1}}")
      testBadBoolean(con, "29::bit(4)", "1101")
    }

    // --- testGetBadUuidBoolean ---
    fix.test(s"getBadUuidBoolean $suffix") { con =>
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3))
      testBadBoolean(con, "'a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11'::uuid", "a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11")
    }

    // --- testgetByte ---
    fix.test(s"getByte $suffix") { con =>
      val rs = con.createStatement().executeQuery("select a from testnumeric")

      assert(rs.next()); assertEquals(1.toByte, rs.getByte(1))
      assert(rs.next()); assertEquals(0.toByte, rs.getByte(1))
      assert(rs.next()); assertEquals((-1).toByte, rs.getByte(1))
      assert(rs.next()); assertEquals(1.toByte, rs.getByte(1))
      assert(rs.next()); assertEquals((-2).toByte, rs.getByte(1))
      assert(rs.next()); assertEquals(0.toByte, rs.getByte(1))
      assert(rs.next()); assertEquals(10.toByte, rs.getByte(1))
      assert(rs.next()); assertEquals(0.toByte, rs.getByte(1))
      assert(rs.next()); assertEquals(0.toByte, rs.getByte(1))
      assert(rs.next()); assertEquals(1.toByte, rs.getByte(1))

      while rs.next() do
        val e = intercept[SQLException] {
          rs.getByte(1)
        }
        assertEquals("22003", e.getSQLState())
      rs.close()
    }

    // --- testgetShort ---
    fix.test(s"getShort $suffix") { con =>
      val rs = con.createStatement().executeQuery("select a from testnumeric")

      assert(rs.next()); assertEquals(1.toShort, rs.getShort(1))
      assert(rs.next()); assertEquals(0.toShort, rs.getShort(1))
      assert(rs.next()); assertEquals((-1).toShort, rs.getShort(1))
      assert(rs.next()); assertEquals(1.toShort, rs.getShort(1))
      assert(rs.next()); assertEquals((-2).toShort, rs.getShort(1))
      assert(rs.next()); assertEquals(0.toShort, rs.getShort(1))
      assert(rs.next()); assertEquals(10.toShort, rs.getShort(1))
      assert(rs.next()); assertEquals(0.toShort, rs.getShort(1))
      assert(rs.next()); assertEquals(0.toShort, rs.getShort(1))
      assert(rs.next()); assertEquals(1.toShort, rs.getShort(1))

      while rs.next() do
        intercept[SQLException] {
          rs.getShort(1)
        }
      rs.close()
    }

    // --- testgetInt ---
    fix.test(s"getInt $suffix") { con =>
      val rs = con.createStatement().executeQuery("select a from testnumeric")

      assert(rs.next()); assertEquals(1, rs.getInt(1))
      assert(rs.next()); assertEquals(0, rs.getInt(1))
      assert(rs.next()); assertEquals(-1, rs.getInt(1))
      assert(rs.next()); assertEquals(1, rs.getInt(1))
      assert(rs.next()); assertEquals(-2, rs.getInt(1))
      assert(rs.next()); assertEquals(0, rs.getInt(1))
      assert(rs.next()); assertEquals(10, rs.getInt(1))
      assert(rs.next()); assertEquals(0, rs.getInt(1))
      assert(rs.next()); assertEquals(0, rs.getInt(1))
      assert(rs.next()); assertEquals(1, rs.getInt(1))
      assert(rs.next()); assertEquals(99999, rs.getInt(1))
      assert(rs.next()); assertEquals(99999, rs.getInt(1))
      assert(rs.next()); assertEquals(-99999, rs.getInt(1))
      assert(rs.next()); assertEquals(-99999, rs.getInt(1))
      assert(rs.next()); assertEquals(Int.MaxValue, rs.getInt(1))
      assert(rs.next()); assertEquals(Int.MinValue, rs.getInt(1))

      while rs.next() do
        intercept[SQLException] {
          rs.getInt(1)
        }
      rs.close()

      // test for Issue #2748
      val rs2 = con.createStatement().executeQuery("select 2.0 :: double precision")
      assert(rs2.next())
      assertEquals(2, rs2.getInt(1))
      rs2.close()
    }

    // --- testgetLong ---
    fix.test(s"getLong $suffix") { con =>
      def queryLong(where: String): Long =
        val rs = con.createStatement().executeQuery(s"select a from testnumeric where t = '$where'")
        assert(rs.next())
        val v = rs.getLong(1)
        rs.close()
        v

      def queryLongFails(where: String): Unit =
        val rs = con.createStatement().executeQuery(s"select a from testnumeric where t = '$where'")
        assert(rs.next())
        intercept[SQLException] {
          rs.getLong(1)
        }
        rs.close()

      assertEquals(1L, queryLong("1.0"))
      assertEquals(0L, queryLong("0.0"))
      assertEquals(-1L, queryLong("-1.0"))
      assertEquals(1L, queryLong("1.2"))
      assertEquals(-2L, queryLong("-2.5"))
      assertEquals(0L, queryLong("0.000000000000000000000000000990"))
      assertEquals(10L, queryLong("10.0000000000099"))
      assertEquals(0L, queryLong(".10000000000000"))
      assertEquals(0L, queryLong(".10"))
      assertEquals(1L, queryLong("1.10000000000000"))
      assertEquals(99999L, queryLong("99999.2"))
      assertEquals(99999L, queryLong("99999"))
      assertEquals(-99999L, queryLong("-99999.2"))
      assertEquals(-99999L, queryLong("-99999"))
      assertEquals(Int.MaxValue.toLong, queryLong("2147483647"))
      assertEquals(Int.MinValue.toLong, queryLong("-2147483648"))
      assertEquals(Int.MaxValue.toLong + 1L, queryLong("2147483648"))
      assertEquals(Int.MinValue.toLong - 1L, queryLong("-2147483649"))
      assertEquals(Long.MaxValue, queryLong("9223372036854775807"))
      assertEquals(Long.MaxValue, queryLong("9223372036854775807.9"))
      assertEquals(Long.MinValue, queryLong("-9223372036854775808"))

      queryLongFails("9223372036854775808")
      queryLongFails("-9223372036854775809")
      queryLongFails("10223372036850000000")

      // testboolfloat getLong tests
      val rs = con.createStatement().executeQuery("select i, a from testboolfloat order by i")

      assert(rs.next()); assertEquals(1L, rs.getLong(2))
      assert(rs.next()); assertEquals(0L, rs.getLong(2))
      assert(rs.next()); assertEquals(1L, rs.getLong(2))
      assert(rs.next()); assertEquals(0L, rs.getLong(2))
      assert(rs.next()); assertEquals(1L, rs.getLong(2))
      assert(rs.next()); assertEquals(-1L, rs.getLong(2))
      assert(rs.next()); assertEquals(123L, rs.getLong(2))
      assert(rs.next()); assertEquals(123L, rs.getLong(2))
      assert(rs.next()); assertEquals(1L, rs.getLong(2))

      assert(rs.next())
      // the string value from database trims the significant digits, leading to larger variance than binary
      assertEqualsDouble(9223371487098961921.0, rs.getLong(2).toDouble, 1.0e11)

      assert(rs.next())
      var continue = true
      while continue do
        try
          val row = rs.getInt(1)
          val l = rs.getLong(2)
          if row == 12 then
            assertEqualsDouble(9223371487098961920.0, l.toDouble, 1.0e11)
          else if row == 15 then
            assertEqualsDouble(-9223371487098961920.0, l.toDouble, 1.0e11)
          else
            fail(s"Exception expected. ${rs.getString(2)}")
        catch
          case e: munit.FailException => throw e // re-throw test failures
          case _: SQLException => // expected for overflow rows
        continue = rs.next()

      rs.close()
    }

    // --- testgetBigDecimal ---
    fix.test(s"getBigDecimal $suffix") { con =>
      def queryBD(where: String): BigDecimal =
        val rs = con.createStatement().executeQuery(s"select a from testnumeric where t = '$where'")
        assert(rs.next())
        val v = rs.getBigDecimal(1)
        rs.close()
        v

      assertEquals(BigDecimal.valueOf(1.0), queryBD("1.0"))
      assertEquals(BigDecimal.valueOf(0.0), queryBD("0.0"))
      assertEquals(BigDecimal.valueOf(-1.0), queryBD("-1.0"))
      assertEquals(BigDecimal.valueOf(1.2), queryBD("1.2"))
      assertEquals(BigDecimal.valueOf(-2.5), queryBD("-2.5"))
      assertEquals(new BigDecimal("0.000000000000000000000000000990"), queryBD("0.000000000000000000000000000990"))
      assertEquals(new BigDecimal("10.0000000000099"), queryBD("10.0000000000099"))
      assertEquals(new BigDecimal("0.10000000000000"), queryBD(".10000000000000"))
      assertEquals(new BigDecimal("0.10"), queryBD(".10"))
      assertEquals(new BigDecimal("1.10000000000000"), queryBD("1.10000000000000"))
      assertEquals(BigDecimal.valueOf(99999.2), queryBD("99999.2"))
      assertEquals(BigDecimal.valueOf(99999), queryBD("99999"))
      assertEquals(BigDecimal.valueOf(-99999.2), queryBD("-99999.2"))
      assertEquals(BigDecimal.valueOf(-99999), queryBD("-99999"))
      assertEquals(BigDecimal.valueOf(2147483647), queryBD("2147483647"))
      assertEquals(BigDecimal.valueOf(-2147483648), queryBD("-2147483648"))
      assertEquals(new BigDecimal("2147483648"), queryBD("2147483648"))
      assertEquals(new BigDecimal("-2147483649"), queryBD("-2147483649"))
      assertEquals(new BigDecimal("9223372036854775807"), queryBD("9223372036854775807"))
      assertEquals(new BigDecimal("9223372036854775807.9"), queryBD("9223372036854775807.9"))
      assertEquals(new BigDecimal("-9223372036854775808"), queryBD("-9223372036854775808"))
      assertEquals(new BigDecimal("9223372036854775808"), queryBD("9223372036854775808"))
      assertEquals(new BigDecimal("-9223372036854775809"), queryBD("-9223372036854775809"))
      assertEquals(new BigDecimal("10223372036850000000"), queryBD("10223372036850000000"))
    }

    // --- testParameters ---
    fix.test(s"parameters $suffix") { con =>
      val stmt = con.createStatement(ResultSet.TYPE_SCROLL_SENSITIVE, ResultSet.CONCUR_UPDATABLE)
      stmt.setFetchSize(100)
      stmt.setFetchDirection(ResultSet.FETCH_UNKNOWN)

      val rs = stmt.executeQuery("SELECT * FROM testrs")

      assertEquals(ResultSet.CONCUR_UPDATABLE, stmt.getResultSetConcurrency())
      assertEquals(ResultSet.TYPE_SCROLL_SENSITIVE, stmt.getResultSetType())
      assertEquals(100, stmt.getFetchSize())
      assertEquals(ResultSet.FETCH_UNKNOWN, stmt.getFetchDirection())

      assertEquals(ResultSet.CONCUR_UPDATABLE, rs.getConcurrency())
      assertEquals(ResultSet.TYPE_SCROLL_SENSITIVE, rs.getType())
      if !con.unwrap(classOf[PGConnection]).getAdaptiveFetch() then
        assertEquals(100, rs.getFetchSize(), "ResultSet.fetchSize should not change after query execution")
      assertEquals(ResultSet.FETCH_UNKNOWN, rs.getFetchDirection())

      rs.close()
      stmt.close()
    }

    // --- testCreateStatementWithInvalidResultSetParams ---
    fix.test(s"createStatementWithInvalidResultSetParams $suffix") { con =>
      intercept[PSQLException] {
        con.createStatement(-1, -1, -1)
      }
    }

    // --- testCreateStatementWithInvalidResultSetConcurrency ---
    fix.test(s"createStatementWithInvalidResultSetConcurrency $suffix") { con =>
      intercept[PSQLException] {
        con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, -1)
      }
    }

    // --- testCreateStatementWithInvalidResultSetHoldability ---
    fix.test(s"createStatementWithInvalidResultSetHoldability $suffix") { con =>
      intercept[PSQLException] {
        con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE, -1)
      }
    }

    // --- testPrepareStatementWithInvalidResultSetParams ---
    fix.test(s"prepareStatementWithInvalidResultSetParams $suffix") { con =>
      intercept[PSQLException] {
        con.prepareStatement("SELECT id FROM testrs", -1, -1, -1)
      }
    }

    // --- testPrepareStatementWithInvalidResultSetConcurrency ---
    fix.test(s"prepareStatementWithInvalidResultSetConcurrency $suffix") { con =>
      intercept[PSQLException] {
        con.prepareStatement("SELECT id FROM testrs", ResultSet.TYPE_SCROLL_INSENSITIVE, -1)
      }
    }

    // --- testPrepareStatementWithInvalidResultSetHoldability ---
    fix.test(s"prepareStatementWithInvalidResultSetHoldability $suffix") { con =>
      intercept[PSQLException] {
        con.prepareStatement("SELECT id FROM testrs", ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE, -1)
      }
    }

    // --- testPrepareCallWithInvalidResultSetParams ---
    // TODO(slice: Callable): Connection.prepareCall needs PgCallableStatement; enable with that slice.
    fix.test(s"prepareCallWithInvalidResultSetParams $suffix".ignore) { con =>
      intercept[PSQLException] {
        con.prepareCall("SELECT id FROM testrs", -1, -1, -1)
      }
    }

    // --- testPrepareCallWithInvalidResultSetConcurrency ---
    // TODO(slice: Callable): Connection.prepareCall needs PgCallableStatement; enable with that slice.
    fix.test(s"prepareCallWithInvalidResultSetConcurrency $suffix".ignore) { con =>
      intercept[PSQLException] {
        con.prepareCall("SELECT id FROM testrs", ResultSet.TYPE_SCROLL_INSENSITIVE, -1)
      }
    }

    // --- testPrepareCallWithInvalidResultSetHoldability ---
    // TODO(slice: Callable): Connection.prepareCall needs PgCallableStatement; enable with that slice.
    fix.test(s"prepareCallWithInvalidResultSetHoldability $suffix".ignore) { con =>
      intercept[PSQLException] {
        con.prepareCall("SELECT id FROM testrs", ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE, -1)
      }
    }

    // --- testZeroRowResultPositioning ---
    fix.test(s"zeroRowResultPositioning $suffix") { con =>
      val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
      val rs = stmt.executeQuery("SELECT * FROM pg_database WHERE datname='nonexistentdatabase'")
      assert(!rs.previous())
      assert(!rs.previous())
      assert(!rs.next())
      assert(!rs.next())
      assert(!rs.next())
      assert(!rs.next())
      assert(!rs.next())
      assert(!rs.previous())
      assert(!rs.first())
      assert(!rs.last())
      assertEquals(0, rs.getRow())
      assert(!rs.absolute(1))
      assert(!rs.relative(1))
      assert(!rs.isBeforeFirst())
      assert(!rs.isAfterLast())
      assert(!rs.isFirst())
      assert(!rs.isLast())
      rs.close()
      stmt.close()
    }

    // --- testRowResultPositioning ---
    fix.test(s"rowResultPositioning $suffix") { con =>
      val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
      // Create a one row result set.
      val rs = stmt.executeQuery("SELECT * FROM pg_database WHERE datname='template1'")

      assert(rs.isBeforeFirst())
      assert(!rs.isAfterLast())
      assert(!rs.isFirst())
      assert(!rs.isLast())

      assert(rs.next())

      assert(!rs.isBeforeFirst())
      assert(!rs.isAfterLast())
      assert(rs.isFirst())
      assert(rs.isLast())

      assert(!rs.next())

      assert(!rs.isBeforeFirst())
      assert(rs.isAfterLast())
      assert(!rs.isFirst())
      assert(!rs.isLast())

      assert(rs.previous())

      assert(!rs.isBeforeFirst())
      assert(!rs.isAfterLast())
      assert(rs.isFirst())
      assert(rs.isLast())

      assert(rs.absolute(1))

      assert(!rs.isBeforeFirst())
      assert(!rs.isAfterLast())
      assert(rs.isFirst())
      assert(rs.isLast())

      assert(!rs.absolute(0))

      assert(rs.isBeforeFirst())
      assert(!rs.isAfterLast())
      assert(!rs.isFirst())
      assert(!rs.isLast())

      assert(!rs.absolute(2))

      assert(!rs.isBeforeFirst())
      assert(rs.isAfterLast())
      assert(!rs.isFirst())
      assert(!rs.isLast())

      rs.close()
      stmt.close()
    }

    // --- testForwardOnlyExceptions ---
    fix.test(s"forwardOnlyExceptions $suffix") { con =>
      val stmt = con.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)
      val rs = stmt.executeQuery("SELECT * FROM testnumeric")

      intercept[SQLException] { rs.absolute(1) }
      intercept[SQLException] { rs.afterLast() }
      intercept[SQLException] { rs.beforeFirst() }
      intercept[SQLException] { rs.first() }
      intercept[SQLException] { rs.last() }
      intercept[SQLException] { rs.previous() }
      intercept[SQLException] { rs.relative(1) }
      intercept[SQLException] { rs.setFetchDirection(ResultSet.FETCH_REVERSE) }
      intercept[SQLException] { rs.setFetchDirection(ResultSet.FETCH_UNKNOWN) }

      rs.close()
      stmt.close()
    }

    // --- testCaseInsensitiveFindColumn ---
    fix.test(s"caseInsensitiveFindColumn $suffix") { con =>
      val stmt = con.createStatement()
      val rs = stmt.executeQuery("SELECT id, id AS \"ID2\" FROM testrs")
      assertEquals(1, rs.findColumn("id"))
      assertEquals(1, rs.findColumn("ID"))
      assertEquals(1, rs.findColumn("Id"))
      assertEquals(2, rs.findColumn("id2"))
      assertEquals(2, rs.findColumn("ID2"))
      assertEquals(2, rs.findColumn("Id2"))
      intercept[SQLException] {
        rs.findColumn("id3")
      }
    }

    // --- testGetOutOfBounds ---
    fix.test(s"getOutOfBounds $suffix") { con =>
      val stmt = con.createStatement()
      val rs = stmt.executeQuery("SELECT id FROM testrs")
      assert(rs.next())

      intercept[SQLException] { rs.getInt(-9) }
      intercept[SQLException] { rs.getInt(1000) }
    }

    // --- testClosedResult ---
    fix.test(s"closedResult $suffix") { con =>
      val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
      val rs = stmt.executeQuery("SELECT id FROM testrs")
      rs.close()

      rs.close() // Closing twice is allowed.
      intercept[SQLException] { rs.getInt(1) }
      intercept[SQLException] { rs.getInt("id") }
      intercept[SQLException] { rs.getType() }
      intercept[SQLException] { rs.wasNull() }
      intercept[SQLException] { rs.absolute(3) }
      intercept[SQLException] { rs.isBeforeFirst() }
      intercept[SQLException] { rs.setFetchSize(10) }
      intercept[SQLException] { rs.getMetaData() }
      intercept[SQLException] { rs.rowUpdated() }
      intercept[SQLException] { rs.updateInt(1, 1) }
      intercept[SQLException] { rs.moveToInsertRow() }
      intercept[SQLException] { rs.clearWarnings() }
    }

    // --- testDuplicateColumnNameOrder ---
    fix.test(s"duplicateColumnNameOrder $suffix") { con =>
      val stmt = con.createStatement()
      val rs = stmt.executeQuery("SELECT 1 AS a, 2 AS a")
      assert(rs.next())
      assertEquals(1, rs.getInt("a"))
    }

    // --- testTurkishLocale ---
    fix.test(s"turkishLocale $suffix") { con =>
      val current = Locale.getDefault()
      try
        Locale.setDefault(new Locale("tr", "TR"))
        val stmt = con.createStatement()
        val rs = stmt.executeQuery("SELECT id FROM testrs")
        var sum = 0
        while rs.next() do
          sum += rs.getInt("ID")
        rs.close()
        assertEquals(25, sum)
      finally
        Locale.setDefault(current)
    }

    // --- testUpdateWithPGobject ---
    fix.test(s"updateWithPGobject $suffix") { con =>
      val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)

      val rs = stmt.executeQuery("select * from testpgobject where id = 1")
      assert(rs.next())
      assertEquals("2010-11-03", rs.getDate("d").toString())

      val pgobj = new PGobject()
      pgobj.setType("date")
      pgobj.setValue("2014-12-23")
      rs.updateObject("d", pgobj)
      rs.updateRow()
      rs.close()

      val rs1 = stmt.executeQuery("select * from testpgobject where id = 1")
      assert(rs1.next())
      assertEquals("2014-12-23", rs1.getDate("d").toString())
      rs1.close()

      stmt.close()
    }

    // --- testStatementResultSetColumnMappingCache ---
    fix.test(s"statementResultSetColumnMappingCache $suffix") { con =>
      val stmt = con.createStatement()
      var rs = stmt.executeQuery("select * from testrs")
      var columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap == null)
      assert(rs.next())
      columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap == null)
      rs.getInt("ID")
      columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap != null)
      rs.getInt("id")
      assert(columnNameIndexMap eq getResultSetColumnNameIndexMap(rs))
      rs.close()
      rs = stmt.executeQuery("select * from testrs")
      columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap == null)
      assert(rs.next())
      rs.getInt("Id")
      columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap != null)
      rs.close()
      stmt.close()
    }

    // --- testPreparedStatementResultSetColumnMappingCache ---
    fix.test(s"preparedStatementResultSetColumnMappingCache $suffix") { con =>
      val pstmt = con.prepareStatement("SELECT id FROM testrs")
      var rs = pstmt.executeQuery()
      var columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap == null)
      assert(rs.next())
      columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap == null)
      rs.getInt("id")
      columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap != null)
      rs.close()
      rs = pstmt.executeQuery()
      assert(rs.next())
      columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap == null)
      rs.getInt("id")
      columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap != null)
      rs.close()
      pstmt.close()
    }

    // --- testNamedPreparedStatementResultSetColumnMappingCache ---
    fix.test(s"namedPreparedStatementResultSetColumnMappingCache $suffix") { con =>
      val preferQueryMode = getPreferQueryMode(con)
      assume(preferQueryMode != PreferQueryMode.SIMPLE, "Simple protocol only mode does not support server-prepared statements")
      val pstmt = con.prepareStatement("SELECT id FROM testrs")
      var rs: ResultSet = null
      // Make sure the prepared statement is named.
      for _ <- 0 until 5 do
        rs = pstmt.executeQuery()
        rs.close()
      rs = pstmt.executeQuery()
      assert(rs.next())
      rs.getInt("id")
      val columnNameIndexMap = getResultSetColumnNameIndexMap(rs)
      assert(columnNameIndexMap != null)
      rs.close()
      rs = pstmt.executeQuery()
      assert(rs.next())
      rs.getInt("id")
      assert(columnNameIndexMap eq getResultSetColumnNameIndexMap(rs),
        "Cached mapping should be same between different result sets of same named prepared statement")
      rs.close()
      pstmt.close()
    }

    // --- testTimestamp ---
    fix.test(s"timestamp $suffix") { con =>
      val e = Executors.newFixedThreadPool(2)
      val year1 = 7777
      val future1 = e.submit(new SelectTimestampManyTimes(con, year1))
      val year2 = 2017
      val future2 = e.submit(new SelectTimestampManyTimes(con, year2))
      assertEquals(year1, future1.get(1, TimeUnit.MINUTES).intValue(), "Year was changed in another thread")
      assertEquals(year2, future2.get(1, TimeUnit.MINUTES).intValue(), "Year was changed in another thread")
      e.shutdown()
      e.awaitTermination(1, TimeUnit.MINUTES)
    }

    // --- testBooleanToNumericConversionDisabled ---
    fix.test(s"booleanToNumericConversionDisabled $suffix") { con =>
      val stmt = con.createStatement()
      val rs = stmt.executeQuery("SELECT true::boolean AS bool_col")
      assert(rs.next())

      // These should throw PSQLException with "Bad value for type" message
      intercept[PSQLException] { rs.getByte("bool_col") }
      intercept[PSQLException] { rs.getInt("bool_col") }
      intercept[PSQLException] { rs.getLong("bool_col") }
      intercept[PSQLException] { rs.getShort("bool_col") }
      intercept[PSQLException] { rs.getFloat("bool_col") }
      intercept[PSQLException] { rs.getDouble("bool_col") }
      intercept[PSQLException] { rs.getBigDecimal("bool_col") }

      // getBoolean should still work
      assert(rs.getBoolean("bool_col"))

      rs.close()
      stmt.close()
    }

    // --- testBooleanToNumericConversionEnabled ---
    fix.test(s"booleanToNumericConversionEnabled $suffix") { con =>
      val props = new Properties()
      props.setProperty("convertBooleanToNumeric", "true")

      val conn = TestUtil.openDB(props)
      try
        val stmt = conn.createStatement()

        // Test TRUE conversion
        var rs = stmt.executeQuery("SELECT true::boolean AS bool_col")
        assert(rs.next())
        assertEquals(1.toByte, rs.getByte("bool_col"))
        assertEquals(1, rs.getInt("bool_col"))
        assertEquals(1L, rs.getLong("bool_col"))
        assertEquals(1.toShort, rs.getShort("bool_col"))
        assertEquals(1.0f, rs.getFloat("bool_col"))
        assertEquals(1.0, rs.getDouble("bool_col"))
        assertEquals(new BigDecimal("1"), rs.getBigDecimal("bool_col"))
        assert(rs.getBoolean("bool_col"))
        rs.close()

        // Test FALSE conversion
        rs = stmt.executeQuery("SELECT false::boolean AS bool_col")
        assert(rs.next())
        assertEquals(0.toByte, rs.getByte("bool_col"))
        assertEquals(0, rs.getInt("bool_col"))
        assertEquals(0L, rs.getLong("bool_col"))
        assertEquals(0.toShort, rs.getShort("bool_col"))
        assertEquals(0.0f, rs.getFloat("bool_col"))
        assertEquals(0.0, rs.getDouble("bool_col"))
        assertEquals(new BigDecimal("0"), rs.getBigDecimal("bool_col"))
        assert(!rs.getBoolean("bool_col"))
        rs.close()

        // Test text column with 't'/'f' values - should NOT be converted (not boolean column)
        rs = stmt.executeQuery("SELECT 't'::text AS text_col")
        assert(rs.next())
        intercept[PSQLException] { rs.getInt("text_col") }
        rs.close()

        rs = stmt.executeQuery("SELECT 'f'::text AS text_col")
        assert(rs.next())
        intercept[PSQLException] { rs.getInt("text_col") }
        rs.close()

        stmt.close()
      finally
        conn.close()
    }

  // end for binaryMode

  // --- jdbc3 holdable result set test ---
  private val jdbc3Fixture = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      val stmt = c.createStatement()
      stmt.execute("CREATE TEMP TABLE hold(a int)")
      stmt.execute("INSERT INTO hold VALUES (1)")
      stmt.execute("INSERT INTO hold VALUES (2)")
      stmt.close()
      c
    ,
    teardown = c =>
      val stmt = c.createStatement()
      stmt.execute("DROP TABLE IF EXISTS hold")
      stmt.close()
      TestUtil.closeDB(c)
  )

  jdbc3Fixture.test("holdableResultSet") { conn =>
    val stmt = conn.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY,
      ResultSet.HOLD_CURSORS_OVER_COMMIT)

    conn.setAutoCommit(false)
    stmt.setFetchSize(1)

    val rs = stmt.executeQuery("SELECT a FROM hold ORDER BY a")

    assert(rs.next())
    assertEquals(1, rs.getInt(1))

    conn.commit()

    assert(rs.next())
    assertEquals(2, rs.getInt(1))
    assert(!rs.next())

    rs.close()
    stmt.close()
  }

  // --- Helper: SelectTimestampManyTimes ---
  private class SelectTimestampManyTimes(connection: Connection, expectedYear: Int) extends Callable[Integer]:
    override def call(): Integer =
      var year = expectedYear
      var done = false
      val statement = connection.createStatement()
      try
        var i = 0
        while i < 10 && !done do
          val resultSet = statement.executeQuery(
            s"SELECT unnest(array_fill('8/10/$expectedYear'::timestamp, ARRAY[500]))")
          try
            while resultSet.next() && !done do
              val d = resultSet.getTimestamp(1)
              year = 1900 + d.getYear()
              if year != expectedYear then
                done = true
          finally
            resultSet.close()
          i += 1
      finally
        statement.close()
      year

  // --- Helper: get column name index map via reflection ---
  // pgjdbc reads the private field columnNameIndexMap through reflection; Scala Native has no
  // Class.getDeclaredField, so PlatformTestAccess reads the same field (pgjdbc's reflection on the JVM).
  private def getResultSetColumnNameIndexMap(rs: ResultSet): java.util.Map[String, Integer] =
    PlatformTestAccess.columnNameIndexMap(rs)
