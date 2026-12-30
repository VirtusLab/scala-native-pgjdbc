/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.security.auth.callback

import java.io.IOException

/** JDK-shaped `javax.security.auth.callback.CallbackHandler` for Scala Native (missing from
  * javalib): retrieves information such as passwords. pgjdbc instantiates the class named by
  * `sslpasswordcallback` reflectively, so implementations are enabled for reflective instantiation.
  */
@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
trait CallbackHandler {

  @throws[IOException]
  @throws[UnsupportedCallbackException]
  def handle(callbacks: Array[Callback]): Unit
}
