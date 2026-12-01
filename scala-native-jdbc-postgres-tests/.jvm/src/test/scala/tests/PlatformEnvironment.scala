/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

/** Write access to the process environment as `System.getenv()` sees it, for the tests that pgjdbc
  * runs with system-stubs' `EnvironmentVariables` (PgPassParserTest, PgServiceConfParserTest).
  * Used by tests.SystemStubs, which replaces system-stubs on both platforms (JVM-only library,
  * shared test sources). The JDK and the Scala Native javalib both expose no way to change the
  * environment that `System.getenv` serves, hence the platform-specific access below.
  *
  * JVM version: `System.getenv()` and `System.getenv(name)` (on Unix) both read
  * `ProcessEnvironment.theUnmodifiableEnvironment`, a `Collections.UnmodifiableMap` around a mutable
  * `StringEnvironment`. That inner map (field `m`) is returned. `Field.setAccessible` on it needs
  * `--add-opens java.base/java.util`, which the test JVM does not get, so the field is read with
  * `sun.misc.Unsafe` (module jdk.unsupported, open to everyone). The Scala Native version
  * (`.native/src/test/scala`) reaches the inner map of its own environment map.
  */
object PlatformEnvironment:

  /** The mutable map behind `System.getenv()`; changes are seen by `System.getenv` at once. */
  def mutableEnvironment(): java.util.Map[String, String] =
    val env = System.getenv()
    val unmodifiableMapClass = Class.forName("java.util.Collections$UnmodifiableMap")
    if !unmodifiableMapClass.isInstance(env) then
      throw new UnsupportedOperationException(s"Unexpected System.getenv() class: ${env.getClass.getName}")
    val unsafeField = classOf[sun.misc.Unsafe].getDeclaredField("theUnsafe")
    unsafeField.setAccessible(true)
    val unsafe = unsafeField.get(null).asInstanceOf[sun.misc.Unsafe]
    val offset = unsafe.objectFieldOffset(unmodifiableMapClass.getDeclaredField("m"))
    unsafe.getObject(env, offset).asInstanceOf[java.util.Map[String, String]]
