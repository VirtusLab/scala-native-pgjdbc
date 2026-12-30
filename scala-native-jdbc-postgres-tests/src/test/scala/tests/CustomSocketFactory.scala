/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.net.{InetAddress, Socket}

import javax.net.SocketFactory

/** Ported from pgjdbc's test/socketfactory/CustomSocketFactory.java. */
// Scala Native: the driver finds the class by name only with this annotation (README.md, "Differences from pgjdbc").
// On the JVM the annotation has no effect.
@NativeInstantiable
class CustomSocketFactory(argument: String) extends SocketFactory {
  if (CustomSocketFactory.instance != null) {
    throw new IllegalStateException("Test failed, multiple custom socket factory instantiation")
  }
  CustomSocketFactory.instance = this

  private var socketCreated: Int = 0

  override def createSocket(arg0: String, arg1: Int): Socket =
    throw new UnsupportedOperationException()

  override def createSocket(arg0: InetAddress, arg1: Int): Socket =
    throw new UnsupportedOperationException()

  override def createSocket(arg0: String, arg1: Int, arg2: InetAddress, arg3: Int): Socket =
    throw new UnsupportedOperationException()

  override def createSocket(arg0: InetAddress, arg1: Int, arg2: InetAddress, arg3: Int): Socket =
    throw new UnsupportedOperationException()

  override def createSocket(): Socket = {
    socketCreated += 1
    new Socket()
  }

  def getArgument(): String = argument

  def getSocketCreated(): Int = socketCreated
}

object CustomSocketFactory {
  private var instance: CustomSocketFactory = null

  def getInstance(): CustomSocketFactory = instance
}
