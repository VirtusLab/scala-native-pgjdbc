/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.security.auth.callback

/** JDK-shaped `javax.security.auth.callback.UnsupportedCallbackException` for Scala Native (missing
  * from javalib): a `CallbackHandler` does not recognize a `Callback`.
  */
class UnsupportedCallbackException(callback: Callback, msg: String) extends Exception(msg) {
  def this(callback: Callback) = this(callback, null)

  def getCallback(): Callback = callback
}
