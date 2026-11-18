package tests

import org.postgresql.util.OSUtil

import java.io.File

/** Ported from pgjdbc's util/OSUtilTest.java.
  *
  * pgjdbc stubs the environment and system properties with system-stubs (`@StubEnvironmentAndProperties`,
  * `Resources.with(new EnvironmentVariables(...), new SystemProperties(...)).execute(...)`), a JVM-only
  * library; [[SystemStubs.withEnvironmentAndProperties]] stands in for it on both platforms.
  */
class OSUtilTests extends munit.FunSuite:

  test("getUserConfigRootDirectory") {
    // windows
    SystemStubs.withEnvironmentAndProperties(
      Seq("APPDATA", "C:\\Users\\realuser\\AppData\\Roaming"),
      Seq("os.name", "Windows 10")
    ) {
      val result = OSUtil.getUserConfigRootDirectory()
      assertEquals(result, "C:\\Users\\realuser\\AppData\\Roaming" + File.separator + "postgresql")
    }
    // linux
    SystemStubs.withEnvironmentAndProperties(Seq(), Seq("os.name", "Linux", "user.home", "/home/realuser")) {
      val result = OSUtil.getUserConfigRootDirectory()
      assertEquals(result, "/home/realuser")
    }
  }

end OSUtilTests
