/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security

import javax.security.auth.Destroyable

/** JDK-shaped `java.security.PrivateKey` for Scala Native (missing from javalib): a marker for
  * private keys (encoded as PKCS#8 `PrivateKeyInfo`).
  */
trait PrivateKey extends Key with Destroyable
