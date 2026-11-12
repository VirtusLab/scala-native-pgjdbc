package tests

import org.postgresql.jdbc2.optional.SimpleDataSource

/**
 * Ported from pgjdbc's SimpleDataSourceWithUrlTest.java.
 * Performs the basic tests defined in the superclass. Configures via setUrl method.
 */
class SimpleDataSourceWithUrlTests extends BaseDataSourceTests:

  override protected def initializeDataSource(): Unit =
    if bds == null then
      bds = new SimpleDataSource()
      bds.setUrl(s"jdbc:postgresql://${TestUtil.getServer()}:${TestUtil.getPort()}/${TestUtil.getDatabase()}?prepareThreshold=${TestUtil.getPrepareThreshold()}")
      bds.setUser(TestUtil.getUser())
      bds.setPassword(TestUtil.getPassword())
      bds.setProtocolVersion(TestUtil.getProtocolVersion())

end SimpleDataSourceWithUrlTests
