/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.lang.reflect.{Constructor, InvocationTargetException}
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
    var args: Array[AnyRef | Null] = Array(info)
    var ctor: Constructor[? <: T] | Null = null
    val cls: Class[? <: T] =
      ClassUtils.forName(
        classname,
        expectedClass,
        classOf[ObjectFactory.type].getClassLoader()
      )
    try ctor = cls.getConstructor(classOf[Properties])
    catch {
      case _: NoSuchMethodException =>
      // Try String-based constructor later
    }
    if (tryString && ctor == null) {
      try {
        ctor = cls.getConstructor(classOf[String])
        args = Array[AnyRef | Null](stringarg)
      } catch {
        case _: NoSuchMethodException =>
        // Try no-argument constructor below
      }
    }
    if (ctor == null) {
      ctor = cls.getConstructor()
      args = new Array[AnyRef | Null](0)
    }
    ctor.newInstance(args*)
  }
}
