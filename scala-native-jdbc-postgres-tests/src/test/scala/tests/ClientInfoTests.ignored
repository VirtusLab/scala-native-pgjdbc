package tests

import java.sql.*
import java.util.Properties
import org.postgresql.core.ServerVersion

class ClientInfoTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private def getAppName(con: Connection): String =
    val stmt = con.createStatement()
    val rs = stmt.executeQuery("SHOW application_name")
    rs.next()
    val appName = rs.getString(1)
    rs.close()
    stmt.close()
    appName

  conn.test("testSetAppName".ignore) { con =>
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0))
    con.setClientInfo("ApplicationName", "my app")
    assertEquals(getAppName(con), "my app")
    assertEquals(con.getClientInfo("ApplicationName"), "my app")
    assertEquals(con.getClientInfo().getProperty("ApplicationName"), "my app")
  }

  conn.test("testExplicitSetAppNameNotificationIsParsed".ignore) { con =>
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0))
    val appName = "test-42"
    val s = con.createStatement()
    s.execute(s"set application_name='$appName'")
    s.close()
    assertEquals(con.getClientInfo("ApplicationName"), appName)
    assertEquals(con.getClientInfo().get("ApplicationName"), appName)
  }

  conn.test("testSetAppNameProps".ignore) { con =>
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0))
    val props = new Properties()
    props.put("ApplicationName", "my app")
    con.setClientInfo(props)
    assertEquals(getAppName(con), "my app")
    assertEquals(con.getClientInfo("ApplicationName"), "my app")
    assertEquals(con.getClientInfo().getProperty("ApplicationName"), "my app")
  }

  conn.test("testWarningOnUnknownName".ignore) { con =>
    try
      con.setClientInfo("NonexistentClientInfoName", "NoValue")
    catch
      case e: SQLClientInfoException =>
        fail("Trying to set a nonexistent name must not throw an exception (spec)")
    assert(con.getWarnings() != null)
  }

  conn.test("testMissingName".ignore) { con =>
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0))
    con.setClientInfo("ApplicationName", "my app")
    con.setClientInfo(new Properties())
    val applicationName = con.getClientInfo("ApplicationName")
    assert(applicationName == "" || applicationName == null)
  }
