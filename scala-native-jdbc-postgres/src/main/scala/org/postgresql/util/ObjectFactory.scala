/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.lang.reflect.InvocationTargetException
import java.util.Properties

/** Helper class to instantiate objects. Note: the class is '''NOT''' public
  * API, so it is subject to change.
  */
object ObjectFactory {

  /** Instantiates a class using the appropriate constructor. If a constructor
    * with a single Properties parameter exists, it is used. Otherwise, if
    * tryString is true a constructor with a single String argument is searched
    * if it fails, or tryString is true a no argument constructor is tried.
    *
    * @tparam T
    *   type of expected class
    * @param expectedClass
    *   expected class of type T, if the classname instantiated doesn't match
    *   the expected type of this class this method will fail
    * @param classname
    *   name of the class to instantiate
    * @param info
    *   parameter to pass as Properties
    * @param tryString
    *   whether to look for a single String argument constructor
    * @param stringarg
    *   parameter to pass as String
    * @return
    *   the instantiated class
    * @throws ClassNotFoundException
    *   if something goes wrong
    * @throws SecurityException
    *   if something goes wrong
    * @throws NoSuchMethodException
    *   if something goes wrong
    * @throws IllegalArgumentException
    *   if something goes wrong
    * @throws InstantiationException
    *   if something goes wrong
    * @throws IllegalAccessException
    *   if something goes wrong
    * @throws InvocationTargetException
    *   if something goes wrong
    */
  @throws[ClassNotFoundException]
  @throws[SecurityException]
  @throws[NoSuchMethodException]
  @throws[IllegalArgumentException]
  @throws[InstantiationException]
  @throws[IllegalAccessException]
  @throws[InvocationTargetException]
  def instantiate[T](
      expectedClass: Class[T],
      classname: String,
      info: Properties,
      tryString: Boolean,
      stringarg: String | Null
  ): T = {
    // Scala Native: there is no java.lang.reflect.Constructor and no
    // Class.getConstructor. Classes are found through Scala Native's reflective-instantiation
    // registry, which holds every class annotated with
    // @scala.scalanative.reflect.annotation.EnableReflectiveInstantiation and all of its
    // subclasses (the driver annotates the types pgjdbc instantiates by name: SocketFactory,
    // AuthenticationPlugin, ...). The lookup order and the exceptions follow pgjdbc:
    // ClassNotFoundException, ClassCastException (Class.asSubclass), NoSuchMethodException
    // and InvocationTargetException wrapping anything the constructor throws (Java wraps Errors
    // too). The two other exceptions of Constructor.newInstance cannot be reproduced:
    // IllegalArgumentException cannot occur because the constructor is chosen by its parameter
    // types; InstantiationException (abstract class) is reported as ClassNotFoundException because
    // the registry only holds instantiatable classes, so an abstract class is indistinguishable
    // from an unknown one.
    // TODO: fix upstream when proven correct
    import scala.scalanative.reflect.Reflect
    var args: Array[Any] = Array(info)
    val cls = Reflect
      .lookupInstantiatableClass(classname)
      .getOrElse(
        throw new ClassNotFoundException(
          classname + " (on Scala Native a class instantiated by name must be annotated with"
            + " @scala.scalanative.reflect.annotation.EnableReflectiveInstantiation)"
        )
      )
    // ClassUtils.forName(classname, expectedClass, ...) = Class.forName(...).asSubclass(expectedClass)
    cls.runtimeClass.asSubclass(expectedClass)
    var ctor = cls.getConstructor(classOf[Properties])
    if (tryString && ctor.isEmpty) {
      ctor = cls.getConstructor(classOf[String])
      if (ctor.isDefined) args = Array[Any](stringarg)
    }
    if (ctor.isEmpty) {
      ctor = cls.getConstructor()
      args = new Array[Any](0)
    }
    val c = ctor.getOrElse(throw new NoSuchMethodException(classname + ".<init>()"))
    try c.newInstance(args*).asInstanceOf[T]
    catch {
      case t: Throwable => throw new InvocationTargetException(t)
    }
  }
}
