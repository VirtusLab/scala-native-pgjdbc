package tests

import java.sql.{Connection, PreparedStatement, SQLException, Statement}
import java.util.Properties

import org.postgresql.core.BaseConnection

/**
 * Ported from pgjdbc's ColumnSanitiserEnabledTest.java.
 * Tests the behaviour of findColumnIndex when sanitiser is enabled (default).
 */
class ColumnSanitiserEnabledTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val conn = FunFixture[Connection](
    setup = _ =>
      val props = new Properties()
      props.setProperty("disableColumnSanitiser", "false")
      val c = TestUtil.openDB(props)
      assert(c.isInstanceOf[BaseConnection])
      val bc = c.asInstanceOf[BaseConnection]
      assert(!bc.isColumnSanitiserDisabled(),
        "Expected state [FALSE] of base connection configuration failed test.")
      TestUtil.createTable(c, "allmixedup",
        """id int primary key, "DESCRIPTION" varchar(40), "fOo" varchar(3)""")
      val data = c.createStatement()
      data.execute(TestUtil.insertSQL("allmixedup", "1,'mixed case test', 'bar'"))
      data.close()
      c,
    teardown = c =>
      TestUtil.dropTable(c, "allmixedup")
      TestUtil.closeDB(c)
  )

  private def findColumn(con: Connection, label: String, failOnNotFound: Boolean): Unit =
    val query = con.prepareStatement("select * from allmixedup")
    try
      val rs = query.executeQuery()
      if rs.next() then
        try
          rs.findColumn(label)
        catch
          case _: SQLException =>
            if failOnNotFound then
              fail(s"Expected to find the column with the label [$label].")
    finally query.close()

  conn.test("tableColumnLowerNowFindFindLowerCaseColumn".ignore) { c =>
    findColumn(c, "id", true)
  }

  conn.test("tableColumnLowerNowFindFindUpperCaseColumn".ignore) { c =>
    findColumn(c, "ID", true)
  }

  conn.test("tableColumnLowerNowFindFindMixedCaseColumn".ignore) { c =>
    findColumn(c, "Id", true)
  }

  conn.test("tableColumnUpperNowFindFindLowerCaseColumn".ignore) { c =>
    findColumn(c, "description", true)
  }

  conn.test("tableColumnUpperNowFindFindUpperCaseColumn".ignore) { c =>
    findColumn(c, "DESCRIPTION", true)
  }

  conn.test("tableColumnUpperNowFindFindMixedCaseColumn".ignore) { c =>
    findColumn(c, "Description", true)
  }

  conn.test("tableColumnMixedNowFindLowerCaseColumn".ignore) { c =>
    findColumn(c, "foo", true)
  }

  conn.test("tableColumnMixedNowFindFindUpperCaseColumn".ignore) { c =>
    findColumn(c, "FOO", true)
  }

  conn.test("tableColumnMixedNowFindFindMixedCaseColumn".ignore) { c =>
    findColumn(c, "fOo", true)
  }

end ColumnSanitiserEnabledTests
