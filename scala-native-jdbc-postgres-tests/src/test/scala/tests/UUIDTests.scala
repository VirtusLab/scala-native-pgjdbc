/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.UUID

import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion
import org.postgresql.jdbc.PreferQueryMode
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's UUIDTest.java.
 * Parameterized across BinaryMode and StringType.
 */
class UUIDTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  // --- StringType enum mirroring BaseTest4.StringType ---
  enum StringType:
    case UNSPECIFIED, VARCHAR

  // --- Parameterization ---
  case class UUIDParams(binaryMode: BinaryMode, stringType: StringType):
    override def toString: String = s"binary=$binaryMode, stringType=$stringType"

  private val allParams: List[UUIDParams] =
    for
      mode <- List(BinaryMode.Regular, BinaryMode.Force)
      st <- List(StringType.UNSPECIFIED, StringType.VARCHAR)
    yield UUIDParams(mode, st)

  // --- Fixture ---
  private def uuidFixture(params: UUIDParams) = FunFixture[Connection](
    setup = _ =>
      val props = params.binaryMode.connProps
      PGProperty.STRING_TYPE.set(props, params.stringType.toString.toLowerCase)
      val c = TestUtil.openDB(props)
      assume(TestUtil.haveMinimumServerVersion(c, ServerVersion.v8_3), "UUID requires PostgreSQL 8.3+")
      val stmt = c.createStatement()
      stmt.execute("CREATE TEMP TABLE uuidtest(id uuid)")
      stmt.close()
      c
    ,
    teardown = c =>
      val stmt = c.createStatement()
      stmt.execute("DROP TABLE IF EXISTS uuidtest")
      stmt.close()
      TestUtil.closeDB(c)
  )

  // --- Helper to get PreferQueryMode from connection ---
  private def getPreferQueryMode(con: Connection): PreferQueryMode =
    val pg = con.unwrap(classOf[org.postgresql.PGConnection])
    if pg != null then pg.getPreferQueryMode() else PreferQueryMode.EXTENDED

  // --- Tests ---
  for params <- allParams do
    val fix = uuidFixture(params)
    val suffix = s" ($params)"

    fix.test(s"testUUID$suffix") { con =>
      val uuid = UUID.randomUUID()
      val ps = con.prepareStatement("INSERT INTO uuidtest VALUES (?)")
      ps.setObject(1, uuid, Types.OTHER)
      ps.executeUpdate()
      ps.close()

      val stmt = con.createStatement()
      val rs = stmt.executeQuery("SELECT id FROM uuidtest")
      assert(rs.next())

      val uuid2 = rs.getObject(1).asInstanceOf[UUID]
      TestUtil.assertObjectEquals(rs.getObject(1), uuid)
      assertEquals(rs.getString(1), uuid.toString)

      rs.close()
      stmt.close()
    }

    fix.test(s"testUUIDString$suffix") { con =>
      val uuid = "0dcdf03a-058c-4fa3-b210-8385cb6810d5"
      val ps = con.prepareStatement("INSERT INTO uuidtest VALUES (?)")
      ps.setString(1, uuid)
      try
        ps.executeUpdate()
        val preferQueryMode = getPreferQueryMode(con)
        if params.stringType == StringType.VARCHAR && preferQueryMode != PreferQueryMode.SIMPLE then
          fail("setString(, uuid) should fail to insert value into UUID column when stringType=varchar."
            + " Expecting error <<column \"id\" is of type uuid but expression is of type character varying>>")
      catch
        case e: SQLException =>
          if params.stringType == StringType.VARCHAR
            && PSQLState.DATATYPE_MISMATCH.getState().equals(e.getSQLState()) then
            // The following error is expected in stringType=varchar mode
            // ERROR: column "id" is of type uuid but expression is of type character varying
            ()
          else
            throw e
      finally
        TestUtil.closeQuietly(ps)
    }
