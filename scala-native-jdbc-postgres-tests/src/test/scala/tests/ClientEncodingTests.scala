/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, ResultSet, SQLException, Statement}
import java.util.Properties

import org.postgresql.PGProperty
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's ClientEncodingTest.java.
 * Parameterized across allowEncodingChanges (true/false).
 */
class ClientEncodingTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  case class Params(allowEncodingChanges: Boolean):
    override def toString: String = s"allowEncodingChanges=$allowEncodingChanges"

  private val allParams = List(Params(true), Params(false))

  private def fixture(params: Params) = FunFixture[Connection](
    setup = _ =>
      val props = new Properties()
      PGProperty.ALLOW_ENCODING_CHANGES.set(props, params.allowEncodingChanges)
      TestUtil.openDB(props),
    teardown = c => TestUtil.closeDB(c)
  )

  private def checkConnectionSanity(con: Connection): Unit =
    val st = con.createStatement()
    val rs = st.executeQuery("select 'abc' as x")
    rs.next()
    assertEquals(rs.getString(1), "abc")
    TestUtil.closeQuietly(rs)
    TestUtil.closeQuietly(st)

  private def setEncoding(con: Connection, encoding: String): Unit =
    val st = con.createStatement()
    st.execute(s"set client_encoding='$encoding'")
    TestUtil.closeQuietly(st)

  for params <- allParams do
    fixture(params).test(s"setEncodingUtf8 ($params)") { con =>
      // UTF-8 is default encoding, so it should always be safe to set
      setEncoding(con, "UTF-8")
      checkConnectionSanity(con)
    }

    fixture(params).test(s"setEncodingAscii ($params)") { con =>
      var encodingChanged = false
      try
        setEncoding(con, "sql_ascii")
        if !params.allowEncodingChanges then
          fail("allowEncodingChanges is false, thus set client_encoding=sql_ascii is expected to fail")
      catch
        case e: SQLException =>
          if !params.allowEncodingChanges && !PSQLState.CONNECTION_FAILURE.getState().equals(e.getSQLState()) then
            throw e
          assert(con.isClosed(), "Connection should be closed on client_encoding change")
          encodingChanged = true

      if !encodingChanged then
        checkConnectionSanity(con)
    }

end ClientEncodingTests
