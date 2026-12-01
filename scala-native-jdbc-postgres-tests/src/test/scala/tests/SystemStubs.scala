/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

/** Stand-ins for the system-stubs library pgjdbc's tests use (`@StubEnvironmentAndProperties` with
  * `Resources.with(new EnvironmentVariables(...), new SystemProperties(...)).execute(...)`), and for
  * locating pgjdbc's test resources.
  *
  * Why it exists: system-stubs is a JVM-only library (it swaps the JDK's environment map through
  * reflection) with no Scala Native build, and the test sources are shared between JVM and Native,
  * so both platforms use this helper. Writing the environment is platform-specific (see
  * PlatformEnvironment). Scala Native also has no classpath resources, so `getResource` is replaced
  * by a file lookup (pgjdbcTestResourcePath).
  *
  * pgjdbc's annotation also marks the tests `@Isolated` (no other test runs concurrently while the
  * environment is modified). Here that holds because suites run sequentially (Native:
  * `Test / parallelExecution := false` in build.sbt; JVM: one forked test JVM, run serially) and
  * munit runs a suite's tests one at a time.
  */
object SystemStubs:

  /** Runs `body` with the given environment variables and system properties set, restoring the
    * previous values (or absence) afterwards, like system-stubs' `Resources.with(...).execute`.
    * Name/value pairs are given flat, as system-stubs takes them: ("NAME1", "v1", "NAME2", "v2").
    */
  def withEnvironmentAndProperties[T](env: Seq[String], props: Seq[String])(body: => T): T =
    require(env.length % 2 == 0 && props.length % 2 == 0, "name/value pairs expected")
    val envMap = PlatformEnvironment.mutableEnvironment()
    val envPairs = env.grouped(2).map(p => p(0) -> p(1)).toSeq
    val propPairs = props.grouped(2).map(p => p(0) -> p(1)).toSeq
    val savedEnv = envPairs.map((k, _) => k -> Option(envMap.get(k)))
    val savedProps = propPairs.map((k, _) => k -> Option(System.getProperty(k)))
    try
      envPairs.foreach((k, v) => envMap.put(k, v))
      propPairs.foreach((k, v) => System.setProperty(k, v))
      body
    finally
      savedEnv.foreach {
        case (k, Some(v)) => envMap.put(k, v)
        case (k, None) => envMap.remove(k)
      }
      savedProps.foreach {
        case (k, Some(v)) => System.setProperty(k, v)
        case (k, None) => System.clearProperty(k)
      }

  /** Absolute path of a pgjdbc test resource, what `getClass().getResource("/" + name).getPath()`
    * gives pgjdbc's tests: the file under `vendor/pgjdbc/pgjdbc/src/test/resources` of this
    * repository (found from the working directory, like TestUtil's certdir lookup), or null when
    * it does not exist (`getResource` returns null).
    */
  def pgjdbcTestResourcePath(name: String): String | Null =
    val f = new java.io.File(repoRoot(), "vendor/pgjdbc/pgjdbc/src/test/resources/" + name.stripPrefix("/"))
    if f.exists() then f.getAbsolutePath() else null

  private def repoRoot(): String =
    // Walk up from CWD looking for docker-compose.yml (same lookup as TestUtil.repoRoot)
    var dir = new java.io.File(System.getProperty("user.dir"))
    while dir != null && !new java.io.File(dir, "docker-compose.yml").exists() do
      dir = dir.getParentFile()
    if dir != null then dir.getAbsolutePath()
    else System.getProperty("user.dir")
