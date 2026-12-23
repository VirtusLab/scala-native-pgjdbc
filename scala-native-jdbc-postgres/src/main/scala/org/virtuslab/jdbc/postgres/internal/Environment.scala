/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.virtuslab.jdbc.postgres.internal

/** The environment variables the driver reads, passed as a value so tests can supply their own.
  *
  * Divergence from pgjdbc: pgjdbc reads `System.getenv` directly, and its tests (PgPassParserTest,
  * PgServiceConfParserTest, OSUtilTest) change the environment with system-stubs, which uses
  * reflection to edit the map inside the JDK's read-only `System.getenv()` result. Scala Native has
  * no reflection and no supported way to change what `System.getenv` returns, and editing javalib's
  * private, immutable-by-design snapshot from raw memory is not a thing to maintain. So the
  * functions that read the environment (`OSUtil.getUserConfigRootDirectory`,
  * `PgPassParser.getPassword`, `PgServiceConfParser.getServiceProperties`) also come in an overload
  * that takes an `Environment`; pgjdbc's signatures stay and use [[Environment.system]].
  */
trait Environment:

  /** The value of the variable, or null when it is not set (like `System.getenv(name)`). */
  def getenv(name: String): String | Null

object Environment:

  /** The process environment, as `System.getenv` serves it. */
  val system: Environment = name => System.getenv(name)

  /** Variables from a map, for tests; nothing else is set. */
  def of(variables: java.util.Map[String, String]): Environment = name => variables.get(name)
