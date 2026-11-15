/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.security.auth

/** JDK-shaped `javax.security.auth.Destroyable` for Scala Native (missing from
  * javalib); a super-interface of `javax.crypto.SecretKey`.
  */
trait Destroyable {

  /** Destroys this object. The default implementation throws
    * [[DestroyFailedException]].
    */
  @throws[DestroyFailedException]
  def destroy(): Unit = throw new DestroyFailedException()

  /** Whether this object has been destroyed. The default returns false. */
  def isDestroyed(): Boolean = false
}
