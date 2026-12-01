/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

import scala.scalanative.meta.LinktimeInfo
import scala.scalanative.runtime.Intrinsics

/** Write access to the process environment as `System.getenv()` sees it, for the tests that pgjdbc
  * runs with system-stubs' `EnvironmentVariables` (PgPassParserTest, PgServiceConfParserTest).
  * Used by tests.SystemStubs, which replaces system-stubs on both platforms (JVM-only library,
  * shared test sources). The JDK and the Scala Native javalib both expose no way to change the
  * environment that `System.getenv` serves, hence the platform-specific access below.
  *
  * Scala Native version: the javalib (checked 0.5.12) reads `environ` once into a `HashMap` and
  * `System.getenv()` / `System.getenv(name)` both serve it through
  * `Collections.unmodifiableMap` (a private `Collections.UnmodifiableMap` whose only fields are
  * `inner` and the boolean `eagerThrow`). libc `setenv` is therefore not seen, and there is no
  * reflection, so the `inner` reference is read from the object's memory: of the (at most two)
  * field words, it is the one holding a non-null, 8-byte aligned value (the boolean's word holds
  * 0 or 1), and it is accepted only if it is a `java.util.HashMap` with the same contents as the
  * environment map. The JVM version (`.jvm/src/test/scala`) does the same through
  * `sun.misc.Unsafe`.
  */
object PlatformEnvironment:

  /** The mutable map behind `System.getenv()`; changes are seen by `System.getenv` at once. */
  def mutableEnvironment(): java.util.Map[String, String] =
    val env: java.util.Map[String, String] = System.getenv()
    if !env.getClass.getName.contains("UnmodifiableMap") then
      throw new UnsupportedOperationException(s"Unexpected System.getenv() class: ${env.getClass.getName}")
    // Object layout: rtti pointer, lock word (multithreading only), then the fields.
    val fieldsOffset = if LinktimeInfo.isMultithreadingEnabled then 16 else 8
    val base = Intrinsics.castObjectToRawPtr(env)
    val found = (0 until 2).iterator
      .map(i => Intrinsics.loadLong(Intrinsics.elemRawPtr(base, fieldsOffset + i * 8)))
      .filter(v => v != 0L && (v & 7L) == 0L)
      .map(v => Intrinsics.castRawPtrToObject(Intrinsics.castLongToRawPtr(v)))
      .collectFirst { case m: java.util.HashMap[?, ?] if m.equals(env) => m }
    found match
      case Some(m) => m.asInstanceOf[java.util.Map[String, String]]
      case None =>
        throw new UnsupportedOperationException("Could not locate the map behind System.getenv()")
