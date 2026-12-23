/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.Properties
import org.postgresql.core.ServerVersion
import org.postgresql.util.PSQLState

/** Ported from pgjdbc's StringTypeParameterTest.java. */
class StringTypeParameterTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val stringTypes: List[Option[String]] = List(None, Some("varchar"), Some("unspecified"))

  private def mkFixture(stringType: Option[String]): FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val props = new Properties()
      stringType.foreach(st => props.put("stringtype", st))
      val c = TestUtil.openDB(props)
      assume(TestUtil.haveMinimumServerVersion(c, ServerVersion.v8_3),
        "Enums require PostgreSQL 8.3+")
      TestUtil.createEnumType(c, "mood", "'happy', 'sad'")
      TestUtil.createTable(c, "stringtypetest", "m mood")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "stringtypetest")
      TestUtil.dropType(c, "mood")
      c.close()
  )

  // --- testVarcharAsEnum: only for null and "varchar" stringType ---
  for st <- List(None, Some("varchar")) do
    val label = st.getOrElse("default")
    val fix = mkFixture(st)

    fix.test(s"testVarcharAsEnum - stringType=$label") { con =>
      TestUtil.assumeNotSimpleQueryMode(con, "simple protocol sends the values as untyped literals")
      val update = con.prepareStatement("insert into stringtypetest (m) values (?)")
      for i <- 0 until 2 do
        update.clearParameters()
        if i == 0 then update.setString(1, "sad")
        else update.setObject(1, "sad", Types.VARCHAR)
        try
          update.executeUpdate()
          fail(s"Expected type mismatch error for ${if i == 0 then "setString" else "setObject"}")
        catch
          case e: SQLException =>
            if !PSQLState.DATATYPE_MISMATCH.getState().equals(e.getSQLState()) then
              throw e
      TestUtil.closeQuietly(update)
    }

  // --- testOtherAsEnum: for all stringTypes ---
  for st <- stringTypes do
    val label = st.getOrElse("default")
    val fix = mkFixture(st)

    fix.test(s"testOtherAsEnum - stringType=$label") { con =>
      val update = con.prepareStatement("insert into stringtypetest (m) values (?)")
      update.setObject(1, "happy", Types.OTHER)
      update.executeUpdate()
      TestUtil.closeQuietly(update)
    }

  // --- testMultipleEnumBinds: only for null and "varchar" stringType ---
  for st <- List(None, Some("varchar")) do
    val label = st.getOrElse("default")
    val fix = mkFixture(st)

    fix.test(s"testMultipleEnumBinds - stringType=$label") { con =>
      TestUtil.assumeNotSimpleQueryMode(con, "simple protocol sends the values as untyped literals")
      val query = con.prepareStatement("select * from stringtypetest where m = ? or m = ?")
      query.setString(1, "sad")
      query.setObject(2, "sad", Types.VARCHAR)
      try
        query.executeQuery()
        fail("Expected 'operator does not exist: mood = character varying'")
      catch
        case e: SQLException =>
          if !PSQLState.UNDEFINED_FUNCTION.getState().equals(e.getSQLState()) then
            throw e
      TestUtil.closeQuietly(query)
    }

  // --- testParameterUnspecified: only for "unspecified" ---
  locally {
    val fix = mkFixture(Some("unspecified"))

    fix.test("testParameterUnspecified - stringType=unspecified") { con =>
      val update = con.prepareStatement("insert into stringtypetest (m) values (?)")
      update.setString(1, "happy")
      update.executeUpdate()

      update.clearParameters()
      update.setObject(1, "happy", Types.VARCHAR)
      update.executeUpdate()
      update.close()

      val query = con.prepareStatement("select * from stringtypetest where m = ?")
      query.setString(1, "happy")
      var rs = query.executeQuery()
      assert(rs.next())
      assertEquals(rs.getObject("m"), "happy")
      rs.close()

      query.clearParameters()
      query.setObject(1, "happy", Types.VARCHAR)
      rs = query.executeQuery()
      assert(rs.next())
      assertEquals(rs.getObject("m"), "happy")
      rs.close()
      query.close()
    }
  }

end StringTypeParameterTests
