/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.math.BigDecimal
import java.sql.*
import java.time.LocalDate
import org.postgresql.core.ServerVersion
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's jdbc3/Jdbc3CallableStatementTest.java.
 */
class Jdbc3CallableStatementTests extends munit.FunSuite:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  override def beforeAll(): Unit =
    val con = TestUtil.openDB()
    try TestUtil.assumeCallableStatementsSupported(con)
    finally con.close()

  private val createBitTab =
    "create temp table bit_tab ( max_val boolean, min_val boolean, null_val boolean )"
  private val insertBitTab = "insert into bit_tab values (true,false,null)"

  private val createDecimalTab =
    "create temp table decimal_tab ( max_val float, min_val float, null_val float )"
  private val insertDecimalTab = "insert into decimal_tab values (1.0E125,1.0E-130,null)"
  private val createFloatProc = "create or replace function "
    + "float_proc( OUT IMAX float, OUT IMIN float, OUT INUL float)  as "
    + "'begin "
    + "select max_val into imax from decimal_tab;"
    + "select min_val into imin from decimal_tab;"
    + "select null_val into inul from decimal_tab;"
    + " end;' "
    + "language plpgsql;"

  private val createUpdateFloat = "create or replace function "
    + "updatefloat_proc ( IN maxparm float, IN minparm float ) returns int as "
    + "'begin "
    + "update decimal_tab set max_val=maxparm;"
    + "update decimal_tab set min_val=minparm;"
    + "return 0;"
    + " end;' "
    + "language plpgsql;"

  private val createRealTab =
    "create temp table real_tab ( max_val float(25), min_val float(25), null_val float(25) )"
  private val insertRealTab = "insert into real_tab values (1.0E37,1.0E-37, null)"

  private val dropFloatProc = "drop function float_proc()"
  private val createUpdateReal = "create or replace function "
    + "update_real_proc ( IN maxparm float(25), IN minparm float(25) ) returns int as "
    + "'begin "
    + "update real_tab set max_val=maxparm;"
    + "update real_tab set min_val=minparm;"
    + "return 0;"
    + " end;' "
    + "language plpgsql;"
  private val dropUpdateReal = "drop function update_real_proc(float, float)"
  private val doubleValues = scala.Array(1.0E125, 1.0E-130)
  private val realValues = scala.Array(1.0E37f, 1.0E-37f)
  private val intValues = scala.Array(2147483647, -2147483648)

  val connFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val con = TestUtil.openDB()
      val stmt = con.createStatement()
      stmt.execute(
        "create temp table numeric_tab (MAX_VAL NUMERIC(30,15), MIN_VAL NUMERIC(30,15), NULL_VAL NUMERIC(30,15) NULL)")
      stmt.execute("insert into numeric_tab values ( 999999999999999,0.000000000000001, null)")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION mysum(a int, b int) returns int AS 'BEGIN return a + b; END;' LANGUAGE plpgsql")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION myiofunc(a INOUT int, b OUT int) AS 'BEGIN b := a; a := 1; END;' LANGUAGE plpgsql")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION myif(a INOUT int, b IN int) AS 'BEGIN a := b; END;' LANGUAGE plpgsql")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION mynoparams() returns int AS 'BEGIN return 733; END;' LANGUAGE plpgsql")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION mynoparamsproc() returns void AS 'BEGIN NULL; END;' LANGUAGE plpgsql")

      stmt.execute("create or replace function "
        + "Numeric_Proc( OUT IMAX NUMERIC(30,15), OUT IMIN NUMERIC(30,15), OUT INUL NUMERIC(30,15))  as "
        + "'begin "
        + "select max_val into imax from numeric_tab;"
        + "select min_val into imin from numeric_tab;"
        + "select null_val into inul from numeric_tab;"
        + " end;' "
        + "language plpgsql;")

      stmt.execute("CREATE OR REPLACE FUNCTION test_somein_someout("
        + "pa IN int4,"
        + "pb OUT varchar,"
        + "pc OUT int8)"
        + " AS "
        + "'begin "
        + "pb := ''out'';"
        + "pc := pa + 1;"
        + "end;'"
        + "LANGUAGE plpgsql VOLATILE;")

      stmt.execute("CREATE OR REPLACE FUNCTION test_allinout("
        + "pa INOUT int4,"
        + "pb INOUT varchar,"
        + "pc INOUT int8)"
        + " AS "
        + "'begin "
        + "pa := pa + 1;"
        + "pb := ''foo out'';"
        + "pc := pa + 1;"
        + "end;'"
        + "LANGUAGE plpgsql VOLATILE;")

      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getBooleanWithoutArg() "
          + "RETURNS boolean AS '  "
          + "begin return true; end; ' LANGUAGE plpgsql;")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getBit1WithoutArg() "
          + "RETURNS bit(1) AS '  "
          + "begin return B''1''; end; ' LANGUAGE plpgsql;")
      stmt.execute(
        "CREATE OR REPLACE FUNCTION testspg__getBit2WithoutArg() "
          + "RETURNS bit(2) AS '  "
          + "begin return B''10''; end; ' LANGUAGE plpgsql;")

      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
        stmt.execute(
          "CREATE OR REPLACE PROCEDURE inonlyprocedure(a IN int) AS 'BEGIN NULL; END;' LANGUAGE plpgsql")
        stmt.execute(
          "CREATE OR REPLACE PROCEDURE inoutprocedure(a INOUT int) AS 'BEGIN a := a + a; END;' LANGUAGE plpgsql")

      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v14) then
        stmt.execute("create or replace PROCEDURE testspg_refcursor(bar date, out cur1 refcursor) "
          + " as $$ declare begin "
          + "OPEN cur1 FOR "
          + "SELECT now() as now; end $$ language plpgsql")

      stmt.close()
      con
    ,
    teardown = con =>
      val stmt = con.createStatement()
      stmt.execute("drop function Numeric_Proc(out decimal, out decimal, out decimal)")
      stmt.execute("drop function test_somein_someout(int4)")
      stmt.execute("drop function test_allinout( inout int4, inout varchar, inout int8)")
      stmt.execute("drop function mysum(a int, b int)")
      stmt.execute("drop function myiofunc(a INOUT int, b OUT int) ")
      stmt.execute("drop function myif(a INOUT int, b IN int)")
      stmt.execute("drop function mynoparams()")
      stmt.execute("drop function mynoparamsproc()")
      stmt.execute("drop function testspg__getBooleanWithoutArg ();")
      stmt.execute("drop function testspg__getBit1WithoutArg ();")
      stmt.execute("drop function testspg__getBit2WithoutArg ();")
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
        stmt.execute("drop procedure inonlyprocedure(a IN int)")
        stmt.execute("drop procedure inoutprocedure(a INOUT int)")
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v14) then
        stmt.execute("DROP PROCEDURE testspg_refcursor(date);")
      stmt.close()
      con.close()
  )

  // --- testSomeInOut ---
  connFixture.test("someInOut") { con =>
    val call = con.prepareCall("{ call test_somein_someout(?,?,?) }")
    call.registerOutParameter(2, Types.VARCHAR)
    call.registerOutParameter(3, Types.BIGINT)
    call.setInt(1, 20)
    call.execute()
  }

  // --- testNotEnoughParameters ---
  connFixture.test("notEnoughParameters") { con =>
    val cs = con.prepareCall("{call myiofunc(?,?)}")
    cs.setInt(1, 2)
    cs.registerOutParameter(2, Types.INTEGER)
    try
      cs.execute()
      fail("Should throw an exception ")
    catch
      case ex: SQLException =>
        assert(ex.getSQLState().equalsIgnoreCase(PSQLState.SYNTAX_ERROR.getState()))
  }

  // --- testTooManyParameters ---
  connFixture.test("tooManyParameters") { con =>
    val cs = con.prepareCall("{call myif(?,?)}")
    try
      cs.setInt(1, 1)
      cs.setInt(2, 2)
      cs.registerOutParameter(1, Types.INTEGER)
      cs.registerOutParameter(2, Types.INTEGER)
      cs.execute()
      fail("should throw an exception")
    catch
      case ex: SQLException =>
        assert(ex.getSQLState().equalsIgnoreCase(PSQLState.SYNTAX_ERROR.getState()))
  }

  // --- testAllInOut ---
  connFixture.test("allInOut") { con =>
    val call = con.prepareCall("{ call test_allinout(?,?,?) }")
    call.registerOutParameter(1, Types.INTEGER)
    call.registerOutParameter(2, Types.VARCHAR)
    call.registerOutParameter(3, Types.BIGINT)
    call.setInt(1, 20)
    call.setString(2, "hi")
    call.setInt(3, 123)
    call.execute()
    call.getInt(1)
    call.getString(2)
    call.getLong(3)
  }

  // --- testNumeric ---
  connFixture.test("numeric") { con =>
    val call = con.prepareCall("{ call Numeric_Proc(?,?,?) }")
    call.registerOutParameter(1, Types.NUMERIC, 15)
    call.registerOutParameter(2, Types.NUMERIC, 15)
    call.registerOutParameter(3, Types.NUMERIC, 15)
    call.executeUpdate()
    var ret = call.getBigDecimal(1)
    assert(
      ret.equals(new BigDecimal("999999999999999.000000000000000")),
      s"correct return from getNumeric () should be 999999999999999.000000000000000 but returned ${ret.toString}"
    )
    ret = call.getBigDecimal(2)
    assert(ret.equals(new BigDecimal("0.000000000000001")), "correct return from getNumeric ()")
    try ret = call.getBigDecimal(3)
    catch
      case _: NullPointerException =>
        assert(call.wasNull(), "This should be null")
  }

  // --- testGetObjectDecimal ---
  connFixture.test("getObjectDecimal") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute(
        "create temp table decimal_tab ( max_val numeric(30,15), min_val numeric(30,15), nul_val numeric(30,15) )")
      stmt.execute(
        "insert into decimal_tab values (999999999999999.000000000000000,0.000000000000001,null)")
      stmt.execute("create or replace function "
        + "decimal_proc( OUT pmax numeric, OUT pmin numeric, OUT nval numeric)  as "
        + "'begin "
        + "select max_val into pmax from decimal_tab;"
        + "select min_val into pmin from decimal_tab;"
        + "select nul_val into nval from decimal_tab;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call decimal_proc(?,?,?) }")
      cstmt.registerOutParameter(1, Types.DECIMAL)
      cstmt.registerOutParameter(2, Types.DECIMAL)
      cstmt.registerOutParameter(3, Types.DECIMAL)
      cstmt.executeUpdate()
      var v = cstmt.getObject(1).asInstanceOf[BigDecimal]
      assertEquals(v.compareTo(new BigDecimal("999999999999999.000000000000000")), 0)
      v = cstmt.getObject(2).asInstanceOf[BigDecimal]
      assertEquals(v.compareTo(new BigDecimal("0.000000000000001")), 0)
      v = cstmt.getObject(3).asInstanceOf[BigDecimal]
      assertEquals(v, null)
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function decimal_proc()")
      catch case _: Exception => ()
  }

  // --- testVarcharBool ---
  connFixture.test("varcharBool") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute("create temp table vartab( max_val text, min_val text)")
      stmt.execute("insert into vartab values ('a','b')")
      stmt.execute("create or replace function "
        + "updatevarchar( in imax text, in imin text)  returns int as "
        + "'begin "
        + "update vartab set max_val = imax;"
        + "update vartab set min_val = imin;"
        + "return 0;"
        + " end;' "
        + "language plpgsql;")
      stmt.close()
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call updatevarchar(?,?) }")
      cstmt.setObject(1, java.lang.Boolean.TRUE, Types.VARCHAR)
      cstmt.setObject(2, java.lang.Boolean.FALSE, Types.VARCHAR)
      cstmt.executeUpdate()
      cstmt.close()
      val rs = con.createStatement().executeQuery("select * from vartab")
      assert(rs.next())
      assert(rs.getString(1).equals(java.lang.Boolean.TRUE.toString()))
      assert(rs.getString(2).equals(java.lang.Boolean.FALSE.toString()))
      rs.close()
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function updatevarchar(text,text)")
      catch case _: Exception => ()
  }

  // --- testInOut ---
  connFixture.test("inOut") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute(createBitTab)
      stmt.execute(insertBitTab)
      stmt.execute("create or replace function "
        + "insert_bit( inout IMAX boolean, inout IMIN boolean, inout INUL boolean)  as "
        + "'begin "
        + "insert into bit_tab values( imax, imin, inul);"
        + "select max_val into imax from bit_tab;"
        + "select min_val into imin from bit_tab;"
        + "select null_val into inul from bit_tab;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call insert_bit(?,?,?) }")
      cstmt.setObject(1, "true", Types.BIT)
      cstmt.setObject(2, "false", Types.BIT)
      cstmt.setNull(3, Types.BIT)
      cstmt.registerOutParameter(1, Types.BIT)
      cstmt.registerOutParameter(2, Types.BIT)
      cstmt.registerOutParameter(3, Types.BIT)
      cstmt.executeUpdate()
      assert(cstmt.getBoolean(1))
      assert(!cstmt.getBoolean(2))
      cstmt.getBoolean(3)
      assert(cstmt.wasNull())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function insert_bit(boolean, boolean, boolean)")
      catch case _: Exception => ()
  }

  // --- testSetObjectBit ---
  connFixture.test("setObjectBit") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute(createBitTab)
      stmt.execute(insertBitTab)
      stmt.execute("create or replace function "
        + "update_bit( in IMAX boolean, in IMIN boolean, in INUL boolean) returns int as "
        + "'begin "
        + "update bit_tab set  max_val = imax;"
        + "update bit_tab set  min_val = imin;"
        + "update bit_tab set  min_val = inul;"
        + " return 0;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call update_bit(?,?,?) }")
      cstmt.setObject(1, "true", Types.BIT)
      cstmt.setObject(2, "false", Types.BIT)
      cstmt.setNull(3, Types.BIT)
      cstmt.executeUpdate()
      cstmt.close()
      val rs = con.createStatement().executeQuery("select * from bit_tab")
      assert(rs.next())
      assert(rs.getBoolean(1))
      assert(!rs.getBoolean(2))
      rs.getBoolean(3)
      assert(rs.wasNull())
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function update_bit(boolean, boolean, boolean)")
      catch case _: Exception => ()
  }

  // --- testGetBit1WithoutArg ---
  connFixture.test("getBit1WithoutArg") { con =>
    val preferQueryMode = con.unwrap(classOf[org.postgresql.PGConnection]).getPreferQueryMode()
    assume(
      preferQueryMode != org.postgresql.jdbc.PreferQueryMode.SIMPLE,
      "not supported in simple query mode"
    )
    val call = con.prepareCall("{ ? = call testspg__getBit1WithoutArg () }")
    try
      call.registerOutParameter(1, Types.BOOLEAN)
      call.execute()
      assert(call.getBoolean(1))
    finally call.close()
  }

  // --- testGetBit2WithoutArg ---
  connFixture.test("getBit2WithoutArg") { con =>
    val preferQueryMode = con.unwrap(classOf[org.postgresql.PGConnection]).getPreferQueryMode()
    assume(
      preferQueryMode != org.postgresql.jdbc.PreferQueryMode.SIMPLE,
      "not supported in simple query mode"
    )
    val call = con.prepareCall("{ ? = call testspg__getBit2WithoutArg () }")
    try
      call.registerOutParameter(1, Types.BOOLEAN)
      try
        call.execute()
        call.getBoolean(1)
        fail("#getBoolean(int) on bit(2) should throw")
      catch
        case e: SQLException =>
          assertEquals(e.getSQLState(), PSQLState.CANNOT_COERCE.getState())
    finally call.close()
  }

  // --- testGetObjectLongVarchar ---
  connFixture.test("getObjectLongVarchar") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute("create temp table longvarchar_tab ( t text, null_val text )")
      stmt.execute("insert into longvarchar_tab values ('testdata',null)")
      stmt.execute("create or replace function "
        + "longvarchar_proc( OUT pcn text, OUT nval text)  as "
        + "'begin "
        + "select t into pcn from longvarchar_tab;"
        + "select null_val into nval from longvarchar_tab;"
        + " end;' "
        + "language plpgsql;")

      stmt.execute("create or replace function "
        + "lvarchar_in_name( IN pcn text) returns int as "
        + "'begin "
        + "update longvarchar_tab set t=pcn;"
        + "return 0;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      var cstmt = con.prepareCall("{ call longvarchar_proc(?,?) }")
      cstmt.registerOutParameter(1, Types.LONGVARCHAR)
      cstmt.registerOutParameter(2, Types.LONGVARCHAR)
      cstmt.executeUpdate()
      var v = cstmt.getObject(1).asInstanceOf[String]
      assertEquals(v, "testdata")
      v = cstmt.getObject(2).asInstanceOf[String]
      assertEquals(v, null)
      cstmt.close()
      cstmt = con.prepareCall("{ call lvarchar_in_name(?) }")
      val maxFloat = "3.4E38"
      cstmt.setObject(1, java.lang.Float.valueOf(maxFloat), Types.LONGVARCHAR)
      cstmt.executeUpdate()
      cstmt.close()
      val stmt = con.createStatement()
      val rs = stmt.executeQuery("select * from longvarchar_tab")
      assert(rs.next())
      val rval = rs.getObject(1).asInstanceOf[String]
      assertEquals(rval.trim(), maxFloat.trim())
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function longvarchar_proc()")
        dstmt.execute("drop function lvarchar_in_name(text)")
      catch case _: Exception => ()
  }

  // --- testGetBytes01 ---
  connFixture.test("getBytes01") { con =>
    val testdata = "TestData".getBytes()
    try
      val stmt = con.createStatement()
      stmt.execute("create temp table varbinary_tab ( vbinary bytea, null_val bytea )")
      stmt.execute("create or replace function "
        + "varbinary_proc( OUT pcn bytea, OUT nval bytea)  as "
        + "'begin "
        + "select vbinary into pcn from varbinary_tab;"
        + "select null_val into nval from varbinary_tab;"
        + " end;' "
        + "language plpgsql;")
      stmt.close()
      val pstmt = con.prepareStatement("insert into varbinary_tab values (?,?)")
      pstmt.setBytes(1, testdata)
      pstmt.setBytes(2, null)
      pstmt.executeUpdate()
      pstmt.close()
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call varbinary_proc(?,?) }")
      cstmt.registerOutParameter(1, Types.VARBINARY)
      cstmt.registerOutParameter(2, Types.VARBINARY)
      cstmt.executeUpdate()
      var retval = cstmt.getBytes(1)
      for i <- 0 until testdata.length do
        assertEquals(retval(i), testdata(i))
      retval = cstmt.getBytes(2)
      assertEquals(retval, null)
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function varbinary_proc()")
      catch case _: Exception => ()
  }

  // --- testGetBytes02 ---
  connFixture.test("getBytes02") { con =>
    val testdata = "TestData".getBytes()
    try
      val stmt = con.createStatement()
      stmt.execute("create temp table longvarbinary_tab ( vbinary bytea, null_val bytea )")
      stmt.execute("create or replace function "
        + "longvarbinary_proc( OUT pcn bytea, OUT nval bytea)  as "
        + "'begin "
        + "select vbinary into pcn from longvarbinary_tab;"
        + "select null_val into nval from longvarbinary_tab;"
        + " end;' "
        + "language plpgsql;")
      stmt.close()
      val pstmt = con.prepareStatement("insert into longvarbinary_tab values (?,?)")
      pstmt.setBytes(1, testdata)
      pstmt.setBytes(2, null)
      pstmt.executeUpdate()
      pstmt.close()
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call longvarbinary_proc(?,?) }")
      cstmt.registerOutParameter(1, Types.LONGVARBINARY)
      cstmt.registerOutParameter(2, Types.LONGVARBINARY)
      cstmt.executeUpdate()
      var retval = cstmt.getBytes(1)
      for i <- 0 until testdata.length do
        assertEquals(retval(i), testdata(i))
      retval = cstmt.getBytes(2)
      assertEquals(retval, null)
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function longvarbinary_proc()")
      catch case _: Exception => ()
  }

  // --- testGetObjectFloat ---
  connFixture.test("getObjectFloat") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute(createDecimalTab)
      stmt.execute(insertDecimalTab)
      stmt.execute(createFloatProc)
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call float_proc(?,?,?) }")
      cstmt.registerOutParameter(1, Types.FLOAT)
      cstmt.registerOutParameter(2, Types.FLOAT)
      cstmt.registerOutParameter(3, Types.FLOAT)
      cstmt.executeUpdate()
      var v = cstmt.getObject(1).asInstanceOf[Double]
      assert(v == doubleValues(0))
      v = cstmt.getObject(2).asInstanceOf[Double]
      assert(v == doubleValues(1))
      cstmt.getObject(3)
      assert(cstmt.wasNull())
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute(dropFloatProc)
      catch case _: Exception => ()
  }

  // --- testGetDouble01 ---
  connFixture.test("getDouble01") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute("create temp table d_tab ( max_val float, min_val float, null_val float )")
      stmt.execute("insert into d_tab values (1.0E125,1.0E-130,null)")
      stmt.execute("create or replace function "
        + "double_proc( OUT IMAX float, OUT IMIN float, OUT INUL float)  as "
        + "'begin "
        + "select max_val into imax from d_tab;"
        + "select min_val into imin from d_tab;"
        + "select null_val into inul from d_tab;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call double_proc(?,?,?) }")
      cstmt.registerOutParameter(1, Types.DOUBLE)
      cstmt.registerOutParameter(2, Types.DOUBLE)
      cstmt.registerOutParameter(3, Types.DOUBLE)
      cstmt.executeUpdate()
      assert(cstmt.getDouble(1) == 1.0E125)
      assert(cstmt.getDouble(2) == 1.0E-130)
      cstmt.getDouble(3)
      assert(cstmt.wasNull())
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function double_proc()")
      catch case _: Exception => ()
  }

  // --- testGetDoubleAsReal ---
  connFixture.test("getDoubleAsReal") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute("create temp table d_tab ( max_val float, min_val float, null_val float )")
      stmt.execute("insert into d_tab values (3.4E38,1.4E-45,null)")
      stmt.execute("create or replace function "
        + "double_proc( OUT IMAX float, OUT IMIN float, OUT INUL float)  as "
        + "'begin "
        + "select max_val into imax from d_tab;"
        + "select min_val into imin from d_tab;"
        + "select null_val into inul from d_tab;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call double_proc(?,?,?) }")
      cstmt.registerOutParameter(1, Types.REAL)
      cstmt.registerOutParameter(2, Types.REAL)
      cstmt.registerOutParameter(3, Types.REAL)
      cstmt.executeUpdate()
      assert(cstmt.getFloat(1) == 3.4E38f)
      assert(cstmt.getFloat(2) == 1.4E-45f)
      cstmt.getFloat(3)
      assert(cstmt.wasNull())
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function double_proc()")
      catch case _: Exception => ()
  }

  // --- testGetShort01 ---
  connFixture.test("getShort01") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute("create temp table short_tab ( max_val int2, min_val int2, null_val int2 )")
      stmt.execute("insert into short_tab values (32767,-32768,null)")
      stmt.execute("create or replace function "
        + "short_proc( OUT IMAX int2, OUT IMIN int2, OUT INUL int2)  as "
        + "'begin "
        + "select max_val into imax from short_tab;"
        + "select min_val into imin from short_tab;"
        + "select null_val into inul from short_tab;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call short_proc(?,?,?) }")
      cstmt.registerOutParameter(1, Types.SMALLINT)
      cstmt.registerOutParameter(2, Types.SMALLINT)
      cstmt.registerOutParameter(3, Types.SMALLINT)
      cstmt.executeUpdate()
      assertEquals(cstmt.getShort(1), 32767.toShort)
      assertEquals(cstmt.getShort(2), (-32768).toShort)
      cstmt.getShort(3)
      assert(cstmt.wasNull())
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function short_proc()")
      catch case _: Exception => ()
  }

  // --- testGetInt01 ---
  connFixture.test("getInt01") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute("create temp table i_tab ( max_val int, min_val int, null_val int )")
      stmt.execute("insert into i_tab values (2147483647,-2147483648,null)")
      stmt.execute("create or replace function "
        + "int_proc( OUT IMAX int, OUT IMIN int, OUT INUL int)  as "
        + "'begin "
        + "select max_val into imax from i_tab;"
        + "select min_val into imin from i_tab;"
        + "select null_val into inul from i_tab;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call int_proc(?,?,?) }")
      cstmt.registerOutParameter(1, Types.INTEGER)
      cstmt.registerOutParameter(2, Types.INTEGER)
      cstmt.registerOutParameter(3, Types.INTEGER)
      cstmt.executeUpdate()
      assertEquals(cstmt.getInt(1), 2147483647)
      assertEquals(cstmt.getInt(2), -2147483648)
      cstmt.getInt(3)
      assert(cstmt.wasNull())
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function int_proc()")
      catch case _: Exception => ()
  }

  // --- testGetLong01 ---
  connFixture.test("getLong01") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute("create temp table l_tab ( max_val int8, min_val int8, null_val int8 )")
      stmt.execute("insert into l_tab values (9223372036854775807,-9223372036854775808,null)")
      stmt.execute("create or replace function "
        + "bigint_proc( OUT IMAX int8, OUT IMIN int8, OUT INUL int8)  as "
        + "'begin "
        + "select max_val into imax from l_tab;"
        + "select min_val into imin from l_tab;"
        + "select null_val into inul from l_tab;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call bigint_proc(?,?,?) }")
      cstmt.registerOutParameter(1, Types.BIGINT)
      cstmt.registerOutParameter(2, Types.BIGINT)
      cstmt.registerOutParameter(3, Types.BIGINT)
      cstmt.executeUpdate()
      assertEquals(cstmt.getLong(1), 9223372036854775807L)
      assertEquals(cstmt.getLong(2), -9223372036854775808L)
      cstmt.getLong(3)
      assert(cstmt.wasNull())
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function bigint_proc()")
      catch case _: Exception => ()
  }

  // --- testGetBoolean01 ---
  connFixture.test("getBoolean01") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute(createBitTab)
      stmt.execute(insertBitTab)
      stmt.execute("create or replace function "
        + "bit_proc( OUT IMAX boolean, OUT IMIN boolean, OUT INUL boolean)  as "
        + "'begin "
        + "select max_val into imax from bit_tab;"
        + "select min_val into imin from bit_tab;"
        + "select null_val into inul from bit_tab;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call bit_proc(?,?,?) }")
      cstmt.registerOutParameter(1, Types.BIT)
      cstmt.registerOutParameter(2, Types.BIT)
      cstmt.registerOutParameter(3, Types.BIT)
      cstmt.executeUpdate()
      assert(cstmt.getBoolean(1))
      assert(!cstmt.getBoolean(2))
      cstmt.getBoolean(3)
      assert(cstmt.wasNull())
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function bit_proc()")
      catch case _: Exception => ()
  }

  // --- testGetBooleanWithoutArg ---
  connFixture.test("getBooleanWithoutArg") { con =>
    val preferQueryMode = con.unwrap(classOf[org.postgresql.PGConnection]).getPreferQueryMode()
    assume(
      preferQueryMode != org.postgresql.jdbc.PreferQueryMode.SIMPLE,
      "not supported in simple query mode"
    )
    val call = con.prepareCall("{ ? = call testspg__getBooleanWithoutArg () }")
    try
      call.registerOutParameter(1, Types.BOOLEAN)
      call.execute()
      assert(call.getBoolean(1))
    finally call.close()
  }

  // --- testGetByte01 ---
  connFixture.test("getByte01") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute("create temp table byte_tab ( max_val int2, min_val int2, null_val int2 )")
      stmt.execute("insert into byte_tab values (127,-128,null)")
      stmt.execute("create or replace function "
        + "byte_proc( OUT IMAX int2, OUT IMIN int2, OUT INUL int2)  as "
        + "'begin "
        + "select max_val into imax from byte_tab;"
        + "select min_val into imin from byte_tab;"
        + "select null_val into inul from byte_tab;"
        + " end;' "
        + "language plpgsql;")
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call byte_proc(?,?,?) }")
      cstmt.registerOutParameter(1, Types.TINYINT)
      cstmt.registerOutParameter(2, Types.TINYINT)
      cstmt.registerOutParameter(3, Types.TINYINT)
      cstmt.executeUpdate()
      assertEquals(cstmt.getByte(1), 127.toByte)
      assertEquals(cstmt.getByte(2), (-128).toByte)
      cstmt.getByte(3)
      assert(cstmt.wasNull())
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function byte_proc()")
      catch case _: Exception => ()
  }

  // --- testMultipleOutExecutions ---
  connFixture.test("multipleOutExecutions") { con =>
    val cs = con.prepareCall("{call myiofunc(?, ?)}")
    for i <- 0 until 10 do
      cs.registerOutParameter(1, Types.INTEGER)
      cs.registerOutParameter(2, Types.INTEGER)
      cs.setInt(1, i)
      cs.execute()
      assertEquals(cs.getInt(1), 1)
      assertEquals(cs.getInt(2), i)
      cs.clearParameters()
  }

  // --- testSum ---
  connFixture.test("sum") { con =>
    val cs = con.prepareCall("{?= call mysum(?, ?)}")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.setInt(2, 2)
    cs.setInt(3, 3)
    cs.execute()
    assertEquals(cs.getInt(1), 5, "2+3 should be 5 when executed via {?= call mysum(?, ?)}")
  }

  // --- testFunctionNoParametersWithParentheses ---
  connFixture.test("functionNoParametersWithParentheses") { con =>
    val cs = con.prepareCall("{?= call mynoparams()}")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.execute()
    assertEquals(cs.getInt(1), 733, "{?= call mynoparam()} should return 733, but did not.")
    TestUtil.closeQuietly(cs)
  }

  // --- testFunctionNoParametersWithoutParentheses ---
  connFixture.test("functionNoParametersWithoutParentheses") { con =>
    val cs = con.prepareCall("{?= call mynoparams}")
    cs.registerOutParameter(1, Types.INTEGER)
    cs.execute()
    assertEquals(cs.getInt(1), 733, "{?= call mynoparam()} should return 733, but did not.")
    TestUtil.closeQuietly(cs)
  }

  // --- testProcedureNoParametersWithParentheses ---
  connFixture.test("procedureNoParametersWithParentheses") { con =>
    val cs = con.prepareCall("{ call mynoparamsproc()}")
    cs.execute()
    TestUtil.closeQuietly(cs)
  }

  // --- testProcedureNoParametersWithoutParentheses ---
  connFixture.test("procedureNoParametersWithoutParentheses") { con =>
    val cs = con.prepareCall("{ call mynoparamsproc}")
    cs.execute()
    TestUtil.closeQuietly(cs)
  }

  // --- testProcedureInOnlyNativeCall ---
  connFixture.test("procedureInOnlyNativeCall") { con =>
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11))
    val cs = con.prepareCall("call inonlyprocedure(?)")
    cs.setInt(1, 5)
    cs.execute()
    TestUtil.closeQuietly(cs)
  }

  // --- testProcedureInOutNativeCall ---
  connFixture.test("procedureInOutNativeCall") { con =>
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11))
    val cs = con.prepareCall("call inoutprocedure(?)")
    cs.setInt(1, 5)
    cs.registerOutParameter(1, Types.INTEGER)
    cs.execute()
    assertEquals(
      cs.getInt(1), 10,
      "call inoutprocedure(?) should return 10 (when input param = 5) via the INOUT parameter, but did not."
    )
    TestUtil.closeQuietly(cs)
  }

  // --- testCall5Times ---
  connFixture.test("call5Times") { con =>
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v14))
    // call this enough times to change to binary mode
    for i <- 0 until 6 do
      con.setAutoCommit(false)
      val proc = con.prepareCall("call testspg_refcursor( ? , ? )")
      try
        proc.setDate(1, java.sql.Date.valueOf(LocalDate.now()))
        proc.registerOutParameter(2, Types.REF_CURSOR)
        proc.execute()
        val results = proc.getObject(2).asInstanceOf[ResultSet]
        try
          while results.next() do
            results.getTimestamp("now").toLocalDateTime()
        finally results.close()
      finally proc.close()
      con.commit()
  }

  // --- testUpdateReal ---
  connFixture.test("updateReal") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute(createRealTab)
      stmt.execute(createUpdateReal)
      stmt.execute(insertRealTab)
      stmt.close()
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call update_real_proc(?,?) }")
      var v = new BigDecimal(intValues(0))
      cstmt.setObject(1, v, Types.REAL)
      v = new BigDecimal(intValues(1))
      cstmt.setObject(2, v, Types.REAL)
      cstmt.executeUpdate()
      cstmt.close()
      val rs = con.createStatement().executeQuery("select * from real_tab")
      assert(rs.next())
      var oVal: Float = intValues(0).toFloat
      var rVal: Float = java.lang.Float.valueOf(rs.getObject(1).toString)
      assert(oVal == rVal)
      oVal = intValues(1).toFloat
      rVal = java.lang.Float.valueOf(rs.getObject(2).toString)
      assert(oVal == rVal)
      rs.close()
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute(dropUpdateReal)
        dstmt.close()
      catch case _: Exception => ()
  }

  // --- testUpdateDecimal ---
  connFixture.test("updateDecimal") { con =>
    try
      val stmt = con.createStatement()
      stmt.execute(createDecimalTab)
      stmt.execute(createUpdateFloat)
      stmt.close()
      val pstmt = con.prepareStatement("insert into decimal_tab values (?,?)")
      // note these are reversed on purpose
      pstmt.setDouble(1, doubleValues(1))
      pstmt.setDouble(2, doubleValues(0))
      pstmt.executeUpdate()
      pstmt.close()
    catch
      case ex: Exception =>
        fail(ex.getMessage())
        throw ex

    try
      val cstmt = con.prepareCall("{ call updatefloat_proc(?,?) }")
      cstmt.setDouble(1, doubleValues(0))
      cstmt.setDouble(2, doubleValues(1))
      cstmt.executeUpdate()
      cstmt.close()
      val rs = con.createStatement().executeQuery("select * from decimal_tab")
      assert(rs.next())
      assert(rs.getDouble(1) == doubleValues(0))
      assert(rs.getDouble(2) == doubleValues(1))
      rs.close()
    catch
      case ex: Exception =>
        fail(ex.getMessage())
    finally
      try
        val dstmt = con.createStatement()
        dstmt.execute("drop function updatefloat_proc(float, float)")
      catch case _: Exception => ()
  }
