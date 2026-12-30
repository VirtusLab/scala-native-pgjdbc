/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

/** Utility class for safe class loading operations.
  */
object ClassUtils {

  /** Safely loads a class using the three-parameter Class.forName with
    * initialize=false and validates it's assignable to the expected type.
    *
    * @param className
    *   the name of the class to load
    * @param expectedClass
    *   the expected superclass or interface
    * @param classLoader
    *   the class loader to use
    * @tparam T
    *   the expected type
    * @return
    *   the loaded class as a subclass of the expected type
    * @throws ClassNotFoundException
    *   if the class cannot be found
    */
  @throws[ClassNotFoundException]
  def forName[T](
      className: String,
      expectedClass: Class[T],
      classLoader: ClassLoader | Null
  ): Class[? <: T] = {
    // Scala Native: Class.forName finds any class linked into the binary, but only the classes in Scala Native's
    // reflective-instantiation registry can be instantiated by name, which is what every caller does next. So the
    // class is resolved through that registry, which holds the classes extending a type annotated with
    // @EnableReflectiveInstantiation (PGobject, AuthenticationPlugin, SocketFactory, ...); a class outside it is
    // reported as ClassNotFoundException. There is a single class loader, so the argument has no meaning here.
    val cls = scala.scalanative.reflect.Reflect
      .lookupInstantiatableClass(className)
      .getOrElse(throw new ClassNotFoundException(className))
    cls.runtimeClass.asSubclass(expectedClass)
  }
}
