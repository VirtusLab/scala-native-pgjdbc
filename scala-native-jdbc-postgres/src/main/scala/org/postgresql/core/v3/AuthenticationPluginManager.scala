/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3

import org.postgresql.PGProperty
import org.postgresql.plugin.{AuthenticationPlugin, AuthenticationRequestType}
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.io.IOException
import java.nio.{ByteBuffer, CharBuffer}
import java.nio.charset.StandardCharsets
import java.util.{Arrays, Properties}
import java.util.logging.{Level, Logger}

object AuthenticationPluginManager {
  private val LOGGER =
    Logger.getLogger(classOf[AuthenticationPluginManager.type].getName)

  trait PasswordAction[T, R] {
    @throws[PSQLException]
    @throws[IOException]
    def apply(password: T): R
  }

  /** If a password is requested by the server during connection initiation,
    * this method will be invoked to supply the password.
    *
    * The caller provides an action method that will be invoked with the char[]
    * password. After completion, for security reasons the char[] array will be
    * wiped by filling it with zeroes.
    */
  @throws[PSQLException]
  @throws[IOException]
  def withPassword[T](
      `type`: AuthenticationRequestType,
      info: Properties,
      action: PasswordAction[Array[Char] | Null, T]
  ): T = {
    var password: Array[Char] | Null = null

    val authPluginClassName =
      PGProperty.AUTHENTICATION_PLUGIN_CLASS_NAME.getOrDefault(info)

    if (authPluginClassName == null || "" == authPluginClassName) {
      // Default auth plugin simply pulls password directly from connection properties
      val passwordText = PGProperty.PASSWORD.getOrDefault(info)
      if (passwordText != null) {
        password = passwordText.toCharArray()
      }
    } else {
      // Custom authentication plugins require reflection (ObjectFactory.instantiate)
      // which is not available on Scala Native.
      val msg =
        GT.tr("Unable to load Authentication Plugin {0}", authPluginClassName)
      LOGGER.log(Level.FINE, msg)
      throw new PSQLException(msg, PSQLState.INVALID_PARAMETER_VALUE)
    }

    try {
      action.apply(password)
    } finally {
      if (password != null) {
        Arrays.fill(password, 0.toChar)
      }
    }
  }

  /** Helper that wraps withPassword, checks that it is not-null, and encodes it
    * as a byte array.
    */
  @throws[PSQLException]
  @throws[IOException]
  def withEncodedPassword[T](
      `type`: AuthenticationRequestType,
      info: Properties,
      action: PasswordAction[Array[Byte], T]
  ): T = {
    val encodedPassword = withPassword[Array[Byte]](
      `type`,
      info,
      new PasswordAction[Array[Char] | Null, Array[Byte]] {
        @throws[PSQLException]
        @throws[IOException]
        override def apply(password: Array[Char] | Null): Array[Byte] = {
          if (password == null) {
            throw new PSQLException(
              GT.tr(
                "The server requested password-based authentication, but no password was provided by plugin {0}",
                PGProperty.AUTHENTICATION_PLUGIN_CLASS_NAME.getOrDefault(info)
              ),
              PSQLState.CONNECTION_REJECTED
            )
          }
          val buf = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password))
          val bytes = new Array[Byte](buf.limit())
          buf.get(bytes)
          bytes
        }
      }
    )

    try {
      action.apply(encodedPassword)
    } finally {
      Arrays.fill(encodedPassword, 0.toByte)
    }
  }
}

// Private constructor — all methods are in the companion object
private class AuthenticationPluginManager private ()
