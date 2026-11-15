/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.net.ssl

/** JDK-shaped `javax.net.ssl.SSLPeerUnverifiedException` for Scala Native
  * (missing from javalib): the peer's identity has not been verified.
  */
class SSLPeerUnverifiedException(reason: String | Null)
    extends SSLException(reason)
