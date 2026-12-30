/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

import org.postgresql.jdbcurlresolver.{PgPassParser, PgServiceConfParser}
import org.postgresql.util.OSUtil
import org.virtuslab.jdbc.postgres.internal.Environment

import java.util.Properties

/** Environment variables for tests.SystemStubs.withEnvironmentAndProperties, Scala Native version.
  *
  * Nothing is written to the process environment (Scala Native offers no way to change what
  * `System.getenv` returns, and it should not). The block gets a TestEnvironment that calls the
  * driver's overloads taking an `org.virtuslab.jdbc.postgres.internal.Environment` (not in pgjdbc;
  * that trait explains the divergence), with the process environment overlaid by the test's
  * variables: what system-stubs makes `System.getenv` return in pgjdbc's tests.
  */
object PlatformEnvironment:

  def withVariables[T](variables: Seq[(String, String)])(body: TestEnvironment => T): T =
    val overlay = new java.util.HashMap[String, String](System.getenv())
    variables.foreach((k, v) => overlay.put(k, v))
    body(new TestEnvironment(Environment.of(overlay)))

/** The driver functions the environment tests call, reading `env` instead of `System.getenv`. */
final class TestEnvironment(env: Environment):

  def getPassword(
      hostname: String | Null,
      port: String | Null,
      database: String | Null,
      user: String | Null
  ): String | Null =
    PgPassParser.getPassword(hostname, port, database, user, env)

  def getServiceProperties(serviceName: String): Properties | Null =
    PgServiceConfParser.getServiceProperties(serviceName, env)

  def getUserConfigRootDirectory(): String = OSUtil.getUserConfigRootDirectory(env)
