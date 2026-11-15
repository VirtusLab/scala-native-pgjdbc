/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.net.ssl

import java.io.IOException

/** JDK-shaped `javax.net.ssl.SSLException` for Scala Native (missing from
  * javalib). Part of the minimal `javax.net.ssl` declarations the protocol
  * core links against; the SSL slice provides the TLS implementation.
  */
class SSLException(reason: String | Null, cause: Throwable | Null)
    extends IOException(reason, cause) {

  def this(reason: String | Null) = this(reason, null)

  def this(cause: Throwable | Null) =
    this(if (cause == null) null else cause.toString(), cause)
}
