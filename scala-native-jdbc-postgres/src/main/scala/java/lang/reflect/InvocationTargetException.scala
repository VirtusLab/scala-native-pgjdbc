/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.lang.reflect

/** JDK-shaped `java.lang.reflect.InvocationTargetException` (missing from Scala Native 0.5.8
  * javalib). `org.postgresql.util.ObjectFactory` wraps an exception thrown by a reflectively
  * invoked constructor in it, as the JDK's `Constructor.newInstance` does.
  */
class InvocationTargetException private (
    private val target: Throwable | Null,
    s: String | Null,
    marker: Unit // keeps the primary constructor distinct from the JDK's (Throwable, String) one
) extends ReflectiveOperationException(s, null) {

  protected def this() = this(null, null, ())

  def this(target: Throwable) = this(target, null, ())

  def this(target: Throwable, s: String) = this(target, s, ())

  /** Returns the thrown target exception. */
  def getTargetException(): Throwable = target.asInstanceOf[Throwable]

  /** Returns the cause of this exception (the thrown target exception, which may be null). */
  override def getCause(): Throwable = target.asInstanceOf[Throwable]
}
