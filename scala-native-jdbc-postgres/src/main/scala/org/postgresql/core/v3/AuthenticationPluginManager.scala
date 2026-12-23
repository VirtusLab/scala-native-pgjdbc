/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.PGProperty
import org.postgresql.plugin.{AuthenticationPlugin, AuthenticationRequestType}
import org.postgresql.util.{GT, ObjectFactory, PSQLException, PSQLState}

import java.io.IOException
import java.nio.{ByteBuffer, CharBuffer}
import java.nio.charset.StandardCharsets
import java.util.{Arrays, Properties}
import java.util.logging.{Level, Logger}

private[v3] object AuthenticationPluginManager {
  private val LOGGER =
    Logger.getLogger(classOf[AuthenticationPluginManager].getName)

  trait PasswordAction[T, R] {
    @throws[PSQLException]
    @throws[IOException]
    def apply(password: T): R
  }

  /** If a password is requested by the server during connection initiation,
    * this method will be invoked to supply the password. This method will only
    * be invoked if the server actually requests a password, e.g. trust
    * authentication will skip it entirely.
    *
    * <p>The caller provides a action method that will be invoked with the
    * {@code char[]} password. After completion, for security reasons the
    * {@code char[]} array will be wiped by filling it with zeroes. Callers must
    * not rely on being able to read the password {@code char[]} after the
    * action has completed.</p>
    *
    * @param type
    *   The authentication type that is being requested
    * @param info
    *   The connection properties for the connection
    * @param action
    *   The action to invoke with the password
    * @throws PSQLException
    *   Throws a PSQLException if the plugin class cannot be instantiated
    * @throws IOException
    *   Bubbles up any thrown IOException from the provided action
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
      var authPlugin: AuthenticationPlugin | Null = null
      try {
        authPlugin = ObjectFactory.instantiate(
          classOf[AuthenticationPlugin],
          authPluginClassName,
          info,
          false,
          null
        )
      } catch {
        case ex: Exception =>
          val msg =
            GT.tr("Unable to load Authentication Plugin {0}", authPluginClassName)
          LOGGER.log(Level.FINE, msg, ex)
          throw new PSQLException(msg, PSQLState.INVALID_PARAMETER_VALUE, ex)
      }

      password = authPlugin.nn.getPassword(`type`)
    }

    try {
      action.apply(password)
    } finally {
      if (password != null) {
        Arrays.fill(password, 0.toChar)
      }
    }
  }

  /** Helper that wraps {@link #withPassword(AuthenticationRequestType,
    * Properties, PasswordAction)}, checks that it is not-null, and encodes it as
    * a byte array. Used by internal code paths that require an encoded password
    * that may be an empty string, but not null.
    *
    * <p>The caller provides a callback method that will be invoked with the
    * {@code byte[]} encoded password. After completion, for security reasons
    * the {@code byte[]} array will be wiped by filling it with zeroes. Callers
    * must not rely on being able to read the password {@code byte[]} after the
    * callback has completed.</p>
    *
    * @param type
    *   The authentication type that is being requested
    * @param info
    *   The connection properties for the connection
    * @param action
    *   The action to invoke with the encoded password
    * @throws PSQLException
    *   Throws a PSQLException if the plugin class cannot be instantiated or if
    *   the retrieved password is null.
    * @throws IOException
    *   Bubbles up any thrown IOException from the provided callback
    */
  @throws[PSQLException]
  @throws[IOException]
  def withEncodedPassword[T](
      `type`: AuthenticationRequestType,
      info: Properties,
      action: PasswordAction[Array[Byte], T]
  ): T = {
    // Checkerframework infers `nullable byte[]` for the return type for unknown reason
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
