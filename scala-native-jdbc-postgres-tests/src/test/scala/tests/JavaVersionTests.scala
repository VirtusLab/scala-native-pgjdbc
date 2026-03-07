package tests

import org.postgresql.core.JavaVersion

/**
 * Ported from pgjdbc's JavaVersionTest.java.
 */
class JavaVersionTests extends munit.FunSuite:

  test("getRuntimeVersion".ignore) {
    val currentVersion = System.getProperty("java.version")
    val msg = s"java.version = $currentVersion, JavaVersion.getRuntimeVersion() = ${JavaVersion.getRuntimeVersion()}"
    println(msg)
    if currentVersion.startsWith("1.8") then
      assertEquals(JavaVersion.v1_8, JavaVersion.getRuntimeVersion(), msg)
  }

end JavaVersionTests
