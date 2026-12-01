/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

/** One JavaBeans property of a class: what pgjdbc's PGPropertyTest reads from a
  * `java.beans.PropertyDescriptor`.
  *
  * `readMethod` and `writeMethod` are null when the class has no getter (`getX()`/`isX()`) or no
  * setter (`setX(v)`) for the property, like `PropertyDescriptor.getReadMethod()`/`getWriteMethod()`.
  * When present they call that method on the given object. Produced by
  * `PlatformTestAccess.beanProperties`: `java.beans.Introspector` on the JVM, a compile-time macro on
  * Scala Native (no java.beans, no `Method.invoke`).
  */
final class BeanProperty(
    val name: String,
    val readMethod: (AnyRef => AnyRef) | Null,
    val writeMethod: ((AnyRef, AnyRef) => Unit) | Null
):
  override def toString: String =
    s"BeanProperty($name, read=${readMethod != null}, write=${writeMethod != null})"
