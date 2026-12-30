/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{ByteArrayInputStream, ByteArrayOutputStream, IOException, InputStream, OutputStreamWriter, PrintWriter}
import java.math.{BigDecimal, BigInteger, RoundingMode}
import java.sql.{Connection, ParameterMetaData, PreparedStatement, ResultSet, SQLException, Statement, Timestamp, Types}
import java.util.UUID
import java.util.concurrent.atomic.{AtomicInteger, AtomicLong}
import java.util.logging.{Handler, Level, LogRecord, Logger}

import org.postgresql.PGStatement
import org.postgresql.core.ServerVersion
import org.postgresql.jdbc.{PgConnection, PgStatement, PreferQueryMode}
import org.postgresql.util.{GT, PSQLState}

/**
 * Ported from pgjdbc's PreparedStatementTest.java.
 * Parameterized across BinaryMode (Regular/Force).
 */
class PreparedStatementTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  private val NUMERIC_MAX_PRECISION = 1000
  private val NUMERIC_MAX_DISPLAY_SCALE = NUMERIC_MAX_PRECISION

  // --- BrokenInputStream helper (ported from pgjdbc's BrokenInputStream.java) ---
  private class BrokenInputStream(is: InputStream, breakOn: Long) extends InputStream:
    private var numRead: Long = 0
    override def read(): Int =
      if breakOn > numRead then
        numRead += 1
        throw new IOException(s"I was told to break on $breakOn")
      is.read()
    override def available(): Int = is.available()

  // --- Per-BinaryMode fixture ---
  private def prepStmtFixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB(binaryMode.connProps)
      TestUtil.createTempTable(c, "streamtable", "bin bytea, str text")
      TestUtil.createTempTable(c, "texttable", "ch char(3), te text, vc varchar(3)")
      TestUtil.createTempTable(c, "intervaltable", "i interval")
      TestUtil.createTempTable(c, "inttable", "a int")
      TestUtil.createTempTable(c, "bool_tab",
        "bool_val boolean, null_val boolean, tf_val boolean, " +
        "truefalse_val boolean, yn_val boolean, yesno_val boolean, " +
        "onoff_val boolean, onezero_val boolean")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "streamtable")
      TestUtil.dropTable(c, "texttable")
      TestUtil.dropTable(c, "intervaltable")
      TestUtil.dropTable(c, "inttable")
      TestUtil.dropTable(c, "bool_tab")
      c.close()
  )

  private def getPreferQueryMode(con: Connection): PreferQueryMode =
    val pg = con.unwrap(classOf[PgConnection])
    if pg != null then pg.getPreferQueryMode() else PreferQueryMode.EXTENDED

  private def getNumberOfServerPreparedStatements(con: Connection, sql: String): Int =
    var pstmt: PreparedStatement = null
    var rs: ResultSet = null
    try
      pstmt = con.prepareStatement("select count(*) from pg_prepared_statements where statement = ?")
      pstmt.setString(1, sql)
      rs = pstmt.executeQuery()
      rs.next()
      rs.getInt(1)
    finally
      TestUtil.closeQuietly(rs)
      TestUtil.closeQuietly(pstmt)

  // --- Helper methods ---
  private def doSetBinaryStream(con: Connection, bais: ByteArrayInputStream, length: Int): Unit =
    val pstmt = con.prepareStatement("INSERT INTO streamtable (bin,str) VALUES (?,?)")
    pstmt.setBinaryStream(1, bais, length)
    pstmt.setString(2, null)
    pstmt.executeUpdate()
    pstmt.close()

  private def doSetAsciiStream(con: Connection, is: InputStream, length: Int): Unit =
    val pstmt = con.prepareStatement("INSERT INTO streamtable (bin,str) VALUES (?,?)")
    pstmt.setBytes(1, null)
    pstmt.setAsciiStream(2, is, length)
    pstmt.executeUpdate()
    pstmt.close()

  private def runBrokenStream(con: Connection, is: InputStream, length: Int): Unit =
    intercept[SQLException] {
      val pstmt = con.prepareStatement("INSERT INTO streamtable (bin,str) VALUES (?,?)")
      try
        pstmt.setBinaryStream(1, is, length)
        pstmt.setString(2, "Other")
        pstmt.executeUpdate()
      finally
        pstmt.close()
    }
    // verify the connection is still valid and the row didn't go in.
    val stmt = con.createStatement()
    val rs = stmt.executeQuery("SELECT COUNT(*) FROM streamtable")
    try
      assert(rs.next())
      assertEquals(rs.getInt(1), 0)
    finally
      rs.close()
      stmt.close()

  private def checkNaNLiterals(stmt: Statement, rs: ResultSet): Unit =
    rs.next()
    assert(java.lang.Double.isNaN(rs.getObject(3).asInstanceOf[Double]), "Double.isNaN((Double) rs.getObject")
    assert(java.lang.Double.isNaN(rs.getDouble(3)), "Double.isNaN(rs.getDouble")
    assert(java.lang.Float.isNaN(rs.getObject(2).asInstanceOf[Float]), "Float.isNaN((Float) rs.getObject")
    assert(java.lang.Float.isNaN(rs.getFloat(2)), "Float.isNaN(rs.getFloat")
    assert(java.lang.Double.isNaN(rs.getObject(1).asInstanceOf[Double]), "Double.isNaN((Double) rs.getObject")
    assert(java.lang.Double.isNaN(rs.getDouble(1)), "Double.isNaN(rs.getDouble")
    val e = intercept[SQLException] {
      rs.getBigDecimal(1)
    }
    assertEquals(e.getSQLState(), PSQLState.NUMERIC_VALUE_OUT_OF_RANGE.getState())
    assertEquals(e.getMessage(), GT.tr("Bad value for type {0} : {1}", "BigDecimal", "NaN"))
    rs.close()
    stmt.close()

  private def checkInfinityLiterals(rs: ResultSet): Unit =
    rs.next()
    TestUtil.assertObjectEquals(rs.getObject(1), Double.PositiveInfinity: java.lang.Double, "inf numeric rs.getObject")
    assertEquals(rs.getDouble(1), Double.PositiveInfinity, "inf numeric rs.getDouble")
    TestUtil.assertObjectEquals(rs.getObject(2), Float.PositiveInfinity: java.lang.Float, "inf real rs.getObject")
    assertEquals(rs.getFloat(2), Float.PositiveInfinity, "inf real rs.getFloat")
    TestUtil.assertObjectEquals(rs.getObject(3), Double.PositiveInfinity: java.lang.Double, "inf double precision rs.getObject")
    assertEquals(rs.getDouble(3), Double.PositiveInfinity, "inf double precision rs.getDouble")

    TestUtil.assertObjectEquals(rs.getObject(4), Double.NegativeInfinity: java.lang.Double, "-inf numeric rs.getObject")
    assertEquals(rs.getDouble(4), Double.NegativeInfinity, "-inf numeric rs.getDouble")
    TestUtil.assertObjectEquals(rs.getObject(5), Float.NegativeInfinity: java.lang.Float, "-inf real rs.getObject")
    assertEquals(rs.getFloat(5), Float.NegativeInfinity, "-inf real rs.getFloat")
    TestUtil.assertObjectEquals(rs.getObject(6), Double.NegativeInfinity: java.lang.Double, "-inf double precision rs.getObject")
    assertEquals(rs.getDouble(6), Double.NegativeInfinity, "-inf double precision rs.getDouble")

    val e1 = intercept[SQLException] {
      rs.getBigDecimal(1)
    }
    assertEquals(e1.getSQLState(), PSQLState.NUMERIC_VALUE_OUT_OF_RANGE.getState())
    assertEquals(e1.getMessage(), GT.tr("Bad value for type {0} : {1}", "BigDecimal", "Infinity"))

    val e2 = intercept[SQLException] {
      rs.getBigDecimal(4)
    }
    assertEquals(e2.getSQLState(), PSQLState.NUMERIC_VALUE_OUT_OF_RANGE.getState())
    assertEquals(e2.getMessage(), GT.tr("Bad value for type {0} : {1}", "BigDecimal", "-Infinity"))

  private def checkNaNParams(ps: PreparedStatement): Unit =
    val rs = ps.executeQuery()
    rs.next()
    assert(java.lang.Float.isNaN(rs.getObject(1).asInstanceOf[Float]), "Float.isNaN((Float) rs.getObject")
    assert(java.lang.Float.isNaN(rs.getFloat(1)), "Float.isNaN(rs.getFloat")
    assert(java.lang.Double.isNaN(rs.getObject(2).asInstanceOf[Double]), "Double.isNaN((Double) rs.getObject")
    assert(java.lang.Double.isNaN(rs.getDouble(2)), "Double.isNaN(rs.getDouble")
    TestUtil.assertObjectEquals(rs.getObject(3), Float.PositiveInfinity: java.lang.Float, "Float.POSITIVE_INFINITY rs.getObject")
    assertEquals(rs.getFloat(3), Float.PositiveInfinity, "Float.POSITIVE_INFINITY rs.getFloat")
    TestUtil.assertObjectEquals(rs.getObject(4), Double.PositiveInfinity: java.lang.Double, "Double.POSITIVE_INFINITY rs.getObject")
    assertEquals(rs.getDouble(4), Double.PositiveInfinity, "Double.POSITIVE_INFINITY rs.getDouble")
    TestUtil.assertObjectEquals(rs.getObject(5), Float.NegativeInfinity: java.lang.Float, "Float.NEGATIVE_INFINITY rs.getObject")
    assertEquals(rs.getFloat(5), Float.NegativeInfinity, "Float.NEGATIVE_INFINITY rs.getFloat")
    TestUtil.assertObjectEquals(rs.getObject(6), Double.NegativeInfinity: java.lang.Double, "Double.NEGATIVE_INFINITY rs.getObject")
    assertEquals(rs.getDouble(6), Double.NegativeInfinity, "Double.NEGATIVE_INFINITY rs.getDouble")
    TestUtil.closeQuietly(rs)
    TestUtil.closeQuietly(ps)

  private def testBooleanWithThreshold(con: Connection, prepareThreshold: Int): Unit =
    val pstmt = con.prepareStatement("insert into bool_tab values (?,?,?,?,?,?,?,?)")
    pstmt.asInstanceOf[PGStatement].setPrepareThreshold(prepareThreshold)

    // Test TRUE values
    pstmt.setBoolean(1, true)
    pstmt.setObject(1, java.lang.Boolean.TRUE)
    pstmt.setNull(2, Types.BIT)
    pstmt.setObject(3, 't', Types.BIT)
    pstmt.setObject(3, 'T', Types.BIT)
    pstmt.setObject(3, "t", Types.BIT)
    pstmt.setObject(4, "true", Types.BIT)
    pstmt.setObject(5, 'y', Types.BIT)
    pstmt.setObject(5, 'Y', Types.BIT)
    pstmt.setObject(5, "Y", Types.BIT)
    pstmt.setObject(6, "YES", Types.BIT)
    pstmt.setObject(7, "On", Types.BIT)
    pstmt.setObject(8, '1', Types.BIT)
    pstmt.setObject(8, "1", Types.BIT)
    assertEquals(pstmt.executeUpdate(), 1, "one row inserted, true values")
    // Test FALSE values
    pstmt.setBoolean(1, false)
    pstmt.setObject(1, java.lang.Boolean.FALSE)
    pstmt.setNull(2, Types.BOOLEAN)
    pstmt.setObject(3, 'f', Types.BOOLEAN)
    pstmt.setObject(3, 'F', Types.BOOLEAN)
    pstmt.setObject(3, "F", Types.BOOLEAN)
    pstmt.setObject(4, "false", Types.BOOLEAN)
    pstmt.setObject(5, 'n', Types.BOOLEAN)
    pstmt.setObject(5, 'N', Types.BOOLEAN)
    pstmt.setObject(5, "N", Types.BOOLEAN)
    pstmt.setObject(6, "NO", Types.BOOLEAN)
    pstmt.setObject(7, "Off", Types.BOOLEAN)
    pstmt.setObject(8, "0", Types.BOOLEAN)
    pstmt.setObject(8, '0', Types.BOOLEAN)
    assertEquals(pstmt.executeUpdate(), 1, "one row inserted, false values")
    // Test weird values
    pstmt.setObject(1, 0.toByte: java.lang.Byte, Types.BOOLEAN)
    pstmt.setObject(2, BigDecimal.ONE, Types.BOOLEAN)
    pstmt.setObject(3, 0L: java.lang.Long, Types.BOOLEAN)
    pstmt.setObject(4, 0x1: java.lang.Integer, Types.BOOLEAN)
    pstmt.setObject(5, 0.0f: java.lang.Float, Types.BOOLEAN)
    pstmt.setObject(5, 1.0d: java.lang.Double, Types.BOOLEAN)
    pstmt.setObject(5, 0.0f: java.lang.Float, Types.BOOLEAN)
    pstmt.setObject(6, Integer.valueOf("1"), Types.BOOLEAN)
    pstmt.setObject(7, new BigInteger("0"), Types.BOOLEAN)
    pstmt.clearParameters()
    pstmt.close()

    val pstmt2 = con.prepareStatement("select * from bool_tab")
    pstmt2.asInstanceOf[PGStatement].setPrepareThreshold(prepareThreshold)
    val rs = pstmt2.executeQuery()

    assert(rs.next())
    assert(rs.getBoolean(1), s"expected true, received ${rs.getBoolean(1)}")
    rs.getFloat(2)
    assert(rs.wasNull())
    assert(rs.getBoolean(3), s"expected true, received ${rs.getBoolean(3)}")
    assert(rs.getBoolean(4), s"expected true, received ${rs.getBoolean(4)}")
    assert(rs.getBoolean(5), s"expected true, received ${rs.getBoolean(5)}")
    assert(rs.getBoolean(6), s"expected true, received ${rs.getBoolean(6)}")
    assert(rs.getBoolean(7), s"expected true, received ${rs.getBoolean(7)}")
    assert(rs.getBoolean(8), s"expected true, received ${rs.getBoolean(8)}")

    assert(rs.next())
    assert(!rs.getBoolean(1), s"expected false, received ${rs.getBoolean(1)}")
    rs.getBoolean(2)
    assert(rs.wasNull())
    assert(!rs.getBoolean(3), s"expected false, received ${rs.getBoolean(3)}")
    assert(!rs.getBoolean(4), s"expected false, received ${rs.getBoolean(4)}")
    assert(!rs.getBoolean(5), s"expected false, received ${rs.getBoolean(5)}")
    assert(!rs.getBoolean(6), s"expected false, received ${rs.getBoolean(6)}")
    assert(!rs.getBoolean(7), s"expected false, received ${rs.getBoolean(7)}")
    assert(!rs.getBoolean(8), s"expected false, received ${rs.getBoolean(8)}")

    rs.close()
    pstmt2.close()

    val pstmt3 = con.prepareStatement("TRUNCATE TABLE bool_tab")
    pstmt3.executeUpdate()
    pstmt3.close()

  private def assertFirstParameterTypeName(msg: String, expected: String, ps: PreparedStatement, preferQueryMode: PreferQueryMode): Unit =
    if preferQueryMode == PreferQueryMode.SIMPLE then return
    val pmd = ps.getParameterMetaData()
    assertEquals(pmd.getParameterTypeName(1), expected, s"getParameterMetaData().getParameterTypeName(1) $msg")

  // ============================================================
  // Test registrations, parameterized across BinaryMode
  // ============================================================
  for binaryMode <- BinaryMode.values do
    val fix = prepStmtFixture(binaryMode)
    val suffix = s" ($binaryMode)"

    // --- testSetBinaryStream ---
    fix.test(s"testSetBinaryStream$suffix") { con =>
      val buf = new Array[Byte](10)
      for i <- 0 until buf.length do buf(i) = i.toByte

      doSetBinaryStream(con, null, 0)

      doSetBinaryStream(con, new ByteArrayInputStream(new Array[Byte](0)), 0)

      doSetBinaryStream(con, new ByteArrayInputStream(buf), 0)

      doSetBinaryStream(con, new ByteArrayInputStream(buf), 10)
    }

    // --- testSetAsciiStream ---
    fix.test(s"testSetAsciiStream$suffix") { con =>
      val baos = new ByteArrayOutputStream()
      val pw = new PrintWriter(new OutputStreamWriter(baos, "ASCII"))
      pw.println("Hello")
      pw.flush()

      doSetAsciiStream(con, new ByteArrayInputStream(baos.toByteArray()), 0)
      doSetAsciiStream(con, new ByteArrayInputStream(baos.toByteArray()), 6)
      doSetAsciiStream(con, new ByteArrayInputStream(baos.toByteArray()), 100)
    }

    // --- testExecuteStringOnPreparedStatement ---
    fix.test(s"testExecuteStringOnPreparedStatement$suffix") { con =>
      val pstmt = con.prepareStatement("SELECT 1")
      intercept[SQLException] {
        pstmt.executeQuery("SELECT 2")
      }
      intercept[SQLException] {
        pstmt.executeUpdate("UPDATE streamtable SET bin=bin")
      }
      intercept[SQLException] {
        pstmt.execute("UPDATE streamtable SET bin=bin")
      }
    }

    // --- testBinaryStreamErrorsRestartable ---
    fix.test(s"testBinaryStreamErrorsRestartable$suffix") { con =>
      val buf = new Array[Byte](10)
      for i <- 0 until buf.length do buf(i) = i.toByte

      // InputStream is shorter than the length argument implies.
      var is: InputStream = new ByteArrayInputStream(buf)
      runBrokenStream(con, is, buf.length + 1)

      // InputStream throws an Exception during read.
      is = new BrokenInputStream(new ByteArrayInputStream(buf), buf.length / 2)
      runBrokenStream(con, is, buf.length)

      // Invalid length < 0.
      is = new ByteArrayInputStream(buf)
      runBrokenStream(con, is, -1)

      // Total Bind message length too long.
      is = new ByteArrayInputStream(buf)
      runBrokenStream(con, is, Integer.MAX_VALUE)
    }

    // --- ByteArrayInputStream_setBinaryStream_toString ---
    fix.test(s"ByteArrayInputStream_setBinaryStream_toString$suffix") { con =>
      val pstmt = con.prepareStatement("INSERT INTO streamtable VALUES (?,?)")
      try
        val buf = Array[Byte](0, 1, 2, 3, 4, 5, 6, 7, 8, 9)
        val byteStream = new ByteArrayInputStream(buf)

        pstmt.setBinaryStream(1, byteStream, buf.length)
        assertEquals(pstmt.toString(), "INSERT INTO streamtable VALUES (?,?)",
          "InputStream parameter should come as ?, and the second parameter is unset, so it should be ? as well")

        pstmt.setString(2, "test")

        val expected = "INSERT INTO streamtable VALUES (?,('test'))"
        assertEquals(pstmt.toString(), expected,
          "InputStream parameter should come as ? when calling PreparedStatement#toString as we can't process input stream twice yet")

        assertEquals(pstmt.toString(), expected,
          "InputStream parameter should come as ? when calling PreparedStatement#toString as we can't process input stream twice yet")

        pstmt.execute()

        assertEquals(pstmt.toString(), expected,
          "PreparedStatement#toString after .execute()")
      finally
        pstmt.close()
    }

    // --- ByteArrayInputStream_setBinaryStream_addBatch_toString ---
    fix.test(s"ByteArrayInputStream_setBinaryStream_addBatch_toString$suffix") { con =>
      val pstmt = con.prepareStatement("INSERT INTO streamtable VALUES (?,?)")
      try
        pstmt.setBinaryStream(1, new ByteArrayInputStream(Array[Byte](0, 1)), 2)
        pstmt.setString(2, "line1")
        pstmt.addBatch()
        pstmt.setBinaryStream(1, new ByteArrayInputStream(Array[Byte](0, 1, 2)), 3)
        pstmt.setString(2, "line2")
        pstmt.addBatch()

        val expected = "INSERT INTO streamtable VALUES (?,('line1'));\n" +
          "INSERT INTO streamtable VALUES (?,('line2'))"
        assertEquals(pstmt.toString(), expected,
          "InputStream parameter should come as ? when calling PreparedStatement#toString as we can't process input stream twice yet")

        assertEquals(pstmt.toString(), expected,
          "InputStream parameter should come as ? when calling PreparedStatement#toString as we can't process input stream twice yet")

        pstmt.executeBatch()

        assertEquals(pstmt.toString(), "INSERT INTO streamtable VALUES (?,('line2'))",
          "PreparedStatement#toString after executeBatch() seem to equal to the latest parameter row")
      finally
        pstmt.close()
    }

    // --- ByteArray_setBytes_toString ---
    fix.test(s"ByteArray_setBytes_toString$suffix") { con =>
      val pstmt = con.prepareStatement("INSERT INTO streamtable VALUES (?,?)")
      try
        val buf = Array[Byte](0, 1, 2, 3, 4, 5, 6, 7, 8, 9)

        pstmt.setBytes(1, buf)

        assertEquals(pstmt.toString(), "INSERT INTO streamtable VALUES ('\\x00010203040506070809'::bytea,?)",
          "byte[] parameter could be rendered, and the second parameter is unset, so it should be ? as well")

        pstmt.setString(2, "test")

        val expected = "INSERT INTO streamtable VALUES ('\\x00010203040506070809'::bytea,('test'))"
        assertEquals(pstmt.toString(), expected,
          "byte[] should be rendered when calling PreparedStatement#toString")

        assertEquals(pstmt.toString(), expected,
          "byte[] should be rendered when calling PreparedStatement#toString")

        pstmt.execute()

        assertEquals(pstmt.toString(), expected,
          "PreparedStatement#toString after .execute()")
      finally
        pstmt.close()
    }

    // --- ByteArray_setBytes_addBatch_toString ---
    fix.test(s"ByteArray_setBytes_addBatch_toString$suffix") { con =>
      val pstmt = con.prepareStatement("INSERT INTO streamtable VALUES (?,?)")
      try
        pstmt.setBytes(1, Array[Byte](0, 1))
        pstmt.setString(2, "line1")
        pstmt.addBatch()

        pstmt.setBytes(1, Array[Byte](0, 1, 2))
        pstmt.setString(2, "line2")
        pstmt.addBatch()

        val expected = "INSERT INTO streamtable VALUES ('\\x0001'::bytea,('line1'));\n" +
          "INSERT INTO streamtable VALUES ('\\x000102'::bytea,('line2'))"
        assertEquals(pstmt.toString(), expected,
          "byte[] should be rendered when calling PreparedStatement#toString")

        assertEquals(pstmt.toString(), expected,
          "byte[] should be rendered when calling PreparedStatement#toString")

        pstmt.executeBatch()

        assertEquals(pstmt.toString(), "INSERT INTO streamtable VALUES ('\\x000102'::bytea,('line2'))",
          "PreparedStatement#toString after executeBatch() seem to equal to the latest parameter row")
      finally
        pstmt.close()
    }

    // --- testTrailingSpaces ---
    fix.test(s"testTrailingSpaces$suffix") { con =>
      var pstmt = con.prepareStatement("INSERT INTO texttable (ch, te, vc) VALUES (?, ?, ?) ")
      val str = "a  "
      pstmt.setString(1, str)
      pstmt.setString(2, str)
      pstmt.setString(3, str)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("SELECT ch, te, vc FROM texttable WHERE ch=? AND te=? AND vc=?")
      pstmt.setString(1, str)
      pstmt.setString(2, str)
      pstmt.setString(3, str)
      val rs = pstmt.executeQuery()
      assert(rs.next())
      assertEquals(rs.getString(1), str)
      assertEquals(rs.getString(2), str)
      assertEquals(rs.getString(3), str)
      rs.close()
      pstmt.close()
    }

    // --- testBinds ---
    fix.test(s"testBinds$suffix") { con =>
      // braces around (42) are required to puzzle the parser
      val query = "INSERT INTO inttable(a) VALUES (?);SELECT (42)"
      val ps = con.prepareStatement(query)
      ps.setInt(1, 100500)
      ps.execute()
      var rs = ps.getResultSet()
      assertEqualsO(rs, null, "insert produces no results ==> getResultSet should be null")
      assert(ps.getMoreResults(), "There are two statements => getMoreResults should be true")
      rs = ps.getResultSet()
      assert(rs != null, "select produces results ==> getResultSet should be not null")
      assert(rs.next(), "select produces 1 row ==> rs.next should be true")
      assertEquals(rs.getInt(1), 42, s"second result of query $query")
      TestUtil.closeQuietly(rs)
      TestUtil.closeQuietly(ps)
    }

    // --- testSetNull ---
    fix.test(s"testSetNull$suffix") { con =>
      // valid: fully qualified type to setNull()
      var pstmt = con.prepareStatement("INSERT INTO texttable (te) VALUES (?)")
      pstmt.setNull(1, Types.VARCHAR)
      pstmt.executeUpdate()

      // valid: fully qualified type to setObject()
      pstmt.setObject(1, null, Types.VARCHAR)
      pstmt.executeUpdate()

      // valid: setObject() with partial type info and a typed "null object instance"
      val dummy = new org.postgresql.util.PGobject()
      dummy.setType("text")
      dummy.setValue(null)
      pstmt.setObject(1, dummy, Types.OTHER)
      pstmt.executeUpdate()

      // setObject() with no type info
      pstmt.setObject(1, null)
      pstmt.executeUpdate()

      // setObject() with insufficient type info
      pstmt.setObject(1, null, Types.OTHER)
      pstmt.executeUpdate()

      // setNull() with insufficient type info
      pstmt.setNull(1, Types.OTHER)
      pstmt.executeUpdate()

      pstmt.close()

      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3))
      pstmt = con.prepareStatement("select 'ok' where ?=? or (? is null) ")
      pstmt.setObject(1, UUID.randomUUID(), Types.OTHER)
      pstmt.setNull(2, Types.OTHER, "uuid")
      pstmt.setNull(3, Types.OTHER, "uuid")
      val rs = pstmt.executeQuery()

      assert(rs.next())
      assertEquals(rs.getObject(1), "ok")

      rs.close()
      pstmt.close()
    }

    // --- testSingleQuotes ---
    fix.test(s"testSingleQuotes$suffix") { con =>
      // This test is only relevant for PostgreSQL 18 and below
      // as of 4576208 in postgres non-standard strings now throw an error.
      // DisabledIfServerVersionGreater("19") — skip on PG 19+
      assume(!TestUtil.haveMinimumServerVersion(con, ServerVersion.from("190000")),
        "testSingleQuotes is disabled for PostgreSQL 19+")

      val testStrings = Array(
        "bare ? question mark",
        "quoted \\' single quote",
        "doubled '' single quote",
        "octal \\060 constant",
        "escaped \\? question mark",
        "double \\\\ backslash",
        "double \" quote"
      )

      val testStringsStdConf = Array(
        "bare ? question mark",
        "quoted '' single quote",
        "doubled '' single quote",
        "octal 0 constant",
        "escaped ? question mark",
        "double \\ backslash",
        "double \" quote"
      )

      val expected = Array(
        "bare ? question mark",
        "quoted ' single quote",
        "doubled ' single quote",
        "octal 0 constant",
        "escaped ? question mark",
        "double \\ backslash",
        "double \" quote"
      )

      val oldStdStrings = con.unwrap(classOf[PgConnection]).getStandardConformingStrings()
      val stmt = con.createStatement()

      // Test with standard_conforming_strings turned off.
      stmt.execute("SET standard_conforming_strings TO off")
      for i <- testStrings.indices do
        val pstmt = con.prepareStatement(s"SELECT '${testStrings(i)}'")
        val rs = pstmt.executeQuery()
        assert(rs.next())
        assertEquals(rs.getString(1), expected(i))
        rs.close()
        pstmt.close()

      // Test with standard_conforming_strings turned off...
      // ... using the escape string syntax (E'').
      stmt.execute("SET standard_conforming_strings TO on")
      for i <- testStrings.indices do
        val pstmt = con.prepareStatement(s"SELECT E'${testStrings(i)}'")
        val rs = pstmt.executeQuery()
        assert(rs.next())
        assertEquals(rs.getString(1), expected(i))
        rs.close()
        pstmt.close()

      // ... using standard conforming input strings.
      for i <- testStringsStdConf.indices do
        val pstmt = con.prepareStatement(s"SELECT '${testStringsStdConf(i)}'")
        val rs = pstmt.executeQuery()
        assert(rs.next())
        assertEquals(rs.getString(1), expected(i))
        rs.close()
        pstmt.close()

      stmt.execute(s"SET standard_conforming_strings TO ${if oldStdStrings then "on" else "off"}")
      stmt.close()
    }

    // --- testDoubleQuotes ---
    fix.test(s"testDoubleQuotes$suffix") { con =>
      val testStrings = Array(
        "bare ? question mark",
        "single ' quote",
        "doubled '' single quote",
        "doubled \"\" double quote",
        "no backslash interpretation here: \\"
      )

      for testString <- testStrings do
        var pstmt = con.prepareStatement(s"""CREATE TABLE "$testString" (i integer)""")
        pstmt.executeUpdate()
        pstmt.close()

        pstmt = con.prepareStatement(s"""DROP TABLE "$testString"""")
        pstmt.executeUpdate()
        pstmt.close()
    }

    // --- testDollarQuotes ---
    fix.test(s"testDollarQuotes$suffix") { con =>
      var st = con.prepareStatement("SELECT $$;$$ WHERE $x$?$x$=$_0$?$_0$ AND $$?$$=?")
      st.setString(1, "?")
      var rs = st.executeQuery()
      assert(rs.next())
      assertEquals(rs.getString(1), ";")
      assert(!rs.next())
      st.close()

      st = con.prepareStatement(
        "SELECT $__$;$__$ WHERE ''''=$q_1$'$q_1$ AND ';'=?;" +
        "SELECT $x$$a$;$x $a$$x$ WHERE $$;$$=? OR ''=$c$c$;$c$;" +
        "SELECT ?")
      st.setString(1, ";")
      st.setString(2, ";")
      st.setString(3, "$a$ $a$")

      assert(st.execute())
      rs = st.getResultSet()
      assert(rs.next())
      assertEquals(rs.getString(1), ";")
      assert(!rs.next())

      assert(st.getMoreResults())
      rs = st.getResultSet()
      assert(rs.next())
      assertEquals(rs.getString(1), "$a$;$x $a$")
      assert(!rs.next())

      assert(st.getMoreResults())
      rs = st.getResultSet()
      assert(rs.next())
      assertEquals(rs.getString(1), "$a$ $a$")
      assert(!rs.next())
      st.close()
    }

    // --- testDollarQuotesAndIdentifiers ---
    fix.test(s"testDollarQuotesAndIdentifiers$suffix") { con =>
      con.createStatement().execute("CREATE TEMP TABLE a$b$c(a varchar, b varchar)")
      var st = con.prepareStatement("INSERT INTO a$b$c (a, b) VALUES (?, ?)")
      st.setString(1, "a")
      st.setString(2, "b")
      st.executeUpdate()
      st.close()

      con.createStatement().execute("CREATE TEMP TABLE e$f$g(h varchar, e$f$g varchar) ")
      st = con.prepareStatement("UPDATE e$f$g SET h = ? || e$f$g")
      st.setString(1, "a")
      st.executeUpdate()
      st.close()
    }

    // --- testComments ---
    fix.test(s"testComments$suffix") { con =>
      var st = con.prepareStatement("SELECT /*?*/ /*/*/*/**/*/*/*/1;SELECT ?;--SELECT ?")
      st.setString(1, "a")
      assert(st.execute())
      assert(st.getMoreResults())
      assert(!st.getMoreResults())
      st.close()

      st = con.prepareStatement("SELECT /**/'?'/*/**/*/ WHERE '?'=/*/*/*?*/*/*/--?\n?")
      st.setString(1, "?")
      val rs = st.executeQuery()
      assert(rs.next())
      assertEquals(rs.getString(1), "?")
      assert(!rs.next())
      st.close()
    }

    // --- testDoubleQuestionMark ---
    fix.test(s"testDoubleQuestionMark$suffix") { con =>
      val preferQueryMode = getPreferQueryMode(con)
      var st = con.prepareStatement("select ??- lseg '((-1,0),(1,0))';")
      var rs = st.executeQuery()
      assert(rs.next())
      val expectedVal = if binaryMode == BinaryMode.Force && preferQueryMode != PreferQueryMode.SIMPLE then "true" else "t"
      assertEquals(rs.getString(1), expectedVal)
      assert(!rs.next())
      st.close()

      st = con.prepareStatement("select lseg '((-1,0),(1,0))' ??# box '((-2,-2),(2,2))';")
      rs = st.executeQuery()
      assert(rs.next())
      assertEquals(rs.getString(1), expectedVal)
      assert(!rs.next())
      st.close()
    }

    // --- testNumeric ---
    fix.test(s"testNumeric$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE TEMP TABLE numeric_tab (max_numeric_positive numeric, min_numeric_positive numeric, max_numeric_negative numeric, min_numeric_negative numeric, null_value numeric)")
      pstmt.executeUpdate()
      pstmt.close()

      val wholeDigits = Array.fill(NUMERIC_MAX_DISPLAY_SCALE)('9')
      val fractionDigits = Array.fill(NUMERIC_MAX_PRECISION)('9')

      val maxValueString = new String(wholeDigits)
      val minValueString = new String(fractionDigits)
      val values = new Array[BigDecimal](4)
      values(0) = new BigDecimal(maxValueString)
      values(1) = new BigDecimal("-" + maxValueString)
      values(2) = new BigDecimal(minValueString)
      values(3) = new BigDecimal("-" + minValueString)

      pstmt = con.prepareStatement("insert into numeric_tab values (?,?,?,?,?)")
      for i <- 1 to 4 do
        pstmt.setBigDecimal(i, values(i - 1))
      pstmt.setNull(5, Types.NUMERIC)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from numeric_tab")
      val rs = pstmt.executeQuery()
      assert(rs.next())
      for i <- 1 to 4 do
        assertEquals(rs.getBigDecimal(i).compareTo(values(i - 1)), 0)
      rs.getDouble(5)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testDouble ---
    fix.test(s"testDouble$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE TEMP TABLE double_tab (max_double float, min_double float, null_value float)")
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("insert into double_tab values (?,?,?)")
      pstmt.setDouble(1, 1.0E125)
      pstmt.setDouble(2, 1.0E-130)
      pstmt.setNull(3, Types.DOUBLE)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from double_tab")
      val rs = pstmt.executeQuery()
      assert(rs.next())
      assertEquals(rs.getDouble(1), 1.0E125)
      assertEquals(rs.getDouble(2), 1.0E-130)
      rs.getDouble(3)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testFloat ---
    fix.test(s"testFloat$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE TEMP TABLE float_tab (max_float real, min_float real, null_value real)")
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("insert into float_tab values (?,?,?)")
      pstmt.setFloat(1, 1.0E37f)
      pstmt.setFloat(2, 1.0E-37f)
      pstmt.setNull(3, Types.FLOAT)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from float_tab")
      val rs = pstmt.executeQuery()
      assert(rs.next())
      assertEquals(rs.getFloat(1), 1.0E37f, s"expected 1.0E37,received ${rs.getFloat(1)}")
      assertEquals(rs.getFloat(2), 1.0E-37f, s"expected 1.0E-37,received ${rs.getFloat(2)}")
      rs.getDouble(3)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testNaNLiteralsSimpleStatement ---
    fix.test(s"testNaNLiteralsSimpleStatement$suffix") { con =>
      val stmt = con.createStatement()
      val rs = stmt.executeQuery("select 'NaN'::numeric, 'NaN'::real, 'NaN'::double precision")
      checkNaNLiterals(stmt, rs)
    }

    // --- testNaNLiteralsPreparedStatement ---
    fix.test(s"testNaNLiteralsPreparedStatement$suffix") { con =>
      val stmt = con.prepareStatement("select 'NaN'::numeric, 'NaN'::real, 'NaN'::double precision")
      checkNaNLiterals(stmt, stmt.executeQuery())
    }

    // --- testInfinityLiteralsSimpleStatement ---
    fix.test(s"testInfinityLiteralsSimpleStatement$suffix") { con =>
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v14),
        "v14 introduced 'Infinity'::numeric")

      val query = "SELECT 'Infinity'::numeric, 'Infinity'::real, 'Infinity'::double precision, " +
        "'-Infinity'::numeric, '-Infinity'::real, '-Infinity'::double precision"
      val stmt = con.createStatement()
      val rs = stmt.executeQuery(query)
      try checkInfinityLiterals(rs)
      finally
        rs.close()
        stmt.close()
    }

    // --- testInfinityLiteralsPreparedStatement ---
    fix.test(s"testInfinityLiteralsPreparedStatement$suffix") { con =>
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v14),
        "v14 introduced 'Infinity'::numeric")

      val query = "SELECT 'Infinity'::numeric, 'Infinity'::real, 'Infinity'::double precision, " +
        "'-Infinity'::numeric, '-Infinity'::real, '-Infinity'::double precision"
      val stmt = con.prepareStatement(query)
      val rs = stmt.executeQuery()
      try checkInfinityLiterals(rs)
      finally
        rs.close()
        stmt.close()
    }

    // --- testSpecialSetDoubleFloat ---
    fix.test(s"testSpecialSetDoubleFloat$suffix") { con =>
      val ps = con.prepareStatement("select ?, ?, ?, ?, ?, ?")
      ps.setFloat(1, Float.NaN)
      ps.setDouble(2, Double.NaN)
      ps.setFloat(3, Float.PositiveInfinity)
      ps.setDouble(4, Double.PositiveInfinity)
      ps.setFloat(5, Float.NegativeInfinity)
      ps.setDouble(6, Double.NegativeInfinity)
      checkNaNParams(ps)
    }

    // --- testSpecialSetObject ---
    fix.test(s"testSpecialSetObject$suffix") { con =>
      val ps = con.prepareStatement("select ?, ?, ?, ?, ?, ?")
      ps.setObject(1, Float.NaN: java.lang.Float)
      ps.setObject(2, Double.NaN: java.lang.Double)
      ps.setObject(3, Float.PositiveInfinity: java.lang.Float)
      ps.setObject(4, Double.PositiveInfinity: java.lang.Double)
      ps.setObject(5, Float.NegativeInfinity: java.lang.Float)
      ps.setObject(6, Double.NegativeInfinity: java.lang.Double)
      checkNaNParams(ps)
    }

    // --- testBoolean ---
    fix.test(s"testBoolean$suffix") { con =>
      testBooleanWithThreshold(con, 0)
      testBooleanWithThreshold(con, 1)
      testBooleanWithThreshold(con, 5)
      testBooleanWithThreshold(con, -1)
    }

    // --- testBadBoolean ---
    fix.test(s"testBadBoolean$suffix") { con =>
      val pstmt = con.prepareStatement("INSERT INTO bool_tab VALUES (?)")
      try
        val e1 = intercept[SQLException] {
          pstmt.setObject(1, "this is not boolean", Types.BOOLEAN)
        }
        assertEquals(e1.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e1.getMessage(), "Cannot cast to boolean: \"this is not boolean\"")

        val e2 = intercept[SQLException] {
          pstmt.setObject(1, 'X', Types.BOOLEAN)
        }
        assertEquals(e2.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e2.getMessage(), "Cannot cast to boolean: \"X\"")

        val e3 = intercept[SQLException] {
          val obj = new java.io.File("")
          pstmt.setObject(1, obj, Types.BOOLEAN)
        }
        assertEquals(e3.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e3.getMessage(), "Cannot cast to boolean")

        val e4 = intercept[SQLException] {
          pstmt.setObject(1, "1.0", Types.BOOLEAN)
        }
        assertEquals(e4.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e4.getMessage(), "Cannot cast to boolean: \"1.0\"")

        val e5 = intercept[SQLException] {
          pstmt.setObject(1, "-1", Types.BOOLEAN)
        }
        assertEquals(e5.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e5.getMessage(), "Cannot cast to boolean: \"-1\"")

        val e6 = intercept[SQLException] {
          pstmt.setObject(1, "ok", Types.BOOLEAN)
        }
        assertEquals(e6.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e6.getMessage(), "Cannot cast to boolean: \"ok\"")

        val e7 = intercept[SQLException] {
          pstmt.setObject(1, 0.99f: java.lang.Float, Types.BOOLEAN)
        }
        assertEquals(e7.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e7.getMessage(), "Cannot cast to boolean: \"0.99\"")

        val e8 = intercept[SQLException] {
          pstmt.setObject(1, -0.01d: java.lang.Double, Types.BOOLEAN)
        }
        assertEquals(e8.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e8.getMessage(), "Cannot cast to boolean: \"-0.01\"")

        val e9 = intercept[SQLException] {
          pstmt.setObject(1, new java.sql.Date(0), Types.BOOLEAN)
        }
        assertEquals(e9.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e9.getMessage(), "Cannot cast to boolean")

        val e10 = intercept[SQLException] {
          pstmt.setObject(1, new BigInteger("1000"), Types.BOOLEAN)
        }
        assertEquals(e10.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e10.getMessage(), "Cannot cast to boolean: \"1000\"")

        val e11 = intercept[SQLException] {
          pstmt.setObject(1, Math.PI: java.lang.Double, Types.BOOLEAN)
        }
        assertEquals(e11.getSQLState(), PSQLState.CANNOT_COERCE.getState())
        assertEquals(e11.getMessage(), "Cannot cast to boolean: \"3.141592653589793\"")
      finally
        pstmt.close()
    }

    // --- testSetFloatInteger ---
    fix.test(s"testSetFloatInteger$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE temp TABLE float_tab (max_val float8, min_val float, null_val float8)")
      pstmt.executeUpdate()
      pstmt.close()

      val maxInteger: java.lang.Integer = 2147483647
      val minInteger: java.lang.Integer = -2147483648

      val maxFloat: java.lang.Double = 2147483647.0
      val minFloat: java.lang.Double = -2147483648.0

      pstmt = con.prepareStatement("insert into float_tab values (?,?,?)")
      pstmt.setObject(1, maxInteger, Types.FLOAT)
      pstmt.setObject(2, minInteger, Types.FLOAT)
      pstmt.setNull(3, Types.FLOAT)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from float_tab")
      val rs = pstmt.executeQuery()
      assert(rs.next())

      TestUtil.assertObjectEquals(rs.getObject(1), maxFloat)
      TestUtil.assertObjectEquals(rs.getObject(2), minFloat)
      rs.getFloat(3)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testSetFloatString ---
    fix.test(s"testSetFloatString$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE temp TABLE float_tab (max_val float8, min_val float8, null_val float8)")
      pstmt.executeUpdate()
      pstmt.close()

      val maxStringFloat = "1.0E37"
      val minStringFloat = "1.0E-37"
      val maxFloat = 1.0E37
      val minFloat = 1.0E-37

      pstmt = con.prepareStatement("insert into float_tab values (?,?,?)")
      pstmt.setObject(1, maxStringFloat, Types.FLOAT)
      pstmt.setObject(2, minStringFloat, Types.FLOAT)
      pstmt.setNull(3, Types.FLOAT)
      pstmt.executeUpdate()
      pstmt.setObject(1, "1.0", Types.FLOAT)
      pstmt.setObject(2, "0.0", Types.FLOAT)
      pstmt.setNull(3, Types.FLOAT)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from float_tab")
      val rs = pstmt.executeQuery()
      assert(rs.next())

      assertEquals(rs.getObject(1).asInstanceOf[Double], maxFloat)
      assertEquals(rs.getObject(2).asInstanceOf[Double], minFloat)
      assertEquals(rs.getDouble(1), maxFloat)
      assertEquals(rs.getDouble(2), minFloat)
      rs.getFloat(3)
      assert(rs.wasNull())

      assert(rs.next())
      assert(rs.getBoolean(1))
      assert(!rs.getBoolean(2))

      rs.close()
      pstmt.close()
    }

    // --- testSetFloatBigDecimal ---
    fix.test(s"testSetFloatBigDecimal$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE temp TABLE float_tab (max_val float8, min_val float8, null_val float8)")
      pstmt.executeUpdate()
      pstmt.close()

      val maxBigDecimalFloat = new BigDecimal("1.0E37")
      val minBigDecimalFloat = new BigDecimal("1.0E-37")
      val maxFloat = 1.0E37
      val minFloat = 1.0E-37

      pstmt = con.prepareStatement("insert into float_tab values (?,?,?)")
      pstmt.setObject(1, maxBigDecimalFloat, Types.FLOAT)
      pstmt.setObject(2, minBigDecimalFloat, Types.FLOAT)
      pstmt.setNull(3, Types.FLOAT)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from float_tab")
      val rs = pstmt.executeQuery()
      assert(rs.next())

      assertEquals(rs.getObject(1).asInstanceOf[Double], maxFloat)
      assertEquals(rs.getObject(2).asInstanceOf[Double], minFloat)
      rs.getFloat(3)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testSetTinyIntFloat ---
    fix.test(s"testSetTinyIntFloat$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE temp TABLE tiny_int (max_val int4, min_val int4, null_val int4)")
      pstmt.executeUpdate()
      pstmt.close()

      val maxInt: java.lang.Integer = 127
      val minInt: java.lang.Integer = -127
      val maxIntFloat: java.lang.Float = 127f
      val minIntFloat: java.lang.Float = -127f

      pstmt = con.prepareStatement("insert into tiny_int values (?,?,?)")
      pstmt.setObject(1, maxIntFloat, Types.TINYINT)
      pstmt.setObject(2, minIntFloat, Types.TINYINT)
      pstmt.setNull(3, Types.TINYINT)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from tiny_int")
      val rs = pstmt.executeQuery()
      assert(rs.next())

      TestUtil.assertObjectEquals(rs.getObject(1), maxInt, "maxInt as rs.getObject")
      TestUtil.assertObjectEquals(rs.getObject(2), minInt, "minInt as rs.getObject")
      rs.getObject(3)
      assert(rs.wasNull(), "rs.wasNull after rs.getObject")
      assertEquals(rs.getInt(1): java.lang.Integer, maxInt, "maxInt as rs.getInt")
      assertEquals(rs.getInt(2): java.lang.Integer, minInt, "minInt as rs.getInt")
      rs.getInt(3)
      assert(rs.wasNull(), "rs.wasNull after rs.getInt")
      assertEquals(rs.getLong(1): java.lang.Long, maxInt.toLong: java.lang.Long, "maxInt as rs.getLong")
      assertEquals(rs.getLong(2): java.lang.Long, minInt.toLong: java.lang.Long, "minInt as rs.getLong")
      rs.getLong(3)
      assert(rs.wasNull(), "rs.wasNull after rs.getLong")
      assertEquals(rs.getBigDecimal(1), BigDecimal.valueOf(maxInt.toLong), "maxInt as rs.getBigDecimal")
      assertEquals(rs.getBigDecimal(2), BigDecimal.valueOf(minInt.toLong), "minInt as rs.getBigDecimal")
      assertEqualsO(rs.getBigDecimal(3), null, "rs.getBigDecimal")
      assert(rs.wasNull(), "rs.getBigDecimal after rs.getLong")
      assertEquals(rs.getBigDecimal(1, 0), BigDecimal.valueOf(maxInt.toLong), "maxInt as rs.getBigDecimal(scale=0)")
      assertEquals(rs.getBigDecimal(2, 0), BigDecimal.valueOf(minInt.toLong), "minInt as rs.getBigDecimal(scale=0)")
      assertEqualsO(rs.getBigDecimal(3, 0), null, "rs.getBigDecimal(scale=0)")
      assert(rs.wasNull(), "rs.getBigDecimal after rs.getLong")
      assertEquals(rs.getBigDecimal(1, 1), BigDecimal.valueOf(maxInt.toLong).setScale(1, RoundingMode.HALF_EVEN), "maxInt as rs.getBigDecimal(scale=1)")
      assertEquals(rs.getBigDecimal(2, 1), BigDecimal.valueOf(minInt.toLong).setScale(1, RoundingMode.HALF_EVEN), "minInt as rs.getBigDecimal(scale=1)")
      rs.getFloat(3)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testSetSmallIntFloat ---
    fix.test(s"testSetSmallIntFloat$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE temp TABLE small_int (max_val int4, min_val int4, null_val int4)")
      pstmt.executeUpdate()
      pstmt.close()

      val maxInt: java.lang.Integer = 32767
      val minInt: java.lang.Integer = -32768
      val maxIntFloat: java.lang.Float = 32767f
      val minIntFloat: java.lang.Float = -32768f

      pstmt = con.prepareStatement("insert into small_int values (?,?,?)")
      pstmt.setObject(1, maxIntFloat, Types.SMALLINT)
      pstmt.setObject(2, minIntFloat, Types.SMALLINT)
      pstmt.setNull(3, Types.TINYINT)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from small_int")
      val rs = pstmt.executeQuery()
      assert(rs.next())

      TestUtil.assertObjectEquals(rs.getObject(1), maxInt)
      TestUtil.assertObjectEquals(rs.getObject(2), minInt)
      rs.getFloat(3)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testSetIntFloat ---
    fix.test(s"testSetIntFloat$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE temp TABLE int_TAB (max_val int4, min_val int4, null_val int4)")
      pstmt.executeUpdate()
      pstmt.close()

      val maxInt: java.lang.Integer = 1000
      val minInt: java.lang.Integer = -1000
      val maxIntFloat: java.lang.Float = 1000f
      val minIntFloat: java.lang.Float = -1000f

      pstmt = con.prepareStatement("insert into int_tab values (?,?,?)")
      pstmt.setObject(1, maxIntFloat, Types.INTEGER)
      pstmt.setObject(2, minIntFloat, Types.INTEGER)
      pstmt.setNull(3, Types.INTEGER)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from int_tab")
      val rs = pstmt.executeQuery()
      assert(rs.next())

      assertEquals(rs.getObject(1).asInstanceOf[Integer], maxInt)
      assertEquals(rs.getObject(2).asInstanceOf[Integer], minInt)
      rs.getFloat(3)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testSetBooleanDouble ---
    fix.test(s"testSetBooleanDouble$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE temp TABLE double_tab (max_val float, min_val float, null_val float)")
      pstmt.executeUpdate()
      pstmt.close()

      val dBooleanTrue: java.lang.Double = 1.0
      val dBooleanFalse: java.lang.Double = 0.0

      pstmt = con.prepareStatement("insert into double_tab values (?,?,?)")
      pstmt.setObject(1, java.lang.Boolean.TRUE, Types.DOUBLE)
      pstmt.setObject(2, java.lang.Boolean.FALSE, Types.DOUBLE)
      pstmt.setNull(3, Types.DOUBLE)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from double_tab")
      val rs = pstmt.executeQuery()
      assert(rs.next())

      TestUtil.assertObjectEquals(rs.getObject(1), dBooleanTrue)
      TestUtil.assertObjectEquals(rs.getObject(2), dBooleanFalse)
      rs.getFloat(3)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testSetBooleanNumeric ---
    fix.test(s"testSetBooleanNumeric$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE temp TABLE numeric_tab (max_val numeric(30,15), min_val numeric(30,15), null_val numeric(30,15))")
      pstmt.executeUpdate()
      pstmt.close()

      val dBooleanTrue = new BigDecimal(1)
      val dBooleanFalse = new BigDecimal(0)

      pstmt = con.prepareStatement("insert into numeric_tab values (?,?,?)")
      pstmt.setObject(1, java.lang.Boolean.TRUE, Types.NUMERIC, 2)
      pstmt.setObject(2, java.lang.Boolean.FALSE, Types.NUMERIC, 2)
      pstmt.setNull(3, Types.DOUBLE)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from numeric_tab")
      val rs = pstmt.executeQuery()
      assert(rs.next())

      assertEquals(rs.getObject(1).asInstanceOf[BigDecimal].compareTo(dBooleanTrue), 0)
      assertEquals(rs.getObject(2).asInstanceOf[BigDecimal].compareTo(dBooleanFalse), 0)
      rs.getFloat(3)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testSetBooleanDecimal ---
    fix.test(s"testSetBooleanDecimal$suffix") { con =>
      var pstmt = con.prepareStatement(
        "CREATE temp TABLE DECIMAL_TAB (max_val numeric(30,15), min_val numeric(30,15), null_val numeric(30,15))")
      pstmt.executeUpdate()
      pstmt.close()

      val dBooleanTrue = new BigDecimal(1)
      val dBooleanFalse = new BigDecimal(0)

      pstmt = con.prepareStatement("insert into DECIMAL_TAB values (?,?,?)")
      pstmt.setObject(1, java.lang.Boolean.TRUE, Types.DECIMAL, 2)
      pstmt.setObject(2, java.lang.Boolean.FALSE, Types.DECIMAL, 2)
      pstmt.setNull(3, Types.DOUBLE)
      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select * from DECIMAL_TAB")
      val rs = pstmt.executeQuery()
      assert(rs.next())

      assertEquals(rs.getObject(1).asInstanceOf[BigDecimal].compareTo(dBooleanTrue), 0)
      assertEquals(rs.getObject(2).asInstanceOf[BigDecimal].compareTo(dBooleanFalse), 0)
      rs.getFloat(3)
      assert(rs.wasNull())
      rs.close()
      pstmt.close()
    }

    // --- testSetObjectBigDecimalUnscaled ---
    fix.test(s"testSetObjectBigDecimalUnscaled$suffix") { con =>
      TestUtil.createTempTable(con, "decimal_scale", "n1 numeric, n2 numeric, n3 numeric, n4 numeric")
      var pstmt = con.prepareStatement("insert into decimal_scale values(?,?,?,?)")
      val v = new BigDecimal("3.141593")
      pstmt.setObject(1, v, Types.NUMERIC)

      val vs = v.toPlainString()
      pstmt.setObject(2, vs, Types.NUMERIC)

      val vf: java.lang.Float = java.lang.Float.valueOf(vs)
      pstmt.setObject(3, vf, Types.NUMERIC)

      val vd: java.lang.Double = java.lang.Double.valueOf(vs)
      pstmt.setObject(4, vd, Types.NUMERIC)

      pstmt.executeUpdate()
      pstmt.close()

      pstmt = con.prepareStatement("select n1,n2,n3,n4 from decimal_scale")
      val rs = pstmt.executeQuery()
      assert(rs.next())
      assertEquals(v.compareTo(rs.getBigDecimal(1)), 0, s"expected numeric set via BigDecimal $v stored as ${rs.getBigDecimal(1)}")
      assertEquals(v.compareTo(rs.getBigDecimal(2)), 0, s"expected numeric set via String$vs stored as ${rs.getBigDecimal(2)}")
      // float is really bad...
      assertEquals(v.compareTo(rs.getBigDecimal(3).setScale(6, RoundingMode.HALF_UP)), 0, s"expected numeric set via Float$vf stored as ${rs.getBigDecimal(3)}")
      assertEquals(v.compareTo(rs.getBigDecimal(4)), 0, s"expected numeric set via Double$vd stored as ${rs.getBigDecimal(4)}")

      rs.close()
      pstmt.close()
    }

    // --- testSetObjectBigDecimalWithScale ---
    fix.test(s"testSetObjectBigDecimalWithScale$suffix") { con =>
      TestUtil.createTempTable(con, "decimal_scale", "n1 numeric, n2 numeric, n3 numeric, n4 numeric")
      val psinsert = con.prepareStatement("insert into decimal_scale values(?,?,?,?)")
      val psselect = con.prepareStatement("select n1,n2,n3,n4 from decimal_scale")
      val pstruncate = con.prepareStatement("truncate table decimal_scale")

      val v = new BigDecimal("3.141593")
      val vs = v.toPlainString()
      val vf: java.lang.Float = java.lang.Float.valueOf(vs)
      val vd: java.lang.Double = java.lang.Double.valueOf(vs)

      for s <- 0 until 6 do
        psinsert.setObject(1, v, Types.NUMERIC, s)
        psinsert.setObject(2, vs, Types.NUMERIC, s)
        psinsert.setObject(3, vf, Types.NUMERIC, s)
        psinsert.setObject(4, vd, Types.NUMERIC, s)

        psinsert.executeUpdate()

        val rs = psselect.executeQuery()
        assert(rs.next())
        val vscaled = v.setScale(s, RoundingMode.HALF_UP)
        assertEquals(vscaled.compareTo(rs.getBigDecimal(1)), 0, s"expected numeric set via BigDecimal $v with scale $s stored as $vscaled")
        assertEquals(vscaled.compareTo(rs.getBigDecimal(2)), 0, s"expected numeric set via String$vs with scale $s stored as $vscaled")
        assertEquals(vscaled.compareTo(rs.getBigDecimal(3)), 0, s"expected numeric set via Float$vf with scale $s stored as $vscaled")
        assertEquals(vscaled.compareTo(rs.getBigDecimal(4)), 0, s"expected numeric set via Double$vd with scale $s stored as $vscaled")
        rs.close()
        pstruncate.executeUpdate()

      psinsert.close()
      psselect.close()
      pstruncate.close()
    }

    // --- testSetObjectWithBigDecimal ---
    fix.test(s"testSetObjectWithBigDecimal$suffix") { con =>
      TestUtil.createTempTable(con, "number_fallback", "n1 numeric")
      val psinsert = con.prepareStatement("insert into number_fallback values(?)")
      val psselect = con.prepareStatement("select n1 from number_fallback")

      psinsert.setObject(1, new BigDecimal("733"))
      psinsert.execute()

      val rs = psselect.executeQuery()
      assert(rs.next())
      assertEquals(new BigDecimal("733").compareTo(rs.getBigDecimal(1)), 0, s"expected 733, but received ${rs.getBigDecimal(1)}")

      psinsert.close()
      psselect.close()
    }

    // --- testSetObjectNumberFallbackWithBigInteger ---
    fix.test(s"testSetObjectNumberFallbackWithBigInteger$suffix") { con =>
      TestUtil.createTempTable(con, "number_fallback", "n1 numeric")
      val psinsert = con.prepareStatement("insert into number_fallback values(?)")
      val psselect = con.prepareStatement("select n1 from number_fallback")

      psinsert.setObject(1, new BigInteger("733"))
      psinsert.execute()

      val rs = psselect.executeQuery()
      assert(rs.next())
      assertEquals(new BigDecimal("733").compareTo(rs.getBigDecimal(1)), 0, s"expected 733, but received ${rs.getBigDecimal(1)}")

      psinsert.close()
      psselect.close()
    }

    // --- testSetObjectNumberFallbackWithAtomicLong ---
    fix.test(s"testSetObjectNumberFallbackWithAtomicLong$suffix") { con =>
      TestUtil.createTempTable(con, "number_fallback", "n1 numeric")
      val psinsert = con.prepareStatement("insert into number_fallback values(?)")
      val psselect = con.prepareStatement("select n1 from number_fallback")

      psinsert.setObject(1, new AtomicLong(733))
      psinsert.execute()

      val rs = psselect.executeQuery()
      assert(rs.next())
      assertEquals(new BigDecimal("733").compareTo(rs.getBigDecimal(1)), 0, s"expected 733, but received ${rs.getBigDecimal(1)}")

      psinsert.close()
      psselect.close()
    }

    // --- testUnknownSetObject ---
    fix.test(s"testUnknownSetObject$suffix") { con =>
      val preferQueryMode = getPreferQueryMode(con)
      val pstmt = con.prepareStatement("INSERT INTO intervaltable(i) VALUES (?)")

      pstmt.setString(1, "1 week")
      try
        pstmt.executeUpdate()
        assertEquals(preferQueryMode, PreferQueryMode.SIMPLE,
          "When using extended protocol, interval vs character varying type mismatch error is expected")
      catch
        case _: SQLException => // ERROR: column "i" is of type interval but expression is of type character varying

      pstmt.setObject(1, "1 week", Types.OTHER)
      pstmt.executeUpdate()
      pstmt.close()
    }

    // --- testSetObjectCharacter ---
    fix.test(s"testSetObjectCharacter$suffix") { con =>
      val ps = con.prepareStatement("INSERT INTO texttable(te) VALUES (?)")
      ps.setObject(1, 'z': java.lang.Character)
      ps.executeUpdate()
      ps.close()
    }

    // --- testStatementDescribe ---
    fix.test(s"testStatementDescribe$suffix") { con =>
      val pstmt = con.prepareStatement("SELECT ?::int")
      pstmt.setObject(1, 2, Types.OTHER)
      for _ <- 0 until 10 do
        val rs = pstmt.executeQuery()
        assert(rs.next())
        assertEquals(rs.getInt(1), 2)
        rs.close()
      pstmt.close()
    }

    // --- testBatchWithPrepareThreshold5 ---
    fix.test(s"testBatchWithPrepareThreshold5$suffix") { con =>
      assume(binaryMode == BinaryMode.Regular, "test requires regular binary mode")
      val preferQueryMode = getPreferQueryMode(con)
      assume(preferQueryMode != PreferQueryMode.SIMPLE,
        "simple protocol only does not support prepared statement requests")

      var pstmt = con.prepareStatement("CREATE temp TABLE batch_tab_threshold5 (id bigint, val bigint)")
      pstmt.executeUpdate()
      pstmt.close()

      // When using a prepareThreshold of 5, a batch update should use server-side prepare
      pstmt = con.prepareStatement("INSERT INTO batch_tab_threshold5 (id, val) VALUES (?,?)")
      pstmt.asInstanceOf[PgStatement].setPrepareThreshold(5)
      for _ <- 0 until 5 do
        for i <- 0 to 5 do
          pstmt.setLong(1, i.toLong)
          pstmt.setLong(2, i.toLong)
          pstmt.addBatch()
        pstmt.executeBatch()
      pstmt.close()
      assume(!con.unwrap(classOf[PgConnection]).getQueryExecutor().isReWriteBatchedInsertsEnabled(),
        "Test assertions below support only non-rewritten insert statements")
      assert(pstmt.asInstanceOf[PGStatement].isUseServerPrepare(),
        "prepareThreshold=5, so the statement should be server-prepared")
      assertEquals(
        getNumberOfServerPreparedStatements(con, "INSERT INTO batch_tab_threshold5 (id, val) VALUES ($1,$2)"), 1,
        "prepareThreshold=5, so the statement should be server-prepared")
    }

    // --- testBatchWithPrepareThreshold0 ---
    fix.test(s"testBatchWithPrepareThreshold0$suffix") { con =>
      assume(binaryMode == BinaryMode.Regular, "test requires regular binary mode")
      val preferQueryMode = getPreferQueryMode(con)
      assume(preferQueryMode != PreferQueryMode.SIMPLE,
        "simple protocol only does not support prepared statement requests")

      var pstmt = con.prepareStatement("CREATE temp TABLE batch_tab_threshold0 (id bigint, val bigint)")
      pstmt.executeUpdate()
      pstmt.close()

      // When using a prepareThreshold of 0, a batch update should not use server-side prepare
      pstmt = con.prepareStatement("INSERT INTO batch_tab_threshold0 (id, val) VALUES (?,?)")
      pstmt.asInstanceOf[PgStatement].setPrepareThreshold(0)
      for _ <- 0 until 5 do
        for i <- 0 to 5 do
          pstmt.setLong(1, i.toLong)
          pstmt.setLong(2, i.toLong)
          pstmt.addBatch()
        pstmt.executeBatch()
      pstmt.close()

      assert(!pstmt.asInstanceOf[PGStatement].isUseServerPrepare(),
        "prepareThreshold=0, so the statement should not be server-prepared")
      assertEquals(
        getNumberOfServerPreparedStatements(con, "INSERT INTO batch_tab_threshold0 (id, val) VALUES ($1,$2)"), 0,
        "prepareThreshold=0, so the statement should not be server-prepared")
    }

    // --- testSelectPrepareThreshold0AutoCommitFalseFetchSizeNonZero ---
    fix.test(s"testSelectPrepareThreshold0AutoCommitFalseFetchSizeNonZero$suffix") { con =>
      assume(binaryMode == BinaryMode.Regular, "test requires regular binary mode")
      val preferQueryMode = getPreferQueryMode(con)
      assume(preferQueryMode != PreferQueryMode.SIMPLE,
        "simple protocol only does not support prepared statement requests")

      con.setAutoCommit(false)
      var pstmt: PreparedStatement = null
      var rs: ResultSet = null
      try
        pstmt = con.prepareStatement("SELECT 42")
        pstmt.asInstanceOf[PgStatement].setPrepareThreshold(0)
        pstmt.setFetchSize(1)
        rs = pstmt.executeQuery()
        rs.next()
        assertEquals(rs.getInt(1), 42)
      finally
        TestUtil.closeQuietly(rs)
        TestUtil.closeQuietly(pstmt)

      assert(!pstmt.asInstanceOf[PGStatement].isUseServerPrepare(),
        "prepareThreshold=0, so the statement should not be server-prepared")

      assertEquals(
        getNumberOfServerPreparedStatements(con, "SELECT 42"), 0,
        "prepareThreshold=0, so the statement should not be server-prepared")
    }

    // --- testInappropriateStatementSharing ---
    fix.test(s"testInappropriateStatementSharing$suffix") { con =>
      val preferQueryMode = getPreferQueryMode(con)
      val ps = con.prepareStatement("SELECT ?::timestamp")
      assertFirstParameterTypeName("after prepare ?::timestamp bind type should be timestamp", "timestamp", ps, preferQueryMode)
      try
        val ts = new Timestamp(1474997614836L)
        // Since PreparedStatement isn't cached immediately, we need some warm up
        for _ <- 0 until 3 do
          // Flip statement to use Oid.DATE
          ps.setNull(1, Types.DATE)
          assertFirstParameterTypeName("set parameter to DATE", "date", ps, preferQueryMode)
          var rs = ps.executeQuery()
          assertFirstParameterTypeName("set parameter to DATE (executeQuery should not affect parameterMetadata)",
            "date", ps, preferQueryMode)
          try
            assert(rs.next())
            assertEqualsO(rs.getObject(1), null,
              "NULL DATE converted to TIMESTAMP should return NULL value on getObject")
          finally
            rs.close()

          // Flop statement to use Oid.UNSPECIFIED
          ps.setTimestamp(1, ts)
          assertFirstParameterTypeName("set parameter to Timestamp", "timestamp", ps, preferQueryMode)
          rs = ps.executeQuery()
          assertFirstParameterTypeName("set parameter to Timestamp (executeQuery should not affect parameterMetadata)",
            "timestamp", ps, preferQueryMode)
          try
            assert(rs.next())
            TestUtil.assertObjectEquals(rs.getObject(1), ts,
              "Looks like we got a narrowing of the data (TIMESTAMP -> DATE). It might caused by inappropriate caching of the statement.")
          finally
            rs.close()
      finally
        ps.close()
    }

    // --- testAlternatingBindType ---
    fix.test(s"testAlternatingBindType$suffix") { con =>
      assume(binaryMode == BinaryMode.Force, "test requires force binary mode")
      val preferQueryMode = getPreferQueryMode(con)
      assume(preferQueryMode != PreferQueryMode.SIMPLE)

      val ps = con.prepareStatement("SELECT /*testAlternatingBindType*/ ?")
      var rs: ResultSet = null
      val log = Logger.getLogger("org.postgresql.core.v3.SimpleQuery")
      val prevLevel = log.getLevel()
      if prevLevel == null || prevLevel.intValue() > Level.FINER.intValue() then
        log.setLevel(Level.FINER)
      val numOfReParses = new AtomicInteger()
      val handler = new Handler:
        override def publish(record: LogRecord): Unit =
          if record.getMessage().contains("un-prepare it and parse") then
            numOfReParses.incrementAndGet()
        override def flush(): Unit = ()
        override def close(): Unit = ()
      log.addHandler(handler)
      try
        ps.setString(1, "42")
        rs = ps.executeQuery()
        rs.next()
        assertEquals(rs.getObject(1), "42", """setString(1, "42") -> "42" expected""")
        rs.close()

        // The bind type is flipped from VARCHAR to INTEGER, and it causes the driver to prepare statement again
        ps.setNull(1, Types.INTEGER)
        rs = ps.executeQuery()
        rs.next()
        assertEqualsO(rs.getObject(1), null, "setNull(1, Types.INTEGER) -> null expected")
        assertEquals(numOfReParses.get(), 1, "A re-parse was expected, so the number of parses should be 1")
        rs.close()

        // The bind type is flipped from INTEGER to VARCHAR, and it causes the driver to prepare statement again
        ps.setString(1, "42")
        rs = ps.executeQuery()
        rs.next()
        assertEquals(rs.getObject(1), "42", """setString(1, "42") -> "42" expected""")
        assertEquals(numOfReParses.get(), 2, "One more re-parse is expected, so the number of parses should be 2")
        rs.close()

        // Types.OTHER null is sent as UNSPECIFIED, and pgjdbc does not re-parse on UNSPECIFIED nulls
        ps.setNull(1, Types.OTHER)
        rs = ps.executeQuery()
        rs.next()
        assertEqualsO(rs.getObject(1), null, "setNull(1, Types.OTHER) -> null expected")
        assertEquals(numOfReParses.get(), 2, "setNull(, Types.OTHER) should not cause re-parse")

        // Types.INTEGER null is sent as int4 null, and it leads to re-parse
        ps.setNull(1, Types.INTEGER)
        rs = ps.executeQuery()
        rs.next()
        assertEqualsO(rs.getObject(1), null, "setNull(1, Types.INTEGER) -> null expected")
        assertEquals(numOfReParses.get(), 3, "setNull(, Types.INTEGER) causes re-parse")
        rs.close()
      finally
        TestUtil.closeQuietly(ps)
        log.removeHandler(handler)
        log.setLevel(prevLevel)
    }

    // --- testNoParametersNPE ---
    fix.test(s"testNoParametersNPE$suffix") { con =>
      try
        val ps = con.prepareStatement("select 1")
        ps.setString(1, "null")
        fail("Should throw a SQLException")
      catch
        case _: NullPointerException => fail("Should throw a SQLException")
        case _: SQLException => // expected, ignore
    }

  end for // BinaryMode loop

  private def assertEqualsO(actual: Any, expected: Any, clue: String = "")(using munit.Location): Unit =
    TestUtil.assertObjectEquals(actual, expected, clue)

end PreparedStatementTests
