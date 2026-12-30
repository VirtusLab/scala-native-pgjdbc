/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Array as SqlArray, Connection, PreparedStatement, ResultSet, SQLException}

import org.postgresql.PGConnection
import org.postgresql.core.ServerVersion
import org.postgresql.jdbc.PreferQueryMode
import org.postgresql.util.PGobject

/** Ported from pgjdbc's CompositeTest.java. */
class CompositeTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  override def beforeAll(): Unit =
    val conn = TestUtil.openDB()
    try
      assume(TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_3),
        "uuid requires PostgreSQL 8.3+")
    finally
      TestUtil.closeDB(conn)

  val connFixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val conn = TestUtil.openDB()
      TestUtil.createSchema(conn, "\"Composites\"")
      TestUtil.createCompositeType(conn, "simplecompositetest", "i int, d decimal, u uuid")
      TestUtil.createCompositeType(conn, "nestedcompositetest", "t text, s simplecompositetest")
      TestUtil.createCompositeType(conn, "\"Composites\".\"ComplexCompositeTest\"",
        "l bigint[], n nestedcompositetest[], s simplecompositetest")
      TestUtil.createTable(conn, "compositetabletest",
        "s simplecompositetest, cc \"Composites\".\"ComplexCompositeTest\"[]")
      TestUtil.createTable(conn, "\"Composites\".\"Table\"",
        "s simplecompositetest, cc \"Composites\".\"ComplexCompositeTest\"[]")
      conn
    ,
    teardown = conn =>
      TestUtil.dropTable(conn, "\"Composites\".\"Table\"")
      TestUtil.dropTable(conn, "compositetabletest")
      TestUtil.dropType(conn, "\"Composites\".\"ComplexCompositeTest\"")
      TestUtil.dropType(conn, "nestedcompositetest")
      TestUtil.dropType(conn, "simplecompositetest")
      TestUtil.dropSchema(conn, "\"Composites\"")
      TestUtil.closeDB(conn)
  )

  connFixture.test("simpleSelect") { conn =>
    val pstmt = conn.prepareStatement("SELECT '(1,2.2,)'::simplecompositetest")
    val rs = pstmt.executeQuery()
    assert(rs.next())
    val pgo = rs.getObject(1).asInstanceOf[PGobject]
    assertEquals(pgo.getType(), "simplecompositetest")
    assertEquals(pgo.getValue(), "(1,2.2,)")
  }

  connFixture.test("complexSelect") { conn =>
    val pstmt = conn.prepareStatement(
      "SELECT '(\"{1,2}\",{},\"(1,2.2,)\")'::\"Composites\".\"ComplexCompositeTest\"")
    val rs = pstmt.executeQuery()
    assert(rs.next())
    val pgo = rs.getObject(1).asInstanceOf[PGobject]
    assertEquals(pgo.getType(), "\"Composites\".\"ComplexCompositeTest\"")
    assertEquals(pgo.getValue(), "(\"{1,2}\",{},\"(1,2.2,)\")")
  }

  connFixture.test("simpleArgumentSelect") { conn =>
    assume(
      conn.unwrap(classOf[PGConnection]).getPreferQueryMode() != PreferQueryMode.SIMPLE,
      "Skip if running in simple query mode"
    )
    val pstmt = conn.prepareStatement("SELECT ?")
    val pgo = new PGobject()
    pgo.setType("simplecompositetest")
    pgo.setValue("(1,2.2,)")
    pstmt.setObject(1, pgo)
    val rs = pstmt.executeQuery()
    assert(rs.next())
    val pgo2 = rs.getObject(1).asInstanceOf[PGobject]
    assertEquals(pgo2, pgo)
  }

  connFixture.test("complexArgumentSelect") { conn =>
    assume(
      conn.unwrap(classOf[PGConnection]).getPreferQueryMode() != PreferQueryMode.SIMPLE,
      "Skip if running in simple query mode"
    )
    val pstmt = conn.prepareStatement("SELECT ?")
    val pgo = new PGobject()
    pgo.setType("\"Composites\".\"ComplexCompositeTest\"")
    pgo.setValue("(\"{1,2}\",{},\"(1,2.2,)\")")
    pstmt.setObject(1, pgo)
    val rs = pstmt.executeQuery()
    assert(rs.next())
    val pgo2 = rs.getObject(1).asInstanceOf[PGobject]
    assertEquals(pgo2, pgo)
  }

  connFixture.test("compositeFromTable") { conn =>
    var pstmt = conn.prepareStatement("INSERT INTO compositetabletest VALUES(?, ?)")
    val pgo1 = new PGobject()
    pgo1.setType("public.simplecompositetest")
    pgo1.setValue("(1,2.2,)")
    pstmt.setObject(1, pgo1)
    val ctArr = new Array[String](1)
    ctArr(0) = "(\"{1,2}\",{},\"(1,2.2,)\")"
    val pgarr1 = conn.createArrayOf("\"Composites\".\"ComplexCompositeTest\"", ctArr.asInstanceOf[Array[AnyRef]])
    pstmt.setArray(2, pgarr1)
    val res = pstmt.executeUpdate()
    assertEquals(res, 1)

    pstmt = conn.prepareStatement("SELECT * FROM compositetabletest")
    var rs = pstmt.executeQuery()
    assert(rs.next())
    val pgo2 = rs.getObject(1).asInstanceOf[PGobject]
    val pgarr2 = rs.getObject(2).asInstanceOf[SqlArray]
    assertEquals(pgo2.getType(), "simplecompositetest")
    assertEquals(pgarr2.getBaseTypeName, "\"Composites\".\"ComplexCompositeTest\"")
    val pgobjarr2 = pgarr2.getArray().asInstanceOf[Array[AnyRef]]
    assertEquals(pgobjarr2.length, 1)
    val arr2Elem = pgobjarr2(0).asInstanceOf[PGobject]
    assertEquals(arr2Elem.getType(), "\"Composites\".\"ComplexCompositeTest\"")
    assertEquals(arr2Elem.getValue(), "(\"{1,2}\",{},\"(1,2.2,)\")")
    rs.close()

    pstmt = conn.prepareStatement("SELECT c FROM compositetabletest c")
    rs = pstmt.executeQuery()
    assert(rs.next())
    val pgo3 = rs.getObject(1).asInstanceOf[PGobject]
    assertEquals(pgo3.getType(), "compositetabletest")
    assertEquals(pgo3.getValue(),
      "(\"(1,2.2,)\",\"{\"\"(\\\\\"\"{1,2}\\\\\"\",{},\\\\\"\"(1,2.2,)\\\\\"\")\"\"}\")")
  }

  connFixture.test("nullArrayElement") { conn =>
    val pstmt = conn.prepareStatement("SELECT array[NULL, NULL]::compositetabletest[]")
    val rs = pstmt.executeQuery()
    assert(rs.next())
    val arr = rs.getArray(1)
    assertEquals(arr.getBaseTypeName, "compositetabletest")
    val items = arr.getArray().asInstanceOf[Array[AnyRef]]
    assertEquals(items.length, 2)
    assert(items(0) == null)
    assert(items(1) == null)
  }

  connFixture.test("tableMetadata") { conn =>
    var pstmt = conn.prepareStatement("INSERT INTO compositetabletest VALUES(?, ?)")
    val pgo1 = new PGobject()
    pgo1.setType("public.simplecompositetest")
    pgo1.setValue("(1,2.2,)")
    pstmt.setObject(1, pgo1)
    val ctArr = new Array[String](1)
    ctArr(0) = "(\"{1,2}\",{},\"(1,2.2,)\")"
    val pgarr1 = conn.createArrayOf("\"Composites\".\"ComplexCompositeTest\"", ctArr.asInstanceOf[Array[AnyRef]])
    pstmt.setArray(2, pgarr1)
    val res = pstmt.executeUpdate()
    assertEquals(res, 1)

    pstmt = conn.prepareStatement("SELECT t FROM compositetabletest t")
    val rs = pstmt.executeQuery()
    assert(rs.next())
    val name = rs.getMetaData.getColumnTypeName(1)
    assertEquals(name, "compositetabletest")
  }

  connFixture.test("complexTableNameMetadata") { conn =>
    var pstmt = conn.prepareStatement("INSERT INTO \"Composites\".\"Table\" VALUES(?, ?)")
    val pgo1 = new PGobject()
    pgo1.setType("public.simplecompositetest")
    pgo1.setValue("(1,2.2,)")
    pstmt.setObject(1, pgo1)
    val ctArr = new Array[String](1)
    ctArr(0) = "(\"{1,2}\",{},\"(1,2.2,)\")"
    val pgarr1 = conn.createArrayOf("\"Composites\".\"ComplexCompositeTest\"", ctArr.asInstanceOf[Array[AnyRef]])
    pstmt.setArray(2, pgarr1)
    val res = pstmt.executeUpdate()
    assertEquals(res, 1)

    pstmt = conn.prepareStatement("SELECT t FROM \"Composites\".\"Table\" t")
    val rs = pstmt.executeQuery()
    assert(rs.next())
    val name = rs.getMetaData.getColumnTypeName(1)
    assertEquals(name, "\"Composites\".\"Table\"")
  }
