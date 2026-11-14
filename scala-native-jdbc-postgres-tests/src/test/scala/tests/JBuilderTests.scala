package tests

import java.sql.*

/**
 * Ported from pgjdbc's JBuilderTest.java.
 * Some simple tests to check that the required components needed for JBuilder stay working.
 */
class JBuilderTests extends BaseTest:

  private val fixture = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB()
      TestUtil.createTable(c, "test_c", "source text,cost money,imageid int4")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "test_c")
      TestUtil.closeDB(c)
  )

  // This tests that Money types work. JDBCExplorer barfs if this fails.
  fixture.test("money".ignore) { con =>
    val st = con.createStatement()
    val rs = st.executeQuery("select cost from test_c")
    assertNotEquals(rs, null)

    while rs.next() do
      rs.getDouble(1)

    rs.close()
    st.close()
  }
