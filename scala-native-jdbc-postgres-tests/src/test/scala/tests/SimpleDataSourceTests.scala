package tests

import org.postgresql.ds.PGSimpleDataSource
import org.postgresql.jdbc2.optional.SimpleDataSource

/**
 * Ported from pgjdbc's SimpleDataSourceTest.java.
 * Performs the basic tests defined in the superclass. Just adds the configuration logic.
 */
class SimpleDataSourceTests extends BaseDataSourceTests:

  override protected def initializeDataSource(): Unit =
    if bds == null then
      bds = new SimpleDataSource()
      setupDataSource(bds)

  dsFixture.test("testTypoPostgresUrl".ignore) { _ =>
    val ds = new PGSimpleDataSource()
    val url = "jdbc:postgres://localhost:5432/test"
    intercept[IllegalArgumentException] {
      ds.setUrl(url)
    }
  }

end SimpleDataSourceTests
