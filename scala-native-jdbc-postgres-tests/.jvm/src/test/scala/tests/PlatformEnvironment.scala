/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

import org.postgresql.jdbcurlresolver.{PgPassParser, PgServiceConfParser}
import org.postgresql.util.OSUtil

import java.util.Properties

/** Environment variables for tests.SystemStubs.withEnvironmentAndProperties, JVM version.
  *
  * The JVM tests run against real pgjdbc, which reads `System.getenv` and has no way to take an
  * environment as an argument (the Scala Native driver has one, see the `.native` version). So this
  * does what system-stubs does in pgjdbc's own tests: it edits the JDK's environment map for the
  * duration of the block and restores it afterwards.
  *
  * `System.getenv()` and `System.getenv(name)` (on Unix) both read
  * `ProcessEnvironment.theUnmodifiableEnvironment`, a `Collections.UnmodifiableMap` around a mutable
  * `StringEnvironment`; the inner map (field `m`) is the one edited. `Field.setAccessible` on it
  * needs `--add-opens java.base/java.util`, which the test JVM does not get, so the field is read
  * with `sun.misc.Unsafe` (module jdk.unsupported, open to everyone).
  */
object PlatformEnvironment:

  def withVariables[T](variables: Seq[(String, String)])(body: TestEnvironment => T): T =
    val envMap = mutableEnvironment()
    val saved = variables.map((k, _) => k -> Option(envMap.get(k)))
    try
      variables.foreach((k, v) => envMap.put(k, v))
      body(new TestEnvironment)
    finally
      saved.foreach {
        case (k, Some(v)) => envMap.put(k, v)
        case (k, None) => envMap.remove(k)
      }

  /** The mutable map behind `System.getenv()`; changes are seen by `System.getenv` at once. */
  private def mutableEnvironment(): java.util.Map[String, String] =
    val env = System.getenv()
    val unmodifiableMapClass = Class.forName("java.util.Collections$UnmodifiableMap")
    if !unmodifiableMapClass.isInstance(env) then
      throw new UnsupportedOperationException(s"Unexpected System.getenv() class: ${env.getClass.getName}")
    val unsafeField = classOf[sun.misc.Unsafe].getDeclaredField("theUnsafe")
    unsafeField.setAccessible(true)
    val unsafe = unsafeField.get(null).asInstanceOf[sun.misc.Unsafe]
    val offset = unsafe.objectFieldOffset(unmodifiableMapClass.getDeclaredField("m"))
    unsafe.getObject(env, offset).asInstanceOf[java.util.Map[String, String]]

/** The pgjdbc functions the environment tests call; they read the edited `System.getenv`. */
final class TestEnvironment:

  def getPassword(hostname: String, port: String, database: String, user: String): String =
    PgPassParser.getPassword(hostname, port, database, user)

  def getServiceProperties(serviceName: String): Properties =
    PgServiceConfParser.getServiceProperties(serviceName)

  def getUserConfigRootDirectory(): String = OSUtil.getUserConfigRootDirectory()
