/*
 * Copyright (c) 2001, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{ByteArrayInputStream, StringReader}
import java.sql.*
import java.util.TimeZone

import org.postgresql.PGConnection

/**
 * Ported from pgjdbc's jdbc2/UpdateableResultTest.java.
 */
class UpdateableResultTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  val updConn: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      // Drop all tables first to handle leftover state
      TestUtil.dropTable(c, "multicol")
      TestUtil.dropTable(c, "updateable")
      TestUtil.dropTable(c, "hasdate")
      TestUtil.dropTable(c, "unique_null_constraint")
      TestUtil.dropTable(c, "uniquekeys")
      TestUtil.dropTable(c, "partialunique")
      TestUtil.dropTable(c, "second")
      TestUtil.dropTable(c, "primaryunique")
      TestUtil.dropTable(c, "serialtable")
      TestUtil.dropTable(c, "compositepktable")
      TestUtil.dropTable(c, "stream")
      TestUtil.dropTable(c, "nopkmulticol")
      TestUtil.dropTable(c, "booltable")
      TestUtil.createTable(c, "updateable",
        "id int primary key, name text, notselected text, ts timestamp with time zone, intarr int[]")
      TestUtil.createTable(c, "hasdate", "id int primary key, dt date unique, name text")
      TestUtil.createTable(c, "unique_null_constraint", "u1 int unique, name1 text")
      TestUtil.createTable(c, "uniquekeys", "id int unique not null, id2 int unique, dt date")
      TestUtil.createTable(c, "partialunique", "subject text, target text, success boolean")
      TestUtil.execute(c, "CREATE UNIQUE INDEX tests_success_constraint ON partialunique (subject, target) WHERE success")
      TestUtil.createTable(c, "second", "id1 int primary key, name1 text")
      TestUtil.createTable(c, "primaryunique", "id int primary key, name text unique not null, dt date")
      TestUtil.createTable(c, "serialtable", "gen_id serial primary key, name text")
      TestUtil.createTable(c, "compositepktable", "gen_id serial, name text, dec_id serial")
      TestUtil.execute(c, "alter sequence compositepktable_dec_id_seq increment by 10; alter sequence compositepktable_dec_id_seq restart with 10")
      TestUtil.execute(c, "alter table compositepktable add primary key ( gen_id, dec_id )")
      TestUtil.createTable(c, "stream", "id int primary key, asi text, chr text, bin bytea")
      TestUtil.createTable(c, "multicol", "id1 int not null, id2 int not null, val text")
      TestUtil.createTable(c, "nopkmulticol", "id1 int not null, id2 int not null, val text")
      TestUtil.createTable(c, "booltable", "id int not null primary key, b boolean default false")
      TestUtil.execute(c, "insert into booltable (id) values (1)")
      TestUtil.execute(c, "insert into uniquekeys(id, id2, dt) values (1, 2, now())")

      val st2 = c.createStatement()
      st2.execute("ALTER TABLE multicol ADD CONSTRAINT multicol_pk PRIMARY KEY (id1, id2)")
      st2.execute("insert into second values (1,'anyvalue')")
      st2.close()
      TestUtil.execute(c, "insert into unique_null_constraint values (1, 'dave')")
      TestUtil.execute(c, "insert into unique_null_constraint values (null, 'unknown')")
      TestUtil.execute(c, "insert into primaryunique values (1, 'dave', now())")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "updateable")
      TestUtil.dropTable(c, "second")
      TestUtil.dropTable(c, "serialtable")
      TestUtil.dropTable(c, "compositepktable")
      TestUtil.dropTable(c, "stream")
      TestUtil.dropTable(c, "nopkmulticol")
      TestUtil.dropTable(c, "booltable")
      TestUtil.dropTable(c, "unique_null_constraint")
      TestUtil.dropTable(c, "hasdate")
      TestUtil.dropTable(c, "uniquekeys")
      TestUtil.dropTable(c, "partialunique")
      TestUtil.dropTable(c, "primaryunique")
      TestUtil.dropTable(c, "multicol")
      c.close()
  )

  private def checkPositioning(rs: ResultSet): Unit =
    intercept[SQLException] {
      rs.getInt(1)
    }
    intercept[SQLException] {
      rs.updateInt(1, 2)
    }
    intercept[SQLException] {
      rs.updateRow()
    }
    intercept[SQLException] {
      rs.deleteRow()
    }

  updConn.test("testDeleteRows") { con =>
    val st = con.createStatement()
    st.executeUpdate("INSERT INTO second values (2,'two')")
    st.executeUpdate("INSERT INTO second values (3,'three')")
    st.executeUpdate("INSERT INTO second values (4,'four')")
    st.close()

    val st2 = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st2.executeQuery("select id1,name1 from second order by id1")

    assert(rs.next())
    assertEquals(rs.getInt("id1"), 1)
    rs.deleteRow()
    assert(rs.isBeforeFirst())

    assert(rs.next())
    assert(rs.next())
    assertEquals(rs.getInt("id1"), 3)
    rs.deleteRow()
    assertEquals(rs.getInt("id1"), 2)

    rs.close()
    st2.close()
  }

  updConn.test("testCancelRowUpdates") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    var rs = st.executeQuery("select * from second")

    rs.first()
    assertEquals(rs.getInt(1), 1)
    assertEquals(rs.getString(2), "anyvalue")

    rs.updateInt(1, 99)
    rs.cancelRowUpdates()
    assertEquals(rs.getInt(1), 1)
    assertEquals(rs.getString(2), "anyvalue")

    rs.updateInt(1, 999)
    rs.updateRow()
    assertEquals(rs.getInt(1), 999)
    assertEquals(rs.getString(2), "anyvalue")

    rs.beforeFirst()
    rs.next()
    assertEquals(rs.getInt(1), 999)
    assertEquals(rs.getString(2), "anyvalue")

    rs.close()
    rs = st.executeQuery("select * from second")
    rs.first()
    assertEquals(rs.getInt(1), 999)
    assertEquals(rs.getString(2), "anyvalue")

    rs.close()
    st.close()
  }

  updConn.test("testPositioning") { con =>
    val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = stmt.executeQuery("SELECT id1,name1 FROM second")

    checkPositioning(rs)

    assert(rs.next())
    rs.beforeFirst()
    checkPositioning(rs)

    rs.afterLast()
    checkPositioning(rs)

    rs.beforeFirst()
    assert(rs.next())
    assert(!rs.next())
    checkPositioning(rs)

    rs.afterLast()
    assert(rs.previous())
    assert(!rs.previous())
    checkPositioning(rs)

    rs.close()
    stmt.close()
  }

  updConn.test("testReturnSerial") { con =>
    val ole = "Ole"

    var st: Statement = null
    var rs: ResultSet = null
    try
      st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
      rs = st.executeQuery("SELECT * FROM serialtable")

      rs.moveToInsertRow()
      rs.updateString("name", ole)
      rs.insertRow()

      assert(rs.first())
      assertEquals(rs.getInt("gen_id"), 1)
      assertEquals(rs.getString("name"), ole)
    finally
      TestUtil.closeQuietly(rs)
      TestUtil.closeQuietly(st)

    val ole2 = "OleOle"
    try
      st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
      rs = st.executeQuery("SELECT name, gen_id FROM serialtable")

      rs.moveToInsertRow()
      rs.updateString("name", ole2)
      rs.insertRow()

      assert(rs.first())
      assertEquals(rs.getInt("gen_id"), 1)
      assertEquals(rs.getString("name"), ole)

      assert(rs.last())
      assertEquals(rs.getInt("gen_id"), 2)
      assertEquals(rs.getString("name"), ole2)
    finally
      TestUtil.closeQuietly(rs)
      TestUtil.closeQuietly(st)

    val dec = "Dec"
    try
      st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
      rs = st.executeQuery("SELECT * FROM compositepktable")

      rs.moveToInsertRow()
      rs.updateString("name", dec)
      rs.insertRow()

      assert(rs.first())
      assertEquals(rs.getInt("gen_id"), 1)
      assertEquals(rs.getString("name"), dec)
      assertEquals(rs.getInt("dec_id"), 10)

      rs.moveToInsertRow()
      rs.updateString("name", dec)
      rs.insertRow()

      assert(rs.last())
      assertEquals(rs.getInt("gen_id"), 2)
      assertEquals(rs.getString("name"), dec)
      assertEquals(rs.getInt("dec_id"), 20)
    finally
      TestUtil.closeQuietly(rs)
      TestUtil.closeQuietly(st)
  }

  updConn.test("testUpdateTimestamp") { con =>
    val origTZ = TimeZone.getDefault
    try
      TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tehran"))
      val ts = Timestamp.valueOf("2006-11-20 16:17:18")

      val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
      val rs = stmt.executeQuery("SELECT id, ts FROM updateable")
      rs.moveToInsertRow()
      rs.updateInt(1, 1)
      rs.updateTimestamp(2, ts)
      rs.insertRow()
      rs.first()
      assertEquals(rs.getTimestamp(2), ts)
    finally
      TimeZone.setDefault(origTZ)
  }

  updConn.test("testUpdateStreams") { con =>
    val string = "Hello"
    val bytes = scala.Array[Byte](0, '\\'.toByte, 128.toByte, 255.toByte)

    val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = stmt.executeQuery("SELECT id, asi, chr, bin FROM stream")

    rs.moveToInsertRow()
    rs.updateInt(1, 1)
    rs.updateAsciiStream("asi", null, 17)
    rs.updateCharacterStream("chr", null, 81)
    rs.updateBinaryStream("bin", null, 0)
    rs.insertRow()

    rs.moveToInsertRow()
    rs.updateInt(1, 3)
    rs.updateAsciiStream("asi", new ByteArrayInputStream(string.getBytes("US-ASCII")), 5)
    rs.updateCharacterStream("chr", new StringReader(string), 5)
    rs.updateBinaryStream("bin", new ByteArrayInputStream(bytes), bytes.length)
    rs.insertRow()

    rs.beforeFirst()
    rs.next()

    assertEquals(rs.getInt(1), 1)
    assert(rs.getString(2) == null)
    assert(rs.getString(3) == null)
    assert(rs.getBytes(4) == null)

    rs.updateInt("id", 2)
    rs.updateAsciiStream("asi", new ByteArrayInputStream(string.getBytes("US-ASCII")), 5)
    rs.updateCharacterStream("chr", new StringReader(string), 5)
    rs.updateBinaryStream("bin", new ByteArrayInputStream(bytes), bytes.length)
    rs.updateRow()

    assertEquals(rs.getInt(1), 2)
    assertEquals(rs.getString(2), string)
    assertEquals(rs.getString(3), string)
    assert(java.util.Arrays.equals(bytes, rs.getBytes(4)))

    rs.refreshRow()

    assertEquals(rs.getInt(1), 2)
    assertEquals(rs.getString(2), string)
    assertEquals(rs.getString(3), string)
    assert(java.util.Arrays.equals(bytes, rs.getBytes(4)))

    rs.next()

    assertEquals(rs.getInt(1), 3)
    assertEquals(rs.getString(2), string)
    assertEquals(rs.getString(3), string)
    assert(java.util.Arrays.equals(bytes, rs.getBytes(4)))

    rs.close()
    stmt.close()
  }

  updConn.test("testZeroRowResult") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st.executeQuery("select * from updateable WHERE 0 > 1")
    assert(!rs.next())
    rs.moveToInsertRow()
    rs.moveToCurrentRow()
  }

  updConn.test("testUpdateable") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    var rs = st.executeQuery("select * from updateable")
    assert(rs != null)
    rs.moveToInsertRow()
    rs.updateInt(1, 1)
    rs.updateString(2, "jake")
    rs.updateString(3, "avalue")
    rs.insertRow()
    rs.first()

    rs.updateInt("id", 2)
    rs.updateString("name", "dave")
    rs.updateRow()

    assertEquals(rs.getInt("id"), 2)
    assertEquals(rs.getString("name"), "dave")
    assertEquals(rs.getString("notselected"), "avalue")

    rs.deleteRow()
    rs.moveToInsertRow()
    rs.updateInt("id", 3)
    rs.updateString("name", "paul")

    rs.insertRow()

    intercept[SQLException] {
      rs.refreshRow()
    }

    assertEquals(rs.getInt("id"), 3)
    assertEquals(rs.getString("name"), "paul")
    assert(rs.getString("notselected") == null)

    rs.close()

    rs = st.executeQuery("select id1, id, name, name1 from updateable, second")
    intercept[SQLException] {
      while rs.next() do
        rs.updateInt("id", 2)
        rs.updateString("name", "dave")
        rs.updateRow()
    }

    rs = st.executeQuery("select * from updateable")
    assert(rs.first())
    rs.updateInt("id", 3)
    rs.updateString("name", "dave3")
    rs.updateRow()
    assertEquals(rs.getInt("id"), 3)
    assertEquals(rs.getString("name"), "dave3")

    rs.moveToInsertRow()
    rs.updateInt("id", 4)
    rs.updateString("name", "dave4")

    rs.insertRow()
    rs.updateInt("id", 5)
    rs.updateString("name", "dave5")
    rs.insertRow()

    rs.moveToCurrentRow()
    assertEquals(rs.getInt("id"), 3)
    assertEquals(rs.getString("name"), "dave3")

    assert(rs.next())
    assertEquals(rs.getInt("id"), 4)
    assertEquals(rs.getString("name"), "dave4")

    assert(rs.next())
    assertEquals(rs.getInt("id"), 5)
    assertEquals(rs.getString("name"), "dave5")

    rs.close()
    st.close()
  }

  updConn.test("testUpdateDate") { con =>
    val testDate = Date.valueOf("2021-01-01")
    TestUtil.execute(con, "insert into hasdate values (1,'2021-01-01'::date)")
    con.setAutoCommit(false)
    val sql = "SELECT * FROM hasdate where id=1"
    var rs = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE,
      ResultSet.CONCUR_UPDATABLE).executeQuery(sql)
    assert(rs.next())
    assertEquals(rs.getDate("dt"), testDate)
    rs.updateDate("dt", Date.valueOf("2020-01-01"))
    rs.updateRow()
    assertEquals(rs.getDate("dt"), Date.valueOf("2020-01-01"))
    con.commit()
    rs = con.createStatement().executeQuery("select dt from hasdate where id=1")
    assert(rs.next())
    assertEquals(rs.getDate("dt"), Date.valueOf("2020-01-01"))
    rs.close()
  }

  updConn.test("test2193") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st.executeQuery("select * from updateable")
    assert(rs != null)
    rs.moveToInsertRow()
    rs.updateInt(1, 1)
    rs.updateString(2, "jake")
    rs.updateString(3, "avalue")
    rs.insertRow()
    rs.first()

    rs.updateString(2, "bob")
    rs.updateRow()
    rs.refreshRow()
    rs.updateString(2, "jake")
    rs.updateRow()
  }

  updConn.test("testInsertRowIllegalMethods") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st.executeQuery("select * from updateable")
    assert(rs != null)
    rs.moveToInsertRow()

    intercept[SQLException] {
      rs.cancelRowUpdates()
    }
    intercept[SQLException] {
      rs.updateRow()
    }
    intercept[SQLException] {
      rs.deleteRow()
    }
    intercept[SQLException] {
      rs.refreshRow()
    }

    rs.close()
    st.close()
  }

  updConn.test("testUpdateablePreparedStatement") { con =>
    // No args.
    var st = con.prepareStatement("select * from updateable",
      ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    var rs = st.executeQuery()
    rs.moveToInsertRow()
    rs.close()
    st.close()

    // With args.
    st = con.prepareStatement("select * from updateable where id = ?",
      ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    st.setInt(1, 1)
    rs = st.executeQuery()
    rs.moveToInsertRow()
    rs.close()
    st.close()
  }

  updConn.test("testUpdateSelectOnly") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)

    val rs = st.executeQuery("select * from only second")
    assert(rs.next())
    rs.updateInt(1, 2)
    rs.updateRow()
  }

  updConn.test("testUpdateReadOnlyResultSet") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)
    val rs = st.executeQuery("select * from updateable")
    intercept[SQLException] {
      rs.moveToInsertRow()
    }
  }

  updConn.test("testBadColumnIndexes") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st.executeQuery("select * from updateable")
    rs.moveToInsertRow()
    intercept[SQLException] {
      rs.updateInt(0, 1)
    }
    intercept[SQLException] {
      rs.updateString(1000, "hi")
    }
    intercept[SQLException] {
      rs.updateNull(1000)
    }
  }

  updConn.test("testArray") { con =>
    val stmt = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    stmt.executeUpdate("INSERT INTO updateable (id, intarr) VALUES (1, '{1,2,3}'::int4[])")
    var rs = stmt.executeQuery("SELECT id, intarr FROM updateable")
    assert(rs.next())
    rs.updateObject(2, rs.getArray(2))
    rs.updateRow()

    val arr = rs.getArray(2)
    assertEquals(arr.getBaseType, Types.INTEGER)
    val intarr = arr.getArray().asInstanceOf[scala.Array[Integer]]
    assertEquals(intarr.length, 3)
    assertEquals(intarr(0).intValue(), 1)
    assertEquals(intarr(1).intValue(), 2)
    assertEquals(intarr(2).intValue(), 3)
    rs.close()

    rs = stmt.executeQuery("SELECT id,intarr FROM updateable")
    assert(rs.next())
    val arr2 = rs.getArray(2)
    assertEquals(arr2.getBaseType, Types.INTEGER)
    val intarr2 = arr2.getArray().asInstanceOf[scala.Array[Integer]]
    assertEquals(intarr2.length, 3)
    assertEquals(intarr2(0).intValue(), 1)
    assertEquals(intarr2(1).intValue(), 2)
    assertEquals(intarr2(2).intValue(), 3)

    rs.close()
    stmt.close()
  }

  updConn.test("testMultiColumnUpdateWithoutAllColumns") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st.executeQuery("select id1,val from multicol")
    val e = intercept[SQLException] {
      rs.moveToInsertRow()
    }
    assertEquals(e.getSQLState, "24000")
    TestUtil.closeQuietly(rs)
    TestUtil.closeQuietly(st)
  }

  updConn.test("testMultiColumnUpdateWithoutPrimaryKey") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st.executeQuery("select * from nopkmulticol")
    val e = intercept[SQLException] {
      rs.moveToInsertRow()
    }
    assertEquals(e.getSQLState, "24000")
    TestUtil.closeQuietly(rs)
    TestUtil.closeQuietly(st)
  }

  updConn.test("testMultiColumnUpdate") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    st.executeUpdate("INSERT INTO multicol (id1,id2,val) VALUES (1,2,'val')")

    var rs = st.executeQuery("SELECT id1, id2, val FROM multicol")
    assert(rs.next())
    assertEquals(rs.getString("val"), "val")
    rs.updateString("val", "newval")
    rs.updateRow()
    rs.close()

    rs = st.executeQuery("SELECT id1, id2, val FROM multicol")
    assert(rs.next())
    assertEquals(rs.getString("val"), "newval")
    rs.close()
    st.close()
  }

  updConn.test("simpleAndUpdateableSameQuery") { con =>
    val unwrap = con.unwrap(classOf[PGConnection])
    assume(unwrap != null, "con.unwrap(PGConnection.class) should not be null")
    val prepareThreshold = unwrap.getPrepareThreshold()
    val sql = "select * from second where id1=?"
    for i <- 0 to prepareThreshold do
      var ps: PreparedStatement = null
      var rs: ResultSet = null
      try
        ps = con.prepareStatement(sql)
        ps.setInt(1, 1)
        rs = ps.executeQuery()
        rs.next()
        val name1 = rs.getString("name1")
        assertEquals(name1, "anyvalue")
        val id1 = rs.getInt("id1")
        assertEquals(id1, 1)
      finally
        TestUtil.closeQuietly(rs)
        TestUtil.closeQuietly(ps)

    // The same SQL, and use updateable ResultSet
    var ps: PreparedStatement = null
    var rs: ResultSet = null
    try
      ps = con.prepareStatement(sql, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE)
      ps.setInt(1, 1)
      rs = ps.executeQuery()
      rs.next()
      val name1 = rs.getString("name1")
      assertEquals(name1, "anyvalue")
      val id1 = rs.getInt("id1")
      assertEquals(id1, 1)
      rs.updateString("name1", "updatedValue")
      rs.updateRow()
    finally
      TestUtil.closeQuietly(rs)
      TestUtil.closeQuietly(ps)
  }

  updConn.test("testUpdateBoolean") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st.executeQuery("SELECT * FROM booltable WHERE id=1")
    assert(rs.next())
    assert(!rs.getBoolean("b"))
    rs.updateBoolean("b", true)
    rs.updateRow()
    assert(rs.getBoolean("b"))
  }

  updConn.test("testOidUpdatable") { con =>
    val privilegedCon = TestUtil.openPrivilegedDB()
    try
      val st = privilegedCon.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
      val rs = st.executeQuery("SELECT oid,* FROM pg_class WHERE relname = 'pg_class'")
      assert(rs.next())
      assert(rs.first())
      rs.updateString("relname", "pg_class")
      rs.updateRow()
      rs.close()
      st.close()
    finally
      privilegedCon.close()
  }

  updConn.test("testUniqueWithNullableColumnsNotUpdatable") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st.executeQuery("SELECT u1, name1 from unique_null_constraint")
    assert(rs.next())
    assert(rs.first())
    val e = intercept[SQLException] {
      rs.updateString("name1", "bob")
    }
    assertEquals(e.getMessage, "No eligible primary or unique key found for table unique_null_constraint.")
    rs.close()
    st.close()
  }

  updConn.test("testPrimaryAndUniqueUpdateableByPrimary") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    var rs = st.executeQuery("SELECT id, dt from primaryunique")
    assert(rs.next())
    assert(rs.first())
    val id = rs.getInt("id")
    rs.updateDate("dt", Date.valueOf("1999-01-01"))
    rs.updateRow()
    assert(!rs.next())
    rs.close()
    rs = st.executeQuery("select dt from primaryunique where id = " + id)
    assert(rs.next())
    assertEquals(rs.getDate("dt"), Date.valueOf("1999-01-01"))
    rs.close()
    st.close()
  }

  updConn.test("testPrimaryAndUniqueUpdateableByUnique") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    var rs = st.executeQuery("SELECT name, dt from primaryunique")
    assert(rs.next())
    assert(rs.first())
    val name = rs.getString("name")
    rs.updateDate("dt", Date.valueOf("1999-01-01"))
    rs.updateRow()
    assert(!rs.next())
    rs.close()
    rs = st.executeQuery("select dt from primaryunique where name = '" + name + "'")
    assert(rs.next())
    assertEquals(rs.getDate("dt"), Date.valueOf("1999-01-01"))
    rs.close()
    st.close()
  }

  updConn.test("testUniqueWithNullAndNotNullableColumnUpdateable") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    var rs = st.executeQuery("SELECT id, id2, dt from uniquekeys")
    assert(rs.next())
    assert(rs.first())
    val id = rs.getInt("id")
    val id2 = rs.getInt("id2")
    rs.updateDate("dt", Date.valueOf("1999-01-01"))
    rs.updateRow()
    rs.close()
    rs = st.executeQuery("select dt from uniquekeys where id = " + id + " and id2 = " + id2)
    assert(rs != null)
    assert(rs.next())
    assertEquals(rs.getDate("dt"), Date.valueOf("1999-01-01"))
    rs.close()
    st.close()
  }

  updConn.test("testUniqueWithNotNullableColumnUpdateable") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    var rs = st.executeQuery("SELECT id, dt from uniquekeys")
    assert(rs.next())
    assert(rs.first())
    val id = rs.getInt("id")
    rs.updateDate("dt", Date.valueOf("1999-01-01"))
    rs.updateRow()
    rs.close()
    rs = st.executeQuery("select id, dt from uniquekeys where id = " + id)
    assert(rs != null)
    assert(rs.next())
    assertEquals(rs.getDate("dt"), Date.valueOf("1999-01-01"))
    rs.close()
    st.close()
  }

  updConn.test("testUniqueWithNullableColumnNotUpdateable") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st.executeQuery("SELECT id2, dt from uniquekeys")
    assert(rs.next())
    assert(rs.first())
    val e = intercept[SQLException] {
      rs.updateDate("dt", Date.valueOf("1999-01-01"))
    }
    assertEquals(e.getMessage, "No eligible primary or unique key found for table uniquekeys.")
    rs.close()
    st.close()
  }

  updConn.test("testNoUniqueNotUpdateable") { con =>
    val st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_UPDATABLE)
    val rs = st.executeQuery("SELECT dt from uniquekeys")
    assert(rs.next())
    assert(rs.first())
    val e = intercept[SQLException] {
      rs.updateDate("dt", Date.valueOf("1999-01-01"))
    }
    assertEquals(e.getMessage, "No eligible primary or unique key found for table uniquekeys.")
    rs.close()
    st.close()
  }
