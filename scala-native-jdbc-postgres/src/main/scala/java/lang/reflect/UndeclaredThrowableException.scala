/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.lang.reflect

/** JDK-shaped `java.lang.reflect.UndeclaredThrowableException`. The Scala
  * Native 0.5 javalib ships only a no-argument stub, which the JDK does not
  * have. `org.postgresql.ds.PGPooledConnection` wraps a checked exception that
  * the interface method of its connection/statement proxies does not declare in
  * it, as the JDK's `java.lang.reflect.Proxy` classes do.
  */
class UndeclaredThrowableException(
    undeclaredThrowable: Throwable | Null,
    s: String | Null
) extends RuntimeException(s, undeclaredThrowable) {

  def this(undeclaredThrowable: Throwable) = this(undeclaredThrowable, null)

  /** Returns the `Throwable` instance wrapped in this
    * `UndeclaredThrowableException`, which may be `null`.
    */
  def getUndeclaredThrowable(): Throwable = super.getCause()
}
