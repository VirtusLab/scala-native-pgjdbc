/*
 * Copyright (c) 2021 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package com.ongres.stringprep

/** The value of this annotation is used by the ServiceLoader lookup.
  *
  * <p>A profile with {@code @ProfileName("SASLprep")} can can be obtained by
  * calling {@code Stringprep.getProvider("SASLprep")}.
  *
  * Platform adaptation (Scala Native): the Java original is a
  * `@Retention(RUNTIME)`, `@Target(TYPE)` Java annotation read reflectively by
  * [[StringprepLocator]]. Scala cannot declare runtime-retained Java
  * annotations and Scala Native has no runtime reflection, so this is a Scala
  * static annotation kept for documentation and API shape;
  * [[StringprepLocator]] resolves profile names explicitly instead of reading
  * it at runtime.
  *
  * @param value
  *   Define the Stringprep profile name as defined by the RFC.
  */
final class ProfileName(val value: String)
    extends scala.annotation.StaticAnnotation
