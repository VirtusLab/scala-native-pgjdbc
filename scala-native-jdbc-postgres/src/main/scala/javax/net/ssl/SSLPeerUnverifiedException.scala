/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.net.ssl

/** JDK-shaped `javax.net.ssl.SSLPeerUnverifiedException` for Scala Native
  * (missing from javalib): the peer's identity has not been verified.
  */
class SSLPeerUnverifiedException(reason: String | Null)
    extends SSLException(reason)
