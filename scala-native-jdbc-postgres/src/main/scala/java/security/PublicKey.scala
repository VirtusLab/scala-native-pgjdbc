/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security

/** JDK-shaped `java.security.PublicKey` for Scala Native (missing from javalib): a marker for
  * public keys (encoded as X.509 `SubjectPublicKeyInfo`).
  */
trait PublicKey extends Key
