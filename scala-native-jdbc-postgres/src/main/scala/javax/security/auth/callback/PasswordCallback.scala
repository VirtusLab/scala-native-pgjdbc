/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.security.auth.callback

/** JDK-shaped `javax.security.auth.callback.PasswordCallback` for Scala Native (missing from
  * javalib): asks a `CallbackHandler` for a password. The password is copied in and out.
  */
class PasswordCallback(prompt: String, echoOn: Boolean) extends Callback with java.io.Serializable {

  if (prompt == null || prompt.isEmpty) throw new IllegalArgumentException()

  private var inputPassword: Array[Char] = null

  def getPrompt(): String = prompt

  def isEchoOn(): Boolean = echoOn

  def setPassword(password: Array[Char]): Unit =
    inputPassword = if (password == null) null else password.clone()

  def getPassword(): Array[Char] = if (inputPassword == null) null else inputPassword.clone()

  def clearPassword(): Unit =
    if (inputPassword != null) java.util.Arrays.fill(inputPassword, ' ')
}
